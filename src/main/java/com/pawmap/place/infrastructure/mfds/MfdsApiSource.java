package com.pawmap.place.infrastructure.mfds;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.FetchedPlaces;
import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.application.PetPlaceSource;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.infrastructure.mfds.MfdsBusinessClient.MfdsLookup;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Candidate;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Excluded;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Invalid;

/**
 * 식품의약품안전처 반려동물 동반 음식점 출처. 엑셀 목록을 매번 전체 받고, 이미 근거가 있는 레코드는 조회 없이 봤음으로 센다.
 * 새 레코드만 I1200으로 조회해 업소와 연결한다.
 * <p>
 * 호출 거부·한도 초과({@link MfdsApiException}), 단건 조회 실패 연속 {@value #MAX_CONSECUTIVE_FAILURES}회, 한 실행의 조회 수
 * 상한, 조회 시간 상한 중 하나에 닿으면 남은 새 레코드는 조회하지 않는다. 조회하지 못했거나 실패했거나 연결되지 않은 새
 * 레코드는 지울 근거가 없으므로 봤음에 넣지 않고 제외로 센다 (다음 실행에서 다시 조회한다). 깨진 행은 엑셀 행 자체가 깨진
 * 경우에만 센다. 새 레코드 조회 순서는 실행 시각(시간)에 따라 돌린다. 엑셀 실패는 그대로 던진다.
 */
@Component
class MfdsApiSource implements PetPlaceSource {

	private static final Logger log = LoggerFactory.getLogger(MfdsApiSource.class);

	static final int MAX_CONSECUTIVE_FAILURES = 3;

	/** I1200 한 번 조회 결과가 이보다 많으면 이름이 너무 흔한 것으로 보고 연결하지 않는다. */
	static final int MAX_LOOKUP_RESULTS = MfdsBusinessClient.PAGE_SIZE;

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final MfdsListClient listClient;
	private final MfdsBusinessClient businessClient;
	private final MfdsProperties properties;
	private final Clock clock;

	MfdsApiSource(MfdsListClient listClient, MfdsBusinessClient businessClient, MfdsProperties properties,
			Clock clock) {
		this.listClient = listClient;
		this.businessClient = businessClient;
		this.properties = properties;
		this.clock = clock;
	}

	@Override
	public PetDataSource source() {
		return PetDataSource.MFDS;
	}

	@Override
	public boolean isAvailable() {
		return properties.apiKey() != null && !properties.apiKey().isBlank();
	}

	@Override
	public FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn) {
		Instant startedAt = clock.instant();
		MfdsList list = listClient.fetch();
		LocalDate listBaseDate = list.baseDate().orElse(null);
		LocalDate today = LocalDate.ofInstant(startedAt, SEOUL);
		Duration budget = properties.lookupBudget();

		Set<String> seen = new LinkedHashSet<>();
		Set<String> handled = new HashSet<>();
		List<Candidate> fresh = new ArrayList<>();
		int excluded = 0;
		int invalid = 0;
		for (MfdsListRow row : list.rows()) {
			switch (MfdsPlaceConverter.check(row)) {
				case Excluded e -> excluded++;
				case Invalid i -> invalid++;
				case Candidate c -> {
					if (!handled.add(c.recordId())) {
						excluded++;
					}
					else if (knownVerifiedOn.containsKey(c.recordId())) {
						seen.add(c.recordId());
					}
					else {
						fresh.add(c);
					}
				}
			}
		}

		// 새 레코드는 조회하지 못했거나 실패해도 지울 근거가 없으므로 봤음·깨진 행이 아니라 제외로 센다.
		// 그래야 연결되지 않는 업소가 쌓여 매 실행이 상한에 걸려도 사라진 근거 제거가 막히지 않는다
		List<ImportedPlace> places = new ArrayList<>();
		int n = fresh.size();
		int first = rotationStart(startedAt, n);
		int lookups = 0;
		int consecutiveFailures = 0;
		String stopReason = null;
		for (int k = 0; k < n; k++) {
			Candidate candidate = fresh.get((first + k) % n);
			if (stopReason == null) {
				stopReason = limitReached(lookups, startedAt, budget);
			}
			if (stopReason != null) {
				excluded++;
				continue;
			}
			lookups++;
			MfdsLookup found;
			try {
				found = businessClient.lookup(candidate.row().name().strip());
			}
			catch (MfdsApiException e) {
				stopReason = e.getClass().getSimpleName();
				excluded++;
				continue;
			}
			catch (MfdsLookupException e) {
				excluded++;
				consecutiveFailures++;
				if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
					stopReason = e.getClass().getSimpleName();
				}
				continue;
			}
			consecutiveFailures = 0;
			Optional<MfdsBusiness> matched = found.totalCount() > MAX_LOOKUP_RESULTS ? Optional.empty()
					: MfdsPlaceConverter.match(candidate.row(), found.rows());
			if (matched.isEmpty()) {
				// 연결 실패: 다음 실행에서 다시 조회한다
				excluded++;
				continue;
			}
			places.add(MfdsPlaceConverter.toPlace(candidate, matched.get(), listBaseDate, today));
			seen.add(candidate.recordId());
		}
		if (stopReason != null) {
			log.warn("MFDS I1200 조회를 중단합니다: {}건 남음 (다음 실행에서 이어서 조회) ({})", n - lookups, stopReason);
		}
		return new FetchedPlaces(places, seen, list.rows().size(), excluded, invalid);
	}

	/**
	 * 새 레코드 조회 시작 위치. 실행(시간)마다 상한만큼 밀어, 연결되지 않는 업소가 앞쪽에 몰려 있어도 뒤쪽 새 업소가 굶지 않게 한다.
	 */
	private int rotationStart(Instant now, int n) {
		if (n == 0 || properties.lookupsPerRun() <= 0) {
			return 0;
		}
		long epochHours = Math.floorDiv(now.getEpochSecond(), 3600L);
		return (int) Math.floorMod(epochHours * properties.lookupsPerRun(), (long) n);
	}

	/** 이번 실행의 조회 수·시간 상한에 닿았으면 그 이유, 아니면 null. */
	private String limitReached(int lookups, Instant startedAt, Duration budget) {
		if (lookups >= properties.lookupsPerRun()) {
			return "lookupsPerRun";
		}
		if (budget != null && Duration.between(startedAt, clock.instant()).compareTo(budget) >= 0) {
			return "lookupBudget";
		}
		return null;
	}

}
