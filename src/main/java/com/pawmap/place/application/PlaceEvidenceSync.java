package com.pawmap.place.application;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceMatcher;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SourceRecordId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 출처 레코드 하나를 장소 애그리거트에 반영한다. 메서드 호출 하나 = 장소 하나 = 트랜잭션 하나다.
 */
@Service
public class PlaceEvidenceSync {

	private final PlaceRepository placeRepository;

	private final PlaceMatcher placeMatcher = new PlaceMatcher();

	public PlaceEvidenceSync(PlaceRepository placeRepository) {
		this.placeRepository = placeRepository;
	}

	/**
	 * 같은 출처 레코드의 근거가 있으면 갱신하고, 없으면 가까운 같은 장소({@link PlaceMatcher#findSamePlace})에 합치고, 그것도 없으면
	 * 새로 등록한다. 합칠 때는 근거만 더하고 장소의 이름·분류·주소는 바꾸지 않는다.
	 * <p>
	 * 은퇴한 장소도 대상이다. 같은 출처 레코드의 근거가 남아 있거나 같은 장소로 판정되면 그 장소를 되살린다(장소 ID 가 이어진다).
	 * 되살림은 기존 장소에 근거가 붙은 것이므로 {@link SyncOutcome#MERGED} 로 센다.
	 * @param retiring 이번 가져오기에서 제거될 같은 출처의 레코드. 이 레코드의 근거만 있는 장소에는 합칠 수 있다
	 * @param seenRecordIds 이번 가져오기에서 원본으로부터 받은 같은 출처의 레코드 ID. 은퇴한 장소의 남은 근거 레코드가 여기
	 * 있으면 그 장소는 다른 레코드에 합치지 않는다
	 */
	@Transactional
	public SyncOutcome sync(ImportedPlace imported, Set<SourceRecordId> retiring, Set<String> seenRecordIds) {
		PetPolicyEvidence evidence = imported.evidence();
		PetDataSource source = evidence.source();

		Optional<Place> existing = placeRepository.findBySourceRecord(source, evidence.sourceRecordId());
		if (existing.isPresent()) {
			Place place = existing.get();
			if (place.isRetired()) {
				place.revive(evidence);
				placeRepository.save(place);
				return SyncOutcome.MERGED;
			}
			place.applyEvidence(evidence);
			placeRepository.save(place);
			return SyncOutcome.UPDATED;
		}

		Optional<Place> samePlace = placeMatcher.findSamePlace(imported.name(), imported.location(), source, retiring,
				seenRecordIds,
				placeRepository.findNearbyIncludingRetired(imported.location(), placeMatcher.candidateRadius()));
		if (samePlace.isPresent()) {
			Place place = samePlace.get();
			if (place.isRetired()) {
				place.revive(evidence);
			}
			else {
				place.applyEvidence(evidence);
			}
			placeRepository.save(place);
			return SyncOutcome.MERGED;
		}

		placeRepository.save(Place.register(imported.name(), imported.category(), imported.address(),
				imported.location(), imported.petDedicated(), List.of(evidence)));
		return SyncOutcome.REGISTERED;
	}

	/**
	 * 원본에서 사라진 출처 레코드의 근거를 제거한다. 그 근거가 장소의 마지막 근거면 장소를 지우지 않고 은퇴시킨다(근거는 남은
	 * 근거로 그대로 둔다). 이미 은퇴한 장소의 남은 근거는 제거 대상이 아니다.
	 */
	@Transactional
	public SyncOutcome remove(PetDataSource source, SourceRecordId sourceRecordId) {
		Optional<Place> found = placeRepository.findBySourceRecord(source, sourceRecordId);
		if (found.isEmpty() || found.get().isRetired()) {
			return SyncOutcome.NOT_FOUND;
		}
		Place place = found.get();
		if (place.isOnlyEvidence(source, sourceRecordId)) {
			place.retire();
			placeRepository.save(place);
			return SyncOutcome.PLACE_RETIRED;
		}
		place.removeEvidence(source, sourceRecordId);
		placeRepository.save(place);
		return SyncOutcome.EVIDENCE_REMOVED;
	}

}
