package com.pawmap.place.application;

import java.util.Objects;
import java.util.Optional;

import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PlaceName;

/**
 * 카카오에서 찾을 장소의 이름·주소·좌표. 트랜잭션 밖에서 검색하려고 장소에서 꺼내 둔다.
 * @param address 장소 주소. 없으면 비어 있다
 */
record KakaoLinkTarget(PlaceName name, Optional<Address> address, Location location) {

	KakaoLinkTarget {
		Objects.requireNonNull(address, "address");
	}

}
