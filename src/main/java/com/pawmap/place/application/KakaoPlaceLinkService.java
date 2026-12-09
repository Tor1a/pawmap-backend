package com.pawmap.place.application;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.KakaoPlaceCandidate;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.KakaoPlaceMatcher;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

/**
 * 아직 확인하지 않은 장소마다 카카오 장소를 찾아 연결하는 유스케이스.
 * <p>
 * 클래스 전체의 트랜잭션은 없다. 카카오 검색은 트랜잭션 밖에서 하고, 결과 반영은 장소 하나 = 트랜잭션 하나다
 * ({@link KakaoPlaceLinkWriter}). 검색에 실패한 장소는 UNCHECKED 로 남아 다음 실행에서 다시 시도한다.
 * <p>
 * 카카오 장애만 연속 실패로 세어 이번 실행을 멈춘다. 장소 하나에만 해당하는 실패(검색어 오류, 저장 오류 등)는 건너뛰고 계속하며,
 * 연속 장애 수를 늘리지도 끊지도 않는다.
 */
@Service
public class KakaoPlaceLinkService {

	/** 카카오 장애({@link KakaoPlaceSearchUnavailableException})가 이만큼 연속으로 나면 이번 실행을 멈춘다 */
	static final int MAX_CONSECUTIVE_OUTAGES = 5;

	private static final Logger log = LoggerFactory.getLogger(KakaoPlaceLinkService.class);

	private final KakaoPlaceSearch kakaoPlaceSearch;

	private final PlaceRepository placeRepository;

	private final KakaoPlaceLinkWriter writer;

	private final KakaoPlaceMatcher matcher = new KakaoPlaceMatcher();

	/** 같은 인스턴스에서 두 실행이 겹치지 않게 한다 */
	private final AtomicBoolean running = new AtomicBoolean(false);

	public KakaoPlaceLinkService(KakaoPlaceSearch kakaoPlaceSearch, PlaceRepository placeRepository,
			KakaoPlaceLinkWriter writer) {
		this.kakaoPlaceSearch = kakaoPlaceSearch;
		this.placeRepository = placeRepository;
		this.writer = writer;
	}

	/**
	 * UNCHECKED 장소를 id 순으로 카카오 장소와 연결한다. 검색을 쓸 수 없거나 이미 실행 중이면 건너뛴다.
	 */
	public KakaoLinkResult linkUnchecked() {
		if (!kakaoPlaceSearch.isAvailable()) {
			log.info("카카오 장소 연결 건너뜀: 카카오 검색이 설정되지 않음");
			return KakaoLinkResult.skippedRun();
		}
		if (!running.compareAndSet(false, true)) {
			log.info("카카오 장소 연결 건너뜀: 이미 실행 중");
			return KakaoLinkResult.skippedRun();
		}
		try {
			KakaoLinkResult result = linkAll(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.UNCHECKED));
			log.info("카카오 장소 연결 완료: linked={}, notFound={}, failed={}, stoppedEarly={}", result.linked(),
					result.notFound(), result.failed(), result.stoppedEarly());
			return result;
		}
		finally {
			running.set(false);
		}
	}

	private KakaoLinkResult linkAll(List<PlaceId> placeIds) {
		int linked = 0;
		int notFound = 0;
		int failed = 0;
		int consecutiveOutages = 0;
		for (PlaceId placeId : placeIds) {
			try {
				switch (linkOne(placeId)) {
					case LINKED -> linked++;
					case NOT_FOUND -> notFound++;
					case SKIPPED -> {
					}
				}
				consecutiveOutages = 0;
			}
			catch (KakaoPlaceSearchUnavailableException e) {
				log.warn("카카오 장소 연결 실패(카카오 장애): placeId={}", placeId.value());
				failed++;
				consecutiveOutages++;
				if (consecutiveOutages >= MAX_CONSECUTIVE_OUTAGES) {
					log.warn("카카오 장소 연결 중단: 카카오 장애 {}회 연속", consecutiveOutages);
					return new KakaoLinkResult(linked, notFound, failed, true, false);
				}
			}
			catch (RuntimeException e) {
				// 이 장소에만 해당하는 실패라 계속한다. 예외 메시지에 요청 정보(인증키 등)가 들어 있을 수 있어 클래스 이름만 남긴다
				log.warn("카카오 장소 연결 실패: placeId={}, error={}", placeId.value(), e.getClass().getSimpleName());
				failed++;
			}
		}
		return new KakaoLinkResult(linked, notFound, failed, false, false);
	}

	private KakaoPlaceLinkWriter.Outcome linkOne(PlaceId placeId) {
		Optional<KakaoLinkTarget> target = writer.findUnchecked(placeId);
		if (target.isEmpty()) {
			return KakaoPlaceLinkWriter.Outcome.SKIPPED;
		}
		KakaoLinkTarget place = target.get();
		List<KakaoPlaceCandidate> candidates = kakaoPlaceSearch.searchNear(place.name(), place.location(),
				matcher.searchRadiusMeters());
		Optional<KakaoPlaceId> match = matcher.findMatch(place.name(), place.address(), place.location(), candidates);
		return writer.apply(placeId, match);
	}

}
