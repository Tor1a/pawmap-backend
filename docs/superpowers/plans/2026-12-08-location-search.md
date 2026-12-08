# 지명 검색(자동완성) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** "명동"처럼 지명을 입력하면 동네·장소 후보가 자동완성으로 뜨고, 고르면 지도가 그곳으로 이동해 주변 반려동물 동반 장소를 보여준다.

**Architecture:** 백엔드에 새 바운디드 컨텍스트 `com.pawmap.geocoding`을 둔다. infrastructure/kakao가 application 포트 `LocationSearcher`를 구현해 카카오 주소 검색·키워드 검색을 부르고, domain `LocationCandidates.merge`가 순서·중복 제거·개수 제한을 정한다. 프론트는 생성된 훅으로 `GET /api/locations/search`를 불러 검색창 드롭다운을 그리고, 고르면 `useMapStore`의 지도 중심을 옮겨 기존 반경 검색이 다시 돌게 한다.

**Tech Stack:** 백엔드 Java 21, Spring Boot 4.1 (RestClient, Jackson 3, Bean Validation), JUnit 5·AssertJ·MockRestServiceServer·@WebMvcTest. 프론트 React 19, TypeScript, Vite, react-query, zustand, orval, MSW, vitest.

**Spec:** `docs/superpowers/specs/2026-12-07-location-search-design.md`

## Global Constraints

- AGENTS.md DDD 규칙: `geocoding.domain`에 Spring 의존 금지. 의존 방향 presentation → application → domain ← infrastructure. `place` 컨텍스트의 클래스를 import하지 않는다.
- 커밋하지 않는다. 각 Task 끝의 "Commit" 단계는 생략하고, 사람이 `/commit`으로 결정한다.
- 테스트 이름은 기존처럼 한글 메서드명, 탭 들여쓰기, AssertJ (백엔드). 프론트는 기존 vitest·Testing Library 스타일.
- API: `GET /api/locations/search?q=` → 200 `[{kind, name, address?, lat, lng}]` 최대 10개 / 400 q 누락·strip 후 0자·50자 초과 / 502 두 검색 모두 실패 / 503 키 미설정. 오류는 ProblemDetail(`application/problem+json`).
- `kind`: `REGION`(주소 검색) | `PLACE`(키워드 검색). REGION의 `name`=`address_name`, `address` 생략. PLACE의 `name`=`place_name`, `address`=도로명 주소 → 없으면 지번 주소 → 둘 다 없으면 생략.
- 카카오: base `https://dapi.kakao.com`, 주소 `/v2/local/search/address.json?query=..&size=5`, 키워드 `/v2/local/search/keyword.json?query=..&size=10`, 헤더 `Authorization: KakaoAK {키}`, connect 2초 / read 3초, 순차 호출.
- 합치기: REGION 먼저 → PLACE, 각자 카카오 순서 유지, 이름이 같고 좌표가 소수 4자리 반올림까지 같으면 먼저 것만, 최대 10개.
- 키 설정: `pawmap.kakao.rest-api-key=${KAKAO_REST_API_KEY:}`, `pawmap.kakao.base-url=https://dapi.kakao.com`. `build.gradle` test 태스크에 `systemProperty 'pawmap.kakao.rest-api-key', ''`.
- 키·카카오 응답 원문은 예외 메시지·로그·API 응답에 넣지 않는다.
- openapi.yaml은 presentation Task에서 같이 고친다 (깨지지 않는 변경, 엔드포인트 추가만).
- 프론트: 300ms 디바운스, strip 후 1자 이상일 때만 호출, ↑/↓/Enter/Esc.

## Review Focus

1. 카카오가 `x`/`y`를 빈 문자열이나 숫자가 아닌 값으로 준 문서 → 그 문서만 건너뛰고 나머지는 후보로 낸다. (Task 3 테스트 `좌표가_비었거나_잘못된_문서는_건너뛴다`)
2. 한쪽 검색만 실패(예: 주소 검색 5xx, 키워드 정상) → 200으로 키워드 결과만. (Task 2 테스트 `한쪽이_실패하면_남은_쪽_결과를_준다`)
3. 검색어에 `&`, `#`, 공백, 한글 등 특수문자 → 카카오 요청의 query 파라미터로 올바르게 인코딩된다. (Task 3 테스트 `검색어를_인코딩해_보낸다`)
4. 사용자가 빠르게 타이핑 → 마지막 입력 300ms 뒤 한 번만 요청, 늦게 도착한 이전 응답이 최신 목록을 덮지 않는다. (Task 6 테스트 `디바운스가_끝난_뒤_한_번만_요청한다`; 응답 순서는 react-query 쿼리 키가 검색어별이라 보장됨)
5. 후보를 고른 뒤 이전에 열려 있던 장소 상세 → 새 지역에서는 맞지 않으므로 닫힌다. (Task 6 테스트 `후보를_고르면_지도_중심이_옮겨지고_상세가_닫힌다`)

---

## 백엔드 (`pawmap-backend`, worktree `~/orca/workspaces/pawmap-backend/location-search`, 브랜치 `Tor1a/location-search`)

### Task 1: 도메인 — 검색어·좌표·후보·합치기 규칙

**Files:**
- Create: `src/main/java/com/pawmap/geocoding/domain/SearchKeyword.java`, `Coordinates.java`, `CandidateKind.java`, `LocationCandidate.java`, `LocationCandidates.java`
- Test: `src/test/java/com/pawmap/geocoding/domain/SearchKeywordTest.java`, `CoordinatesTest.java`, `LocationCandidateTest.java`, `LocationCandidatesTest.java`

**Interfaces:**
- Produces:
  - `record SearchKeyword(String value)` — 생성자에서 `strip()` 후 저장, null·0자·50자 초과면 `IllegalArgumentException`. `static final int MAX_LENGTH = 50`.
  - `record Coordinates(double lat, double lng)` — NaN·범위(-90~90, -180~180) 밖이면 IAE.
  - `enum CandidateKind { REGION, PLACE }`
  - `record LocationCandidate(CandidateKind kind, String name, String address, Coordinates coordinates)` — `address`는 nullable. name이 null·공백이면 IAE, kind·coordinates null이면 NPE(`Objects.requireNonNull`). REGION인데 address가 null이 아니면 IAE. address가 공백뿐이면 null로 정규화. name·address는 strip. `static LocationCandidate region(String name, Coordinates)`, `static LocationCandidate place(String name, String address, Coordinates)`.
  - `final class LocationCandidates` — `static List<LocationCandidate> merge(List<LocationCandidate> regions, List<LocationCandidate> places, int limit)`. `static final int MAX = 10`.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `SearchKeywordTest`: `앞뒤_공백을_제거한다`(`" 명동 "` → `"명동"`), `빈_값이나_공백뿐이면_거절한다`(`null`, `""`, `"  "`, `"\t"`), `50자까지_허용하고_51자는_거절한다`(`"가".repeat(50)` OK, `"가".repeat(51)` IAE), `공백_제거_후_길이를_본다`(`" " + "가".repeat(50) + " "` OK).
  - `CoordinatesTest`: `범위_경계는_허용한다`(-90/90, -180/180), `범위_밖이나_NaN은_거절한다`(90.0001, -180.0001, NaN).
  - `LocationCandidateTest`: `REGION은_주소를_가질_수_없다`, `공백_주소는_null로_정규화한다`(`place("명동성당", "  ", c).address()` is null), `이름이_비면_거절한다`.
  - `LocationCandidatesTest`:
    - `동네_결과를_먼저_장소_결과를_뒤에_둔다` — regions `[R1]`, places `[P1, P2]` → `[R1, P1, P2]`.
    - `각_결과의_순서를_유지한다`.
    - `이름과_소수_4자리_좌표가_같으면_먼저_나온_것만_남긴다` — region `("서울 중구 명동", 37.56361, 126.98262)`와 place `("서울 중구 명동", 37.56364, 126.98258)`(4자리 반올림 같음) → region 하나만. 좌표가 `37.5640`처럼 4자리에서 다르면 둘 다 남는다.
    - `이름이_다르면_좌표가_같아도_둘_다_남긴다`.
    - `limit개로_자른다` — regions 5 + places 10, limit 10 → 앞 10개(5 REGION + 5 PLACE).
    - `한쪽이_비어도_동작한다`.

- [ ] **Step 2: 실행해 실패 확인**
  Run: `./gradlew test --tests 'com.pawmap.geocoding.domain.*'`
  Expected: 컴파일 실패 (클래스 없음)

- [ ] **Step 3: 구현** — 위 Interfaces대로. 중복 키는 `(name, Math.round(lat * 10_000), Math.round(lng * 10_000))`, `LinkedHashMap`/`LinkedHashSet`으로 순서 유지.

- [ ] **Step 4: 실행해 통과 확인**
  Run: `./gradlew test --tests 'com.pawmap.geocoding.domain.*'`
  Expected: PASS

### Task 2: 애플리케이션 — 포트와 검색 서비스

**Files:**
- Create: `src/main/java/com/pawmap/geocoding/application/LocationSearcher.java`, `SearchLocationsService.java`, `LocationCandidateResult.java`, `LocationSearchUnavailableException.java`, `LocationSearchFailedException.java`
- Test: `src/test/java/com/pawmap/geocoding/application/SearchLocationsServiceTest.java`

**Interfaces:**
- Consumes: Task 1 전부.
- Produces:
  - `interface LocationSearcher { boolean isAvailable(); List<LocationCandidate> searchRegions(SearchKeyword keyword, int size); List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size); }` — 실패 시 `RuntimeException`(구현이 `LocationSearchFailedException`을 던짐).
  - `record LocationCandidateResult(String kind, String name, String address, double lat, double lng)` — kind는 enum 이름 문자열, address nullable. `static LocationCandidateResult from(LocationCandidate)`.
  - `@Service class SearchLocationsService` — 생성자 `SearchLocationsService(LocationSearcher searcher)`, `List<LocationCandidateResult> search(String rawKeyword)`. 상수 `REGION_SIZE = 5`, `PLACE_SIZE = 10`.
  - `class LocationSearchUnavailableException extends RuntimeException`, `class LocationSearchFailedException extends RuntimeException` (메시지만 받는 생성자 + 메시지·cause 생성자).

- [ ] **Step 1: 실패하는 테스트 작성** (가짜 `LocationSearcher`를 테스트 안 람다/익명 클래스로)
  - `키가_없으면_Unavailable` — `isAvailable()=false` → `LocationSearchUnavailableException`, search 메서드는 호출되지 않음.
  - `검색어가_잘못되면_IAE` — `"  "` → `IllegalArgumentException` (검색기 호출 전).
  - `동네와_장소를_합쳐_Result로_변환한다` — regions `[region("서울 중구 명동", 37.5636, 126.9826)]`, places `[place("명동성당", "서울 중구 명동길 74", 37.5633, 126.9873)]` → `[("REGION","서울 중구 명동",null,37.5636,126.9826), ("PLACE","명동성당","서울 중구 명동길 74",37.5633,126.9873)]`. 검색기가 받은 size가 각각 5, 10.
  - `한쪽이_실패하면_남은_쪽_결과를_준다` — searchRegions가 `LocationSearchFailedException` → places 결과만. 반대 경우도.
  - `둘_다_실패하면_Failed` — 둘 다 예외 → `LocationSearchFailedException`.

- [ ] **Step 2: 실행해 실패 확인** — Run: `./gradlew test --tests 'com.pawmap.geocoding.application.*'` / Expected: 컴파일 실패

- [ ] **Step 3: 구현** — `search`: `new SearchKeyword(raw)` → `isAvailable` 확인 → 두 검색을 각각 try/catch(`RuntimeException`), 실패는 `log.warn("{} 검색 실패: {}", "주소"|"키워드", e.getClass().getSimpleName())`(메시지 제외) → 둘 다 실패면 Failed → `LocationCandidates.merge(regions, places, LocationCandidates.MAX)` → `from` 변환. 트랜잭션 없음.

- [ ] **Step 4: 실행해 통과 확인** — 같은 명령, PASS

### Task 3: 인프라 — 카카오 로컬 API 어댑터와 설정

**Files:**
- Create: `src/main/java/com/pawmap/geocoding/infrastructure/kakao/KakaoLocalProperties.java`, `KakaoLocalConfiguration.java`, `KakaoLocalLocationSearcher.java`, `KakaoAddressResponse.java`, `KakaoKeywordResponse.java`
- Modify: `src/main/resources/application.properties` (끝에 `pawmap.kakao.*` 두 줄과 주석), `build.gradle:40-45` (test 태스크에 키 비우기), `.env.example` (`KAKAO_REST_API_KEY=` + 주석 "카카오 로컬 REST API 키 (지도용 JavaScript 키와 다름)")
- Test: `src/test/java/com/pawmap/geocoding/infrastructure/kakao/KakaoLocalLocationSearcherTest.java`, `KakaoLocalConfigurationTest.java`

**Interfaces:**
- Consumes: `LocationSearcher`, `LocationSearchFailedException`(Task 2), Task 1 도메인.
- Produces:
  - `@ConfigurationProperties("pawmap.kakao") record KakaoLocalProperties(String restApiKey, String baseUrl)` — `toString()`에서 키 제외 (KcisaProperties 방식).
  - `class KakaoLocalLocationSearcher implements LocationSearcher` — 생성자 `(RestClient.Builder builder, KakaoLocalProperties properties)`. `isAvailable()` = 키가 null·공백이 아님.
  - `record KakaoAddressResponse(List<Document> documents)`, `record Document(@JsonProperty("address_name") String addressName, String x, String y)` (중첩 record).
  - `record KakaoKeywordResponse(List<Document> documents)`, `Document(place_name, road_address_name, address_name, x, y)`.
  - `@Configuration class KakaoLocalConfiguration` — `@EnableConfigurationProperties(KakaoLocalProperties.class)`, `KakaoLocalLocationSearcher` 빈. `SimpleClientHttpRequestFactory` connect 2초 / read 3초. RestClient.Builder는 Boot 빈을 쓰지 않고 `KcisaConfiguration.restClientBuilder`와 같은 방식으로 새로 만든다(다른 컨텍스트 infrastructure를 import하지 않도록 같은 3줄을 이 클래스에 둔다).

- [ ] **Step 1: 실패하는 테스트 작성** (`KcisaApiClientTest`처럼 `MockRestServiceServer.bindTo(builder)`, base `https://kakao.test`)
  - `주소_검색은_경로_query_size_헤더를_맞춰_보낸다` — `requestTo(startsWith(BASE + "/v2/local/search/address.json"))`, `queryParam("query", "명동")`, `queryParam("size", "5")`, `header("Authorization", "KakaoAK k")`.
  - `키워드_검색은_size_10으로_보낸다`.
  - `검색어를_인코딩해_보낸다` — 검색어 `"a&b #c"` → `queryParam("query", "a&b #c")`가 매칭(디코딩 기준)되고 다른 파라미터가 생기지 않음.
  - `주소_결과를_REGION으로_바꾼다` — `{"documents":[{"address_name":"서울 중구 명동","x":"126.9826","y":"37.5636"}]}` → `region("서울 중구 명동", (37.5636, 126.9826))`.
  - `키워드_결과는_도로명_주소를_우선한다` — road 있음 → road, road `""` → address_name, 둘 다 `""` → null.
  - `좌표가_비었거나_잘못된_문서는_건너뛴다` — 문서 3개 중 `x:""`, `y:"abc"`, 정상 → 정상 1개만.
  - `5xx나_4xx면_Failed` — `withServerError()`, `withStatus(UNAUTHORIZED)` → `LocationSearchFailedException`, 메시지에 `"k"`(키) 미포함.
  - `연결_실패면_Failed` — `withException(new IOException())`.
  - `본문이_없거나_documents가_null이면_빈_목록`.
  - `키가_공백이면_사용할_수_없다` — `isAvailable()` false.
  - `KakaoLocalConfigurationTest`: `ApplicationContextRunner`로 `KakaoLocalConfiguration` + `pawmap.kakao.base-url` 설정 시 `LocationSearcher` 빈이 생기고 `toString`에 키가 없다.

- [ ] **Step 2: 실행해 실패 확인** — Run: `./gradlew test --tests 'com.pawmap.geocoding.infrastructure.*'` / Expected: 컴파일 실패

- [ ] **Step 3: 구현** — URI는 `UriComponentsBuilder.fromUriString(baseUrl + path).queryParam("query", keyword.value()).queryParam("size", size).encode().build().toUri()`. 헤더 `HttpHeaders.AUTHORIZATION`. 예외는 `RestClientException`을 잡아 `new LocationSearchFailedException("카카오 " + 종류 + " 검색 실패 (" + 상태코드 또는 예외 클래스명 + ")")`로, cause는 연결하지 않는다(응답 본문 노출 방지). 좌표 파싱 실패·`Coordinates`/`LocationCandidate` IAE는 그 문서만 건너뜀.

- [ ] **Step 4: 설정 반영** — application.properties, build.gradle, .env.example (Files 목록대로).

- [ ] **Step 5: 실행해 통과 확인** — `./gradlew test --tests 'com.pawmap.geocoding.*'` PASS

### Task 4: 프레젠테이션 — 엔드포인트, 오류 매핑, API 명세

**Files:**
- Create: `src/main/java/com/pawmap/geocoding/presentation/LocationController.java`, `LocationCandidateResponse.java`, `LocationSearchExceptionHandler.java`
- Modify: `openapi.yaml` (paths에 `/api/locations/search`, components에 `LocationCandidate` 스키마와 `BadGateway`·`ServiceUnavailable` 응답)
- Test: `src/test/java/com/pawmap/geocoding/presentation/LocationControllerTest.java`

**Interfaces:**
- Consumes: `SearchLocationsService.search(String)`, `LocationCandidateResult`, 두 예외 (Task 2).
- Produces:
  - `GET /api/locations/search` — `@RequestParam(required = false) String q`. null이면 400 (Bean Validation 대신 서비스의 `SearchKeyword` IAE 하나로 400 처리를 통일한다 — 구현자 판단으로 설계의 "`@NotBlank`·`@Size` 둘 다"를 단순화).
  - `record LocationCandidateResponse(String kind, String name, @JsonInclude(NON_NULL) String address, double lat, double lng)`, `static from(LocationCandidateResult)`.
  - `@RestControllerAdvice(assignableTypes = LocationController.class) class LocationSearchExceptionHandler` — IAE → 400, `LocationSearchFailedException` → 502 detail "지명 검색 서비스에 연결하지 못했습니다", `LocationSearchUnavailableException` → 503 detail "지명 검색이 설정되지 않았습니다". 모두 `ProblemDetail`.

- [ ] **Step 1: 실패하는 테스트 작성** (`PlaceControllerTest`처럼 `@WebMvcTest(LocationController.class)` + `@MockitoBean SearchLocationsService`; 어드바이스가 로드되도록 `@Import(LocationSearchExceptionHandler.class)`가 필요하면 추가)
  - `후보를_명세_형식으로_반환한다` — `$[0].kind=="REGION"`, `$[0].address` 없음(`doesNotExist()`), `$[1].address=="서울 중구 명동길 74"`, `lat`·`lng` 숫자.
  - `q가_없으면_400` — 서비스 호출 안 함. `q=`(빈 값)과 서비스가 IAE를 던지는 경우도 400 ProblemDetail.
  - `검색이_모두_실패하면_502_ProblemDetail`, `키가_없으면_503_ProblemDetail` — content type `application/problem+json`, `$.status`.
  - `결과가_없으면_빈_배열`.

- [ ] **Step 2: 실행해 실패 확인** — `./gradlew test --tests 'com.pawmap.geocoding.presentation.*'` / 컴파일 실패

- [ ] **Step 3: 구현** — Interfaces대로. 컨트롤러는 `q == null`이면 `IllegalArgumentException("q는 필수입니다")`.

- [ ] **Step 4: openapi.yaml 수정** — 기존 스타일(인라인 `{ }`)로:
  - `/api/locations/search: get: summary: 지명·장소 후보 검색 (자동완성)`, 파라미터 `q`(required, string, minLength 1, maxLength 50, description "앞뒤 공백 제거 후 1~50자"), 응답 200 `array of LocationCandidate`(maxItems 10), 400 BadRequest, 502 BadGateway, 503 ServiceUnavailable.
  - `LocationCandidate`: required `[kind, name, lat, lng]`, `kind` enum `[REGION, PLACE]`(description 'REGION: 행정구역·주소, PLACE: 장소·역·명소'), `address` description "PLACE만. 도로명 주소 우선, 없으면 지번 주소. 없으면 키 생략".

- [ ] **Step 5: 전체 빌드** — Run: `./gradlew build` / Expected: BUILD SUCCESSFUL (Docker 실행 필요)

- [ ] **Step 6: 실제 키로 수동 확인 (키가 있을 때만)** — `.env/.env.local`에 `KAKAO_REST_API_KEY`가 있으면 `./gradlew bootRun` 후 `curl 'localhost:8080/api/locations/search?q=명동'`가 REGION·PLACE 후보를 돌려준다. env-file-import 브랜치가 아직 develop에 없으면 `KAKAO_REST_API_KEY=... ./gradlew bootRun`.

- [ ] **Step 7: Codex 리뷰** — AGENTS.md 구현자 규칙대로 `codex exec ...` 실행, 결과 요약 후 사람에게 반영 여부 질문.

---

## 프론트엔드 (`pawmap-frontend`, 백엔드 Task 4의 openapi.yaml 기준. 새 worktree·브랜치 `Tor1a/location-search`, develop 기준)

### Task 5: API 타입 생성과 목업

**Files:**
- Modify: `src/shared/api/generated/pawmap.ts` (생성물), `src/shared/api/index.ts` (새 훅·타입 재수출), `src/shared/api/mocks/handlers.ts`
- Create: `src/test/fixtures/locations.ts`
- Test: `src/shared/api/mocks/handlers.test.ts` (추가)

**Interfaces:**
- Produces: 생성된 `useGetApiLocationsSearch(params: { q: string }, options)`, 타입 `LocationCandidate`, `LocationCandidateKind`(orval 생성 이름 그대로 사용). 픽스처 `LOCATION_CANDIDATES: LocationCandidate[]` (명동 REGION 1 + PLACE 2).

- [ ] **Step 1:** `OPENAPI_PATH=~/orca/workspaces/pawmap-backend/location-search/openapi.yaml npm run gen:api` — 생성 파일에 `getApiLocationsSearch`가 생긴다.
- [ ] **Step 2: 실패하는 테스트** — `handlers.test.ts`: `지명_검색은_검색어가_포함된_후보를_준다`(`q=명동` → 3개), `q가_비면_400_ProblemDetail`, `일치하는_후보가_없으면_빈_배열`.
- [ ] **Step 3: 구현** — handlers에 `/api/locations/search` 추가: q strip 후 1~50자 아니면 `problem(400)`, 아니면 `LOCATION_CANDIDATES`에서 name·address에 q가 들어간 것을 최대 10개. `problem()`의 status 타입에 필요한 것만 늘린다.
- [ ] **Step 4:** `npm test` PASS

### Task 6: 검색창 컴포넌트와 화면 연결

**Files:**
- Create: `src/features/location-search/LocationSearch.tsx`, `src/features/location-search/useDebouncedValue.ts`
- Modify: `src/features/map/useMapStore.ts`, `src/App.tsx`, `src/App.css`
- Test: `src/features/location-search/LocationSearch.test.tsx`, `src/features/map/useMapStore.test.ts`(없으면 생성), `src/App.test.tsx`(추가)

**Interfaces:**
- Consumes: Task 5의 훅·타입.
- Produces:
  - `useDebouncedValue<T>(value: T, delayMs: number): T`
  - `<LocationSearch onSelect={(c: LocationCandidate) => void} />` — 자기 입력·열림·하이라이트 상태만 가진다. 지도 store를 직접 import하지 않는다 (기존처럼 App이 기능을 연결).
  - `useMapStore`에 `searchLabel: string | null`, `focusLocation(center: LatLng, label: string)` (center·label 설정, `explored: true`). 기존 `markExplored`는 `searchLabel`도 null로 (지도를 끌면 "명동 주변" 표시가 사라짐).

- [ ] **Step 1: 실패하는 테스트**
  - `LocationSearch.test.tsx` (가짜 타이머 + MSW):
    - `디바운스가_끝난_뒤_한_번만_요청한다` — "명", "명동" 연속 입력 → 300ms 전 요청 0회, 뒤 1회(`q=명동`).
    - `공백만_입력하면_요청하지_않는다`.
    - `후보를_종류와_이름_주소로_보여준다` — REGION은 이름만, PLACE는 이름+주소.
    - `방향키와_Enter로_고른다` — ↓↓ Enter → `onSelect`가 두 번째 후보로 호출, 목록 닫힘, 입력값이 후보 이름으로.
    - `Esc로_닫는다`.
    - `결과가_없으면_안내한다`("검색 결과가 없어요"), `502나_503이면_안내한다`("지금은 지명 검색을 쓸 수 없어요").
  - `useMapStore.test.ts`: `focusLocation은_중심과_라벨을_정하고_탐색으로_표시한다`, `markExplored는_라벨을_지운다`.
  - `App.test.tsx`: `후보를_고르면_지도_중심이_옮겨지고_상세가_닫힌다` — 장소 상세를 연 뒤 검색으로 후보 선택 → `useMapStore.getState().center`가 후보 좌표, 상세 사라짐, 헤더 힌트가 "서울 중구 명동 주변".
- [ ] **Step 2:** `npm test` — 실패 확인
- [ ] **Step 3: 구현**
  - `LocationSearch`: `<input role="combobox" aria-expanded aria-controls>` + `<ul role="listbox">`/`<li role="option" aria-selected>`. 쿼리는 `useGetApiLocationsSearch({ q: debounced.trim() }, { query: { enabled: debounced.trim().length > 0, staleTime: 60_000 } })`. 입력 최대 50자(`maxLength={50}`).
  - `App.tsx`: 헤더의 `PetTypeFilter` 위에 `<LocationSearch onSelect={...}>`. onSelect → `focusLocation({lat, lng}, c.name)`, `setSelectedPlaceId(null)`. 힌트: `searchLabel ? \`${searchLabel} 주변\` : LOCATION_HINT[locationStatus]`. 제목 "내 주변 반려동물 동반 장소"는 "반려동물 동반 장소"로.
  - CSS: 드롭다운을 검색창 아래 절대 위치, 기존 사이드바 색·간격 변수 사용.
- [ ] **Step 4:** `npm run lint && npm test && npm run build` 모두 통과
- [ ] **Step 5: 수동 확인** — 백엔드(이 기능 브랜치, 카카오 키 설정) + `npm run dev`(`VITE_USE_MOCK=false`)로 "명동" 입력 → 후보 → 선택 → 지도 이동·주변 장소 표시. 키가 없으면 `VITE_USE_MOCK=true`로 목업 흐름만 확인.
- [ ] **Step 6: Codex 리뷰** — 프론트 AGENTS.md 규칙대로.
