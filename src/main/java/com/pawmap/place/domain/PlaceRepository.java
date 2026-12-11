package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface PlaceRepository {

	Place save(Place place);

	Optional<Place> findById(PlaceId id);

	/**
	 * 장소와 그 근거를 삭제한다. 마지막 근거가 사라지는 장소에 쓴다.
	 */
	void delete(Place place);

	/**
	 * 중심에서 반경 안에 있는 ACTIVE 장소를 가까운 순(같으면 id 오름차순)으로 조회한다.
	 */
	List<Place> findNearby(Location center, SearchRadius radius);

	/**
	 * {@link #findNearby}와 같되, 해당 반려동물을 허용하는 장소만 조회한다.
	 */
	List<Place> findNearbyAllowing(Location center, SearchRadius radius, PetType petType);

	/**
	 * {@link #findNearby}와 같되 은퇴한 장소도 포함한다. 가져오기가 되살릴 후보를 찾는 데 쓴다.
	 */
	List<Place> findNearbyIncludingRetired(Location center, SearchRadius radius);

	/**
	 * 출처 레코드의 근거를 가진 장소를 찾는다. 장소 상태와 무관하게 은퇴한 장소도 찾는다. 같은 출처 레코드의 근거는 하나뿐이므로 장소도 많아야 하나다.
	 */
	Optional<Place> findBySourceRecord(PetDataSource source, SourceRecordId sourceRecordId);

	/**
	 * 출처의 근거가 가리키는 원본 레코드 ID 를 모두 읽는다. 원본에서 사라진 레코드를 찾는 데 쓴다. ACTIVE 장소의 근거만 읽는다.
	 */
	Set<String> findSourceRecordIds(PetDataSource source);

	/**
	 * 출처의 근거가 가리키는 원본 레코드 ID 와 그 근거의 확인일을 읽는다. 바뀌지 않은 레코드를 건너뛰는 데 쓴다. ACTIVE 장소의 근거만 읽는다.
	 */
	Map<String, LocalDate> findVerifiedOnBySourceRecordId(PetDataSource source);

	/**
	 * 카카오 장소 연결 상태가 같은 ACTIVE 장소 id 를 id 오름차순으로 읽는다.
	 */
	List<PlaceId> findIdsByKakaoLinkStatus(KakaoLinkStatus status);

	/**
	 * 저장된 장소의 전체 수.
	 */
	long count();

	/**
	 * 회원 제보를 한 번에 하나씩 처리하도록 현재 트랜잭션이 끝날 때까지 잠근다. 같은 곳을 동시에 제보해도 뒤의 제보가 앞의
	 * 제보가 만든 장소를 보고 연결되게 한다. 트랜잭션 안에서 불러야 한다.
	 */
	void lockForSubmission();

}
