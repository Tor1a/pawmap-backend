package com.pawmap.place.application;

import java.util.List;

import com.pawmap.place.domain.KakaoPlaceCandidate;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PlaceName;

/**
 * 장소 주변의 카카오 장소를 찾는 포트. 구현은 infrastructure 에 둔다.
 */
public interface KakaoPlaceSearch {

	/**
	 * 설정(인증키 등)이 갖춰져 검색할 수 있는지.
	 */
	boolean isAvailable();

	/**
	 * 이름으로 중심 좌표 반경 안의 카카오 장소를 찾는다.
	 * @return 중심에서 가까운 순으로 정렬한 후보. 결과가 정말 0건일 때만 비어 있다
	 * @throws KakaoPlaceSearchUnavailableException 카카오 검색 서비스 자체를 쓸 수 없으면(연결·시간 초과, 5xx, 인증 오류,
	 * 할당량 초과, 빈·깨진 응답, 설정 없음). 다른 장소를 검색해도 실패할 가능성이 높다
	 * @throws RuntimeException 이 장소의 검색에만 해당하는 실패(그 밖의 4xx 등)
	 */
	List<KakaoPlaceCandidate> searchNear(PlaceName name, Location center, int radiusMeters);

}
