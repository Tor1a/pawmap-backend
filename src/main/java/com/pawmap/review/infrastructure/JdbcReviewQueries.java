package com.pawmap.review.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.pawmap.review.application.ReviewQueries;
import com.pawmap.review.application.ReviewRow;
import com.pawmap.review.application.ReviewSummaryResult;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 리뷰 조회 전용 쿼리 (읽기 모델). review 테이블을 직접 집계한다.
 */
@Repository
class JdbcReviewQueries implements ReviewQueries {

	private final NamedParameterJdbcTemplate jdbc;

	JdbcReviewQueries(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<ReviewRow> page(long placeId, int page, int size) {
		return jdbc.query("""
				SELECT id, place_id, member_id, with_dog, with_cat, size_small, size_medium, size_large,
				       visited_area, revisit, comment, created_at, updated_at
				FROM review
				WHERE place_id = :placeId AND NOT hidden
				ORDER BY created_at DESC, id DESC
				LIMIT :limit OFFSET :offset
				""", new MapSqlParameterSource().addValue("placeId", placeId)
			.addValue("limit", size)
			.addValue("offset", (long) page * size), JdbcReviewQueries::toRow);
	}

	@Override
	public long count(long placeId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM review WHERE place_id = :placeId AND NOT hidden",
				new MapSqlParameterSource("placeId", placeId), Long.class);
		return count == null ? 0 : count;
	}

	@Override
	public Map<Long, ReviewSummaryResult> summaries(Set<Long> placeIds) {
		Map<Long, ReviewSummaryResult> result = new HashMap<>();
		if (placeIds.isEmpty()) {
			return result;
		}
		jdbc.query("""
				SELECT place_id,
				       count(*) AS review_count,
				       SUM(CASE WHEN with_dog THEN 1 ELSE 0 END) AS dog,
				       SUM(CASE WHEN with_cat THEN 1 ELSE 0 END) AS cat,
				       SUM(CASE WHEN size_small THEN 1 ELSE 0 END) AS small,
				       SUM(CASE WHEN size_medium THEN 1 ELSE 0 END) AS medium,
				       SUM(CASE WHEN size_large THEN 1 ELSE 0 END) AS large,
				       SUM(CASE WHEN visited_area = 'INDOOR' THEN 1 ELSE 0 END) AS indoor,
				       SUM(CASE WHEN visited_area = 'OUTDOOR_ONLY' THEN 1 ELSE 0 END) AS outdoor_only,
				       SUM(CASE WHEN visited_area = 'PARTIAL' THEN 1 ELSE 0 END) AS partial,
				       SUM(CASE WHEN revisit THEN 1 ELSE 0 END) AS revisit_count
				FROM review
				WHERE place_id = ANY(:ids) AND NOT hidden
				GROUP BY place_id
				""", new MapSqlParameterSource("ids", placeIds.toArray(Long[]::new)), (ResultSet rs) -> {
			result.put(rs.getLong("place_id"),
					new ReviewSummaryResult(rs.getLong("review_count"), rs.getLong("dog"), rs.getLong("cat"),
							rs.getLong("small"), rs.getLong("medium"), rs.getLong("large"), rs.getLong("indoor"),
							rs.getLong("outdoor_only"), rs.getLong("partial"), rs.getLong("revisit_count")));
		});
		return result;
	}

	private static ReviewRow toRow(ResultSet rs, int rowNum) throws SQLException {
		List<String> pets = new ArrayList<>();
		if (rs.getBoolean("with_dog")) {
			pets.add("DOG");
		}
		if (rs.getBoolean("with_cat")) {
			pets.add("CAT");
		}
		List<String> sizes = new ArrayList<>();
		if (rs.getBoolean("size_small")) {
			sizes.add("SMALL");
		}
		if (rs.getBoolean("size_medium")) {
			sizes.add("MEDIUM");
		}
		if (rs.getBoolean("size_large")) {
			sizes.add("LARGE");
		}
		return new ReviewRow(rs.getLong("id"), rs.getLong("place_id"), rs.getLong("member_id"), pets, sizes,
				rs.getString("visited_area"), rs.getBoolean("revisit"), rs.getString("comment"),
				rs.getObject("created_at", java.time.OffsetDateTime.class).toInstant(),
				rs.getObject("updated_at", java.time.OffsetDateTime.class).toInstant());
	}

}
