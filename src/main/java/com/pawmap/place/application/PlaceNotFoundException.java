package com.pawmap.place.application;

import com.pawmap.common.exception.NotFoundException;

public class PlaceNotFoundException extends NotFoundException {

	public PlaceNotFoundException(long id) {
		super("장소를 찾을 수 없습니다: id=" + id);
	}

}
