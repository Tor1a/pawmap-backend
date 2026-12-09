package com.pawmap.place.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.KakaoPlaceCandidate;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;

/**
 * 카카오 장소 연결 유스케이스 검증. 장소마다 트랜잭션이 실제로 커밋되어야 하므로 {@code @Transactional} 없이 실행하고 직접
 * 정리한다. 카카오 검색은 가짜로 바꾼다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class KakaoPlaceLinkServiceIntegrationTest {

	/** 서울시청 근처 */
	private static final Location CITY_HALL = new Location(37.5665, 126.9780);

	@Autowired
	KakaoPlaceLinkService linkService;

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	FakeKakaoPlaceSearch kakaoSearch;

	@BeforeEach
	@AfterEach
	void cleanUp() {
		kakaoSearch.reset();
		jdbcTemplate.update("DELETE FROM place");
	}

	@Test
	void 맞는_카카오_장소가_있으면_연결한다() {
		Instant before = Instant.now();
		PlaceId id = save("알파카페", at(0));
		kakaoSearch.respond(name -> List.of(candidate("999", "다른가게", at(0)), candidate("123", "알파카페 본점", at(0))));

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(1, 0, 0, false, false));
		Place place = load(id);
		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
		assertThat(place.kakaoPlaceId()).contains(new KakaoPlaceId("123"));
		assertThat(place.kakaoCheckedAt()).hasValueSatisfying(at -> assertThat(at).isAfterOrEqualTo(before.minusSeconds(1)));
		assertThat(kakaoSearch.radii()).containsExactly(500);
	}

	@Test
	void 맞는_카카오_장소가_없으면_NOT_FOUND로_기록한다() {
		PlaceId id = save("알파카페", at(0));
		kakaoSearch.respond(name -> List.of(candidate("999", "다른가게", at(0))));

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 1, 0, false, false));
		Place place = load(id);
		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		assertThat(place.kakaoPlaceId()).isEmpty();
		assertThat(place.kakaoCheckedAt()).isPresent();
	}

	@Test
	void 검색에_실패한_장소는_UNCHECKED로_남기고_나머지는_계속한다() {
		PlaceId failing = save("실패카페", at(0));
		PlaceId linked = save("알파카페", at(1));
		kakaoSearch.respond(name -> {
			if (name.value().equals("실패카페")) {
				throw new IllegalStateException("secret-key-in-message");
			}
			return List.of(candidate("123", "알파카페", at(1)));
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(1, 0, 1, false, false));
		assertThat(load(failing).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
		assertThat(load(failing).kakaoCheckedAt()).isEmpty();
		assertThat(load(linked).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
	}

	@Test
	void 카카오_장애가_연속으로_5번_나면_멈춘다() {
		for (int i = 0; i < 7; i++) {
			save("카페" + i, at(i));
		}
		kakaoSearch.respond(name -> {
			throw new KakaoPlaceSearchUnavailableException("down");
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 0, 5, true, false));
		assertThat(kakaoSearch.searchedNames()).hasSize(5);
		assertThat(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.UNCHECKED)).hasSize(7);
	}

	@Test
	void 성공하면_연속_실패_수를_다시_센다() {
		List<String> names = List.of("실패1", "실패2", "실패3", "실패4", "알파카페", "실패5", "실패6", "실패7", "실패8");
		for (int i = 0; i < names.size(); i++) {
			save(names.get(i), at(i));
		}
		kakaoSearch.respond(name -> {
			if (name.value().startsWith("실패")) {
				throw new KakaoPlaceSearchUnavailableException("down");
			}
			return List.of();
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 1, 8, false, false));
	}

	@Test
	void 장소마다_늘_실패하는_장소가_앞에_몰려_있어도_멈추지_않고_나머지를_처리한다() {
		List<PlaceId> failing = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			failing.add(save("고장" + i, at(i)));
		}
		PlaceId linked = save("알파카페", at(6));
		PlaceId notFound = save("베타카페", at(7));
		kakaoSearch.respond(name -> {
			if (name.value().startsWith("고장")) {
				// 이 장소 검색어에만 생기는 오류(카카오 4xx, 값 객체 변환 오류 등)
				throw new IllegalArgumentException("bad query");
			}
			if (name.value().equals("알파카페")) {
				return List.of(candidate("123", "알파카페", at(6)));
			}
			return List.of();
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(1, 1, 6, false, false));
		assertThat(load(linked).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
		assertThat(load(notFound).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		failing.forEach(id -> assertThat(load(id).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED));
	}

	@Test
	void 장소별_실패는_카카오_장애_연속_횟수를_늘리지_않는다() {
		// 장애 4번 + 장소별 실패 1번 + 장애 1번: 연속 장애는 4, 1로 끊기지 않고 이어진다
		List<String> names = List.of("장애1", "장애2", "장애3", "장애4", "고장", "장애5", "알파카페");
		for (int i = 0; i < names.size(); i++) {
			save(names.get(i), at(i));
		}
		kakaoSearch.respond(name -> {
			if (name.value().startsWith("장애")) {
				throw new KakaoPlaceSearchUnavailableException("down");
			}
			if (name.value().equals("고장")) {
				throw new IllegalArgumentException("bad query");
			}
			return List.of();
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 0, 6, true, false));
		assertThat(kakaoSearch.searchedNames()).doesNotContain("알파카페");
	}

	@Test
	void 빈_응답_같은_카카오_장애면_NOT_FOUND가_아니라_UNCHECKED로_남는다() {
		PlaceId outage = save("알파카페", at(0));
		PlaceId next = save("베타카페", at(1));
		kakaoSearch.respond(name -> {
			if (name.value().equals("알파카페")) {
				throw new KakaoPlaceSearchUnavailableException("empty response");
			}
			return List.of();
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 1, 1, false, false));
		assertThat(load(outage).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
		assertThat(load(outage).kakaoCheckedAt()).isEmpty();
		assertThat(load(next).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
	}

	@Test
	void 이미_확인한_장소는_검색하지_않는다() {
		PlaceId linked = save("연결된카페", at(0));
		PlaceId notFound = save("없는카페", at(1));
		markLinked(linked, "777");
		markNotFound(notFound);
		PlaceId unchecked = save("알파카페", at(2));
		kakaoSearch.respond(name -> List.of());

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 1, 0, false, false));
		assertThat(kakaoSearch.searchedNames()).containsExactly("알파카페");
		assertThat(load(linked).kakaoPlaceId()).contains(new KakaoPlaceId("777"));
		assertThat(load(notFound).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		assertThat(load(unchecked).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
	}

	@Test
	void 검색을_쓸_수_없으면_건너뛰고_아무것도_바꾸지_않는다() {
		PlaceId id = save("알파카페", at(0));
		kakaoSearch.available = false;

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 0, 0, false, true));
		assertThat(kakaoSearch.searchedNames()).isEmpty();
		assertThat(load(id).kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
	}

	@Test
	void 실행_중에_다시_부르면_건너뛴다() throws Exception {
		save("알파카페", at(0));
		CountDownLatch searching = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		kakaoSearch.respond(name -> {
			searching.countDown();
			try {
				release.await(10, TimeUnit.SECONDS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return List.of(candidate("123", "알파카페", at(0)));
		});

		CompletableFuture<KakaoLinkResult> first = CompletableFuture.supplyAsync(linkService::linkUnchecked);
		assertThat(searching.await(10, TimeUnit.SECONDS)).isTrue();
		KakaoLinkResult second = linkService.linkUnchecked();
		release.countDown();

		assertThat(second.skipped()).isTrue();
		assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(new KakaoLinkResult(1, 0, 0, false, false));
		// 끝나면 다시 실행할 수 있다
		assertThat(linkService.linkUnchecked().skipped()).isFalse();
	}

	@Test
	void 검색하는_동안_삭제된_장소는_건너뛴다() {
		PlaceId id = save("알파카페", at(0));
		kakaoSearch.respond(name -> {
			jdbcTemplate.update("DELETE FROM place WHERE id = ?", id.value());
			return List.of(candidate("123", "알파카페", at(0)));
		});

		KakaoLinkResult result = linkService.linkUnchecked();

		assertThat(result).isEqualTo(new KakaoLinkResult(0, 0, 0, false, false));
		assertThat(placeRepository.findById(id)).isEmpty();
	}

	private PlaceId save(String name, Location location) {
		return placeRepository.save(PlaceFixtures.place(name, null, location, PetType.DOG)).id().orElseThrow();
	}

	private Place load(PlaceId id) {
		return placeRepository.findById(id).orElseThrow();
	}

	private void markLinked(PlaceId id, String kakaoPlaceId) {
		Place place = load(id);
		place.linkKakaoPlace(new KakaoPlaceId(kakaoPlaceId), Instant.now());
		placeRepository.save(place);
	}

	private void markNotFound(PlaceId id) {
		Place place = load(id);
		place.markKakaoPlaceNotFound(Instant.now());
		placeRepository.save(place);
	}

	/** 시청에서 북쪽으로 약 i*1km 떨어진 곳 (장소끼리 합쳐지지 않게) */
	private static Location at(int i) {
		return new Location(CITY_HALL.lat() + i * 0.01, CITY_HALL.lng());
	}

	private static KakaoPlaceCandidate candidate(String id, String name, Location location) {
		return new KakaoPlaceCandidate(new KakaoPlaceId(id), new PlaceName(name), location);
	}

	@TestConfiguration
	static class FakeKakaoPlaceSearchConfig {

		@Bean
		@Primary
		FakeKakaoPlaceSearch fakeKakaoPlaceSearch() {
			return new FakeKakaoPlaceSearch();
		}

	}

	static class FakeKakaoPlaceSearch implements KakaoPlaceSearch {

		volatile boolean available = true;

		private volatile Function<PlaceName, List<KakaoPlaceCandidate>> responder = name -> List.of();

		private final List<String> searchedNames = Collections.synchronizedList(new ArrayList<>());

		private final List<Integer> radii = Collections.synchronizedList(new ArrayList<>());

		void respond(Function<PlaceName, List<KakaoPlaceCandidate>> responder) {
			this.responder = responder;
		}

		void reset() {
			available = true;
			responder = name -> List.of();
			searchedNames.clear();
			radii.clear();
		}

		List<String> searchedNames() {
			return List.copyOf(searchedNames);
		}

		List<Integer> radii() {
			return List.copyOf(radii);
		}

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public List<KakaoPlaceCandidate> searchNear(PlaceName name, Location center, int radiusMeters) {
			searchedNames.add(name.value());
			radii.add(radiusMeters);
			return responder.apply(name);
		}

	}

}
