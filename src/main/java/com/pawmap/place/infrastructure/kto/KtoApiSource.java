package com.pawmap.place.infrastructure.kto;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.FetchedPlaces;
import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.application.PetPlaceSource;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Converted;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Excluded;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Invalid;

/**
 * 한국관광공사 반려동물 동반여행 출처. 하루 호출 한도를 지키려고 상세는 새로 생겼거나 목록의 수정일이
 * 이미 가진 확인일보다 늦은 레코드만 부른다. 상세 호출이 실패(한도 초과 등)하면 그 뒤 상세 호출은 멈추고,
 * 이미 받은 것은 그대로 돌려준다. 못 받은 행은 깨진 행으로 세어 이번 실행의 제거를 막고, 다음 실행에서 이어서 조회한다.
 * 목록 조회 실패는 그대로 던진다.
 */
@Component
class KtoApiSource implements PetPlaceSource {

	private static final Logger log = LoggerFactory.getLogger(KtoApiSource.class);

	private static final Duration DEFAULT_DETAIL_INTERVAL = Duration.ofMillis(100);

	private final KtoApiClient client;
	private final KtoProperties properties;
	private final Duration detailInterval;
	private final KtoPlaceConverter converter = new KtoPlaceConverter();

	@Autowired
	KtoApiSource(KtoApiClient client, KtoProperties properties) {
		this(client, properties, DEFAULT_DETAIL_INTERVAL);
	}

	KtoApiSource(KtoApiClient client, KtoProperties properties, Duration detailInterval) {
		this.client = client;
		this.properties = properties;
		this.detailInterval = detailInterval;
	}

	@Override
	public PetDataSource source() {
		return PetDataSource.KTO;
	}

	@Override
	public boolean isAvailable() {
		return properties.serviceKey() != null && !properties.serviceKey().isBlank();
	}

	@Override
	public FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn) {
		List<KtoListItem> rows = client.fetchList();
		List<ImportedPlace> places = new ArrayList<>();
		Set<String> seen = new LinkedHashSet<>();
		Set<String> handled = new HashSet<>();
		int excluded = 0;
		int invalid = 0;
		int skippedDetails = 0;
		boolean detailStopped = false;
		String stopReason = null;
		for (KtoListItem row : rows) {
			if (!KtoPlaceConverter.isCandidate(row)) {
				excluded++;
				continue;
			}
			String contentId = row.contentid() == null ? "" : row.contentid().strip();
			if (contentId.isEmpty()) {
				invalid++;
				continue;
			}
			if (!handled.add(contentId)) {
				excluded++;
				continue;
			}
			LocalDate listed = KtoPlaceConverter.parseModifiedDate(row.modifiedtime()).orElse(null);
			if (listed == null) {
				invalid++;
				continue;
			}
			if (!KtoPlaceConverter.hasValidListFields(row)) {
				// 바뀌지 않은 행이라도 목록 값이 깨졌으면 깨진 행으로 센다 (상세는 부르지 않는다)
				invalid++;
				seen.add(contentId);
				continue;
			}
			LocalDate known = knownVerifiedOn.get(contentId);
			if (known != null && !listed.isAfter(known)) {
				seen.add(contentId);
				continue;
			}
			if (detailStopped) {
				// 상세를 못 받은 행: 근거를 지우지 않도록 봤음으로 세고, 제거를 막으려고 깨진 행으로 센다
				invalid++;
				skippedDetails++;
				seen.add(contentId);
				continue;
			}
			Optional<KtoPetDetail> detail;
			try {
				detail = client.fetchDetail(contentId);
			}
			catch (KtoApiException e) {
				detailStopped = true;
				stopReason = e.getClass().getSimpleName();
				invalid++;
				skippedDetails++;
				seen.add(contentId);
				continue;
			}
			pause();
			if (detail.isEmpty()) {
				invalid++;
				seen.add(contentId);
				continue;
			}
			switch (converter.convert(row, detail.get())) {
				case Converted converted -> {
					places.add(converted.place());
					seen.add(contentId);
				}
				case Excluded e -> excluded++;
				case Invalid i -> {
					invalid++;
					seen.add(contentId);
				}
			}
		}
		if (detailStopped) {
			log.warn("KTO 상세 조회를 중단합니다: {}건 남음 (다음 실행에서 이어서 조회) ({})", skippedDetails, stopReason);
		}
		return new FetchedPlaces(places, seen, rows.size(), excluded, invalid);
	}

	/** 호출 사이를 띄운다. 쉬는 중 중단되면(종료 중) 인터럽트 플래그를 되돌리고 작업을 실패시킨다. */
	private void pause() {
		if (detailInterval.isZero()) {
			return;
		}
		try {
			Thread.sleep(detailInterval);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new KtoApiException("KTO 상세 호출 중 중단되었습니다");
		}
	}

}
