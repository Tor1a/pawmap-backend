package com.pawmap.place.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * 반려동물 동반 가능 장소 (애그리거트 루트).
 */
@Entity
@Table(name = "place")
public class Place {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Embedded
	private PlaceName name;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 30)
	private PlaceCategory category;

	@Embedded
	private Address address;

	@Embedded
	private Location location;

	@ElementCollection
	@CollectionTable(name = "place_allowed_pet", joinColumns = @JoinColumn(name = "place_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "pet_type", nullable = false, length = 10)
	private Set<PetType> allowedPets = new HashSet<>();

	protected Place() {
	}

	private Place(PlaceName name, PlaceCategory category, Address address, Location location,
			Set<PetType> allowedPets) {
		this.name = Objects.requireNonNull(name, "name");
		this.category = Objects.requireNonNull(category, "category");
		this.address = address;
		this.location = Objects.requireNonNull(location, "location");
		this.allowedPets = new HashSet<>(requireAtLeastOnePet(allowedPets));
	}

	/**
	 * 새 장소를 등록한다. 반려동물 동반 장소이므로 허용 반려동물이 최소 하나 있어야 한다.
	 * @param address 없으면 {@code null}
	 */
	public static Place register(PlaceName name, PlaceCategory category, Address address, Location location,
			Set<PetType> allowedPets) {
		return new Place(name, category, address, location, allowedPets);
	}

	private static Set<PetType> requireAtLeastOnePet(Set<PetType> pets) {
		if (pets == null || pets.isEmpty()) {
			throw new IllegalArgumentException("허용 반려동물은 최소 하나 이상이어야 합니다");
		}
		if (pets.stream().anyMatch(Objects::isNull)) { // Set.of().contains(null)은 NPE를 던지므로 stream으로 검사
			throw new IllegalArgumentException("허용 반려동물에 null이 포함될 수 없습니다");
		}
		return pets;
	}

	public boolean allows(PetType petType) {
		return allowedPets.contains(petType);
	}

	/**
	 * 저장 전에는 비어 있다.
	 */
	public Optional<PlaceId> id() {
		return Optional.ofNullable(id).map(PlaceId::new);
	}

	public PlaceName name() {
		return name;
	}

	public PlaceCategory category() {
		return category;
	}

	public Optional<Address> address() {
		return Optional.ofNullable(address);
	}

	public Location location() {
		return location;
	}

	/**
	 * 허용 반려동물 (enum 선언 순서로 정렬된 읽기 전용 집합).
	 * <p>
	 * 등록할 때는 최소 하나가 필요하지만, SQL 로 직접 넣은 데이터는 비어 있을 수 있다. {@code EnumSet.copyOf} 는 빈
	 * 컬렉션에 예외를 던지므로 쓰지 않는다.
	 */
	public Set<PetType> allowedPets() {
		EnumSet<PetType> sorted = EnumSet.noneOf(PetType.class);
		sorted.addAll(allowedPets);
		return Collections.unmodifiableSet(sorted);
	}

}
