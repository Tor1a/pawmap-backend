package com.pawmap.place.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceMatcherTest {

	private final PlaceMatcher matcher = new PlaceMatcher();

	private static final Location HERE = new Location(37.5665, 126.9780);

	/** 북쪽으로 약 m 미터 떨어진 곳 (위도 1도 ≈ 111,195m, 평균 반지름 구 기준) */
	private static Location north(double meters) {
		return new Location(HERE.lat() + meters / 111_195.08, HERE.lng());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "서울숲|서울숲", "서울숲|서울 숲", "서울숲 공원|서울숲(공원)", "국립중앙박물관|국립 중앙 박물관 (용산)",
			"한국ㆍ현대 미술관|한국·현대미술관", "Pet Cafe|pet-cafe", "ＡＢＣ카페|abc 카페", "멍멍카페|멍멍카페 시청점", "덕수궁|덕수궁 돌담길" })
	void 정리한_이름의_한쪽이_다른_쪽을_포함하고_100m_이내면_같은_장소(String name, String otherName) {
		assertThat(matcher.isSamePlace(new PlaceName(name), HERE, new PlaceName(otherName), north(50))).isTrue();
		assertThat(matcher.isSamePlace(new PlaceName(otherName), north(50), new PlaceName(name), HERE)).isTrue();
	}

	@Test
	void 거리는_100m까지_포함하고_넘으면_다른_장소() {
		PlaceName name = new PlaceName("서울숲");

		assertThat(matcher.isSamePlace(name, HERE, name, north(99.9))).isTrue();
		assertThat(matcher.isSamePlace(name, HERE, name, north(100.5))).isFalse();
	}

	@Test
	void 이름이_서로_포함되지_않으면_가까워도_다른_장소() {
		assertThat(matcher.isSamePlace(new PlaceName("멍멍카페"), HERE, new PlaceName("냥냥카페"), HERE)).isFalse();
	}

	@Test
	void 정리한_이름의_짧은_쪽이_2자보다_짧으면_합치지_않는다() {
		assertThat(matcher.isSamePlace(new PlaceName("숲"), HERE, new PlaceName("서울숲"), HERE)).isFalse();
		assertThat(matcher.isSamePlace(new PlaceName("(A)"), HERE, new PlaceName("A카페"), HERE)).isFalse();
		assertThat(matcher.isSamePlace(new PlaceName("카페"), HERE, new PlaceName("멍멍카페"), HERE)).isTrue();
	}

	@Test
	void 기호만_있는_이름은_정리하면_비므로_어떤_장소와도_합치지_않는다() {
		assertThat(matcher.isSamePlace(new PlaceName("( · )"), HERE, new PlaceName("( · )"), HERE)).isFalse();
	}

	@Test
	void 이름_정리는_공백_괄호_가운뎃점을_지우고_소문자로_바꾼다() {
		assertThat(PlaceMatcher.normalize(" 서울 숲 (Seoul·Forest)ㆍ[A] ")).isEqualTo("서울숲seoulforesta");
	}

}
