package com.pawmap.review.application;

import java.util.List;

public record ReviewPageResult(List<ReviewResult> items, int page, int size, long totalElements) {
}
