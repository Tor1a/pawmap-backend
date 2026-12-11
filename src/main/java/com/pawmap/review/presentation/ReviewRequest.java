package com.pawmap.review.presentation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.pawmap.review.application.ReviewCommand;
import jakarta.validation.constraints.NotNull;

/**
 * openapi.yaml 의 ReviewRequest. enum 값·체크 항목 규칙은 서비스·도메인이 검증한다 (모두 400).
 */
record ReviewRequest(List<String> pets, List<String> sizes, String visitedArea, @NotNull Boolean revisit,
		String comment) {

	ReviewCommand toCommand() {
		return new ReviewCommand(toSet(pets), toSet(sizes), visitedArea, revisit, comment);
	}

	/** 중복은 하나로 합친다. null 원소는 그대로 넘겨 서비스가 400 으로 거부하게 한다. */
	private static Set<String> toSet(List<String> values) {
		return values == null ? Set.of() : new HashSet<>(values);
	}

}
