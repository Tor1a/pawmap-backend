# 식약처(MFDS) 반려동물 동반출입 음식점 가져오기 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 식품안전나라 동반 업소 엑셀과 I1200(식품접객업) API로 카페·식당을 매일 가져와 `Place`와 MFDS `PetPolicyEvidence`로 저장한다.

**Architecture:** `place/infrastructure/mfds`에 엑셀 클라이언트·I1200 클라이언트·변환기·출처(`MfdsApiSource implements PetPlaceSource`)를 KTO와 같은 모양으로 둔다. 가져오기·병합·제거는 기존 `PlaceImportService.importFrom`을 그대로 쓴다. 새 출처 enum `MFDS`는 V6 마이그레이션과 `openapi.yaml`에 추가한다.

**Tech Stack:** Java 21, Spring Boot 4 `RestClient`, Jackson, `org.dhatim:fastexcel-reader`(테스트 픽스처 작성은 `org.dhatim:fastexcel`), JUnit 5 + AssertJ, `MockRestServiceServer`, Testcontainers(PostGIS).

**Spec:** `docs/superpowers/specs/2026-12-10-foodsafety-import-design.md`

## Global Constraints
- AGENTS.md DDD 규칙: 포트는 `application`, 구현은 `infrastructure`; `domain`에 Spring 의존 금지; 다른 컨텍스트 `domain` import 금지.
- API 변경: `openapi.yaml`의 근거 `source` enum에 `MFDS` 추가(추가형), 설명에 `MFDS: 식품의약품안전처` 추가. 그 밖의 API 모양은 바꾸지 않는다.
- 인증키는 URL **경로**에 들어간다 → 키·전체 URL을 로그·예외 메시지·`toString`·observation 태그에 남기지 않는다(KTO처럼 Boot `RestClient.Builder` 빈을 쓰지 않고 새로 만든다).
- 설정(application.properties, kto 블록 뒤):
  `pawmap.mfds.api-key=${FOODSAFETY_KOREA_API_KEY:}`, `pawmap.mfds.base-url=https://openapi.foodsafetykorea.go.kr/api`,
  `pawmap.mfds.list-url=https://www.foodsafetykorea.go.kr/portal/petKorea/downloadExcel.do`, `pawmap.mfds.lookup-budget=PT40M`, `pawmap.mfds.lookups-per-run=90`,
  `pawmap.mfds.import.enabled=true`, `pawmap.mfds.import.cron=0 5 * * * *` (zone `Asia/Seoul`).
- `build.gradle` 테스트 태스크: `pawmap.mfds.api-key=''`, `pawmap.mfds.import.enabled='false'`. `.env.example`에 `FOODSAFETY_KOREA_API_KEY=` 한 줄(설명 주석 포함).
- 마이그레이션 번호 **V6** (member-auth의 V5가 먼저 병합된다고 가정; 이 브랜치에는 V5가 없어도 Flyway는 V4→V6로 동작한다).
- 허용 반려동물 DOG+CAT, 범위 UNKNOWN, petDedicated false, 카테고리: 일반음식점 → RESTAURANT, 휴게음식점·제과점영업 → CAFE.
- 커밋은 사람이 요청할 때만 — 각 Task의 커밋 단계는 **건너뛰고** 변경만 남긴다. Docker 명령·gradle 테스트는 `DOCKER_CONTEXT=desktop-linux`를 붙인다.

## Review Focus
1. 엑셀의 같은 업소명이 I1200에서 여러 지점(동반 Y가 둘 이상)으로 나오는데 주소가 하나만 같다 → 그 하나에 연결 (Task 2 `multipleYesRowsPickAddressMatch`).
2. I1200 SITE_X/SITE_Y가 빈 문자열·숫자 아님·범위 밖 → 연결 실패(unmatched), 예외로 작업이 죽지 않는다 (Task 2 `badCoordinatesUnmatched`).
3. 엑셀 업소주소에 괄호가 없거나 쉼표가 먼저 나오는 주소("…로 10, 2층") → 정규화가 같은 값을 낸다 (Task 2 `normalizeAddressCutsAtCommaOrParen`).
4. 40분 상한에 닿은 실행 → 남은 새 레코드는 invalid로 세고 seen에 넣어 제거를 막는다 (Task 4 `budgetExceededStopsLookupsAndCountsRestInvalid`).
5. Content-Disposition 파일명이 없거나 형식이 다르다 → 기준일 없이 진행(verifiedOn은 I1200 날짜 또는 실행 날짜) (Task 3 `missingFilenameDateIsEmpty`).

---

### Task 1: 출처 enum MFDS · V6 마이그레이션 · openapi

**Files:**
- Modify: `src/main/java/com/pawmap/place/domain/PetDataSource.java`, `openapi.yaml:99`
- Create: `src/main/resources/db/migration/V6__add_mfds_source.sql`
- Test: `src/test/java/com/pawmap/place/infrastructure/PlaceMigrationV6IntegrationTest.java`

**Interfaces:**
- Produces: `PetDataSource.MFDS` (Javadoc: 식품의약품안전처 반려동물 동반출입 음식점 (식품안전나라)).

- [ ] **Step 1: 실패하는 테스트** — `PlaceMigrationV6IntegrationTest` (기존 `PlaceMigrationV4IntegrationTest` 구성 참고, Testcontainers):
  - `mfdsEvidenceCanBeSaved`: `Place`에 `PetDataSource.MFDS` 근거를 붙여 `PlaceRepository`로 저장·재조회 → 근거 source가 MFDS.
  - `mfdsImportJobCanBeSaved`: `import_job`에 source `MFDS` 행 삽입(`PlaceImportJobRepository` 또는 JdbcTemplate) 성공.
- [ ] **Step 2: 실행해 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests '*PlaceMigrationV6IntegrationTest'` → 컴파일 실패(MFDS 없음).
- [ ] **Step 3: 구현** — enum 추가. V6: `ck_place_pet_evidence_source`, `ck_import_job_source`를 DROP 후 `IN ('KTO', 'KCISA', 'MFDS')`로 다시 만든다(이름 유지, 주석 "도메인 enum(PetDataSource)과 일치해야 한다"). openapi enum `[KTO, KCISA, MFDS]`.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS.

### Task 2: 변환·연결 규칙 (순수)

**Files:**
- Create: `src/main/java/com/pawmap/place/infrastructure/mfds/MfdsListRow.java`, `MfdsBusiness.java`, `MfdsPlaceConverter.java`
- Test: `src/test/java/com/pawmap/place/infrastructure/mfds/MfdsPlaceConverterTest.java`

**Interfaces:**
- Produces:
  - `record MfdsListRow(String name, String industry, String address)` — 엑셀 한 행(업소명, 업종, 업소주소).
  - `record MfdsBusiness(String licenseNo, String name, String industry, String address, String siteX, String siteY, String petOutinYn, String closedOn, String lastUpdated)` — I1200 한 행 (`@JsonIgnoreProperties(ignoreUnknown = true)`, `@JsonProperty`로 LCNS_NO, BSSH_NM, INDUTY_NM, LOCP_ADDR, SITE_X, SITE_Y, PET_OUTIN_YN, CLSBIZ_DT, LAST_UPDT_DTM).
  - `final class MfdsPlaceConverter` (static 메서드):
    - `sealed interface RowCheck permits Candidate, Excluded, Invalid` — `record Candidate(String recordId, PlaceCategory category, MfdsListRow row)`, `record Excluded()`, `record Invalid()`.
    - `static RowCheck check(MfdsListRow row)` — 빈 업소명·업종·주소 → Invalid; 업종이 `일반음식점|휴게음식점|제과점영업` 밖 → Excluded; recordId = `strip+연속공백 1칸(업소명) + "|" + 같은 처리(주소)`, 200자 초과 → Invalid.
    - `static String normalizeAddress(String address)` — 첫 `(` 또는 `,` 앞까지 자르고 모든 공백 제거.
    - `static Optional<MfdsBusiness> match(MfdsListRow row, List<MfdsBusiness> found)` — `petOutinYn == "Y"` && `closedOn` 비었음 && 정규화 주소 같음 && 좌표가 숫자이고 대한민국 범위(위도 33.0~38.7, 경도 124.5~132.0; `Location`은 지구 전체 범위만 검사하므로 변환기에서 따로 검사) → 정확히 1건일 때만.
    - `static ImportedPlace toPlace(Candidate c, MfdsBusiness b, LocalDate listBaseDate, LocalDate today)` — 이름·주소는 엑셀 값, 위도 ← siteY, 경도 ← siteX, 근거 `PetPolicyEvidence`(MFDS, recordId, {DOG, CAT}, UNKNOWN, null, null, null, verifiedOn), petDedicated false. verifiedOn = `lastUpdated` 앞 10자(yyyy-MM-dd) → 못 읽으면 `listBaseDate` → null이면 `today`.

- [ ] **Step 1: 실패하는 테스트** (`MfdsPlaceConverterTest`):
  - `industryMapsToCategory`: 일반음식점 → RESTAURANT, 휴게음식점 → CAFE, 제과점영업 → CAFE; "단란주점" → Excluded; 빈 업소명 → Invalid.
  - `recordIdCollapsesWhitespace`: `" 카페  A ", "서울 마포구  백범로 1"` → `"카페 A|서울 마포구 백범로 1"`; 업소명 190자 + 주소 20자 → Invalid.
  - `normalizeAddressCutsAtCommaOrParen`: `"서울특별시 마포구 백범로 132(1층 염리동)"`, `"서울특별시 마포구 백범로 132, 1층"`, `"서울특별시 마포구 백범로 132"` → 모두 `"서울특별시마포구백범로132"`.
  - `matchRequiresYesOpenAndSameAddress`: 같은 주소인데 Y/폐업일 있음 → empty; N → empty; 빈 값 → empty; Y·폐업 없음 → 그 행.
  - `multipleYesRowsPickAddressMatch`: Y 두 건(주소 다름) 중 엑셀 주소와 같은 한 건 → 그 건; 같은 주소 Y 두 건 → empty.
  - `badCoordinatesUnmatched`: siteX `""` / `"abc"` / `"0"`(범위 밖) → empty (예외 없음).
  - `toPlaceUsesWgs84AndDogCat`: siteX `"126.9167564"`, siteY `"37.555379"` → 위도 37.555379, 경도 126.9167564; allowedPets {DOG, CAT}; scope UNKNOWN; source MFDS.
  - `verifiedOnFallbacks`: lastUpdated `"2026-12-09 17:00:39.555505"` → 2026-12-09; `""` → listBaseDate; 둘 다 없음 → today.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests 'com.pawmap.place.infrastructure.mfds.MfdsPlaceConverterTest'` → 컴파일 실패.
- [ ] **Step 3: 구현** — 기존 `KtoPlaceConverter`, `Location`, `PetPolicyEvidence` 생성 방식을 따른다.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS.

### Task 3: 엑셀·I1200 클라이언트와 설정

**Files:**
- Create: `src/main/java/com/pawmap/place/infrastructure/mfds/MfdsProperties.java`, `MfdsConfiguration.java`, `MfdsListClient.java`, `MfdsBusinessClient.java`, `MfdsApiException.java`, `MfdsLookupException.java`, `MfdsList.java`
- Modify: `build.gradle` (의존성 `implementation 'org.dhatim:fastexcel-reader:<최신 안정판>'`, `testImplementation 'org.dhatim:fastexcel:<같은 버전>'` — Maven Central에서 확인한 최신 안정판, 둘 다 같은 버전; 테스트 시스템 속성), `src/main/resources/application.properties`, `.env.example`
- Test: `src/test/java/com/pawmap/place/infrastructure/mfds/MfdsListClientTest.java`, `MfdsBusinessClientTest.java`, `MfdsConfigurationTest.java`

**Interfaces:**
- Consumes: Task 2 `MfdsListRow`, `MfdsBusiness`.
- Produces:
  - `record MfdsProperties(String apiKey, String baseUrl, String listUrl, Duration lookupBudget)` — `@ConfigurationProperties("pawmap.mfds")`, `toString`에 키 없음.
  - `record MfdsList(List<MfdsListRow> rows, Optional<LocalDate> baseDate)`.
  - `MfdsListClient(RestClient.Builder, MfdsProperties)`: `MfdsList fetch()` — `listUrl`에 POST(본문 없음), 응답 `byte[]`를 fastexcel-reader로 첫 시트 읽기. 첫 행 머리글이 정확히 `연번, 업소명, 업종, 지역, 업소주소`가 아니면 `MfdsApiException`; 데이터 행 0건이면 `MfdsApiException`. 기준일: `Content-Disposition`의 `filename="..."` 값을 UTF-8 URL 디코딩(`+`→공백) 후 정규식 `\((\d{4})\.(\d{2})\.(\d{2})`로 날짜; 없으면 empty.
  - `MfdsBusinessClient(RestClient.Builder, MfdsProperties)`: `MfdsLookup lookup(String name)` → `record MfdsLookup(int totalCount, List<MfdsBusiness> rows)`; URL = `{baseUrl}/{apiKey}/I1200/json/1/100/BSSH_NM={URL 인코딩한 업소명}`. 응답 `{"I1200":{"total_count":"N","RESULT":{"CODE":..,"MSG":..},"row":[...]}}`.
    - `INFO-000` → 결과, `INFO-200`(데이터 없음) → `(0, [])`.
    - 작업 중단 코드 → `MfdsApiException`: `INFO-100`, `INFO-110`, `INFO-300`, `INFO-400`, `ERROR-310`, `ERROR-500`, `ERROR-601`, 그리고 HTTP 401/403/429. (구현 전 식품안전나라 API 문서 "메세지 설명"을 열어 실제 코드 목록과 맞춰 보고, 다르면 보고서에 적는다.)
    - 그 밖의 `ERROR-` 코드·본문 파싱 실패 → `MfdsLookupException`(그 업소만).
    - HTTP 5xx·연결/읽기 실패 → `MfdsLookupException`(연속 횟수는 Task 4가 센다).
  - 두 예외 모두 `RuntimeException`, 메시지에 키·전체 URL 없음.
  - `MfdsConfiguration`: KTO와 같은 방식(새 `RestClient.Builder`, 연결 10s / 읽기 60s), `@EnableConfigurationProperties(MfdsProperties.class)`, 두 클라이언트 빈.

- [ ] **Step 1: 실패하는 테스트** (`MockRestServiceServer.bindTo(builder)`; xlsx 픽스처는 테스트 안에서 `org.dhatim.fastexcel.Workbook`으로 메모리에 만든다):
  - `MfdsListClientTest.readsRowsAndBaseDate`: 머리글 + 2행, `Content-Disposition: attachment; filename="%EB%B0%98%EB%A0%A4%EB%8F%99%EB%AC%BC_%EB%8F%99%EB%B0%98%EA%B0%80%EB%8A%A5_%EC%97%85%EC%86%8C%ED%98%84%ED%99%A9%282026.12.10+18%EC%8B%9C06%EB%B6%84+%EA%B8%B0%EC%A4%80%29.xlsx"` → 2행, baseDate 2026-12-10, 요청 메서드 POST.
  - `missingFilenameDateIsEmpty`: Content-Disposition 없음 → baseDate empty, 행은 읽음.
  - `wrongHeaderThrows`: 머리글 `연번, 이름, …` → `MfdsApiException`.
  - `noDataRowsThrows`: 머리글만 → `MfdsApiException`.
  - `MfdsBusinessClientTest.lookupBuildsPathWithEncodedName`: 업소명 `"카페 A&B"` → 요청 경로가 `/api/testkey/I1200/json/1/100/BSSH_NM=` + 인코딩 값, 응답 2행 → totalCount 2, rows 2.
  - `noDataReturnsEmpty`: `INFO-200` → `(0, [])`.
  - `quotaCodeThrowsApiException`: `INFO-300` → `MfdsApiException`, 메시지에 `testkey` 없음.
  - `notRegisteredThrowsApiException`: `INFO-110` → `MfdsApiException`.
  - `otherErrorCodeThrowsLookupException`: `ERROR-332` → `MfdsLookupException`.
  - `http500ThrowsLookupException`, `http429ThrowsApiException`; 둘 다 메시지에 `testkey` 없음.
  - `MfdsConfigurationTest.toStringHidesKey`.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests 'com.pawmap.place.infrastructure.mfds.*'` → 컴파일 실패.
- [ ] **Step 3: 구현** — 위 Interfaces대로. 업소명 인코딩은 `UriUtils.encodePathSegment(name, UTF_8)`로 하고 `build(true)`로 다시 인코딩하지 않는다. 설정·`build.gradle`·`.env.example`은 Global Constraints 값.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS.

### Task 4: 출처 `MfdsApiSource`와 실행 연결

**Files:**
- Create: `src/main/java/com/pawmap/place/infrastructure/mfds/MfdsApiSource.java`
- Modify: `src/main/java/com/pawmap/place/application/PlaceImportService.java` (`runScheduledMfdsImport()`, `runInitialMfdsImportIfNoEvidence()` — 기존 KTO 메서드와 같은 모양), `src/main/java/com/pawmap/place/presentation/PlaceImportScheduler.java` (`@Scheduled(cron = "${pawmap.mfds.import.cron}", zone = "Asia/Seoul") void importMfds()` — 매시간, `pawmap.mfds.import.enabled`), `PlaceImportStartupListener.java` (MFDS 첫 가져오기, KTO 다음 순서; 세 플래그가 모두 꺼지면 아무것도 안 함), 두 클래스 Javadoc의 출처 목록
- Test: `src/test/java/com/pawmap/place/infrastructure/mfds/MfdsApiSourceTest.java`, `src/test/java/com/pawmap/place/application/PlaceImportServiceIntegrationTest.java`(테스트 추가), 기존 스케줄러·기동 리스너 테스트(있으면 MFDS 경우 추가)

**Interfaces:**
- Consumes: Task 2 `MfdsPlaceConverter`, Task 3 `MfdsListClient.fetch()`, `MfdsBusinessClient.lookup(String)`, `MfdsProperties.lookupBudget()`.
- Produces: `@Component class MfdsApiSource implements PetPlaceSource` — `source()` = MFDS, `isAvailable()` = apiKey 비어 있지 않음. 테스트용 생성자 `MfdsApiSource(MfdsListClient, MfdsBusinessClient, MfdsProperties, Clock)`.

`fetch(knownVerifiedOn)` 규칙(스펙 "호출 수·실패 처리"):
- 엑셀 행마다 `check` → Excluded/Invalid는 그대로 셈. 같은 recordId 두 번째 → excluded.
- recordId가 `knownVerifiedOn`에 있으면 조회 없이 seen.
- 중단 상태(이전 조회의 `MfdsApiException`, 연속 `MfdsLookupException` 3회, 이번 실행 조회 수가 `lookupsPerRun`에 닿음, 또는 시작부터 `lookupBudget` 경과 — `Clock`으로 잼)면 조회 없이 seen + invalid.
- `lookup` → `totalCount > 100` 또는 `match` empty → excluded(**seen에 넣지 않음**). 매칭 → `toPlace` → places + seen.
- `MfdsLookupException` → 그 레코드 invalid + seen, 연속 실패 수 증가(성공하면 0으로).
- 엑셀 실패(`MfdsApiException`)는 그대로 던진다(작업 실패).
- 중단되면 `warn` 로그 한 줄: 남은 건수와 이유 클래스 이름만.
- 반환 `FetchedPlaces(places, seen, rawRows = 엑셀 행 수, excluded, invalid)`.

- [ ] **Step 1: 실패하는 테스트** (`MfdsApiSourceTest`, 두 클라이언트를 상속한 가짜, 고정/진행 `Clock`):
  - `newRowIsLookedUpAndConverted`: 엑셀 1행, lookup Y 1건 → places 1, seen에 recordId, lookup 1회.
  - `knownRowIsNotLookedUp`: knownVerifiedOn에 recordId → lookup 0회, seen에 포함, places 0.
  - `unmatchedIsExcludedAndNotSeen`: lookup 결과 N만 → excluded 1, seen에 없음.
  - `tooManyResultsIsUnmatched`: totalCount 101 → excluded, seen에 없음.
  - `apiExceptionStopsAndCountsRestInvalid`: 3행 중 2번째 lookup이 `MfdsApiException` → 1번째 반영, 2·3번째 invalid + seen, lookup 2회.
  - `threeConsecutiveLookupFailuresStop`: 5행, 1~3번째 `MfdsLookupException` → 4·5번째 조회 안 함, invalid 5, seen 5.
  - `lookupFailureCounterResetsOnSuccess`: 실패, 실패, 성공, 실패, 실패, 성공 → 6회 모두 조회.
  - `lookupsPerRunCapStops`: lookupsPerRun 2, 새 행 4 → 2회 조회, 남은 2행 invalid + seen.
  - `budgetExceededStopsLookupsAndCountsRestInvalid`: lookupBudget 1분, 조회마다 Clock 40초 진행 → 2회 조회 후 남은 행 invalid + seen.
  - `duplicateRecordIdCountsExcluded`, `listFailurePropagates`.
  - `PlaceImportServiceIntegrationTest.mfdsSourceMergesWithExistingPlace`: 기존 KCISA 카페(같은 이름·50m 이내)가 있을 때 가짜 MFDS 출처(`PetPlaceSource` 익명 구현, source MFDS) `importFrom` → 장소 수 그대로, 그 장소에 근거 2개(KCISA, MFDS), MFDS 근거 allowedPets {DOG, CAT}.
- [ ] **Step 2: 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests 'com.pawmap.place.infrastructure.mfds.*' --tests '*PlaceImportServiceIntegrationTest'` → 실패.
- [ ] **Step 3: 구현** — `KtoApiSource`의 흐름을 따른다(조회 간 sleep은 두지 않는다: I1200 응답이 이미 약 2초). 스케줄러·기동 리스너·서비스 메서드 추가. 테스트 컨텍스트에서 `PetPlaceSource` 빈이 3개가 돼 깨지는 기존 테스트(`@MockitoSpyBean PetPlaceSource` 등)가 있으면 타입을 구체 클래스로 좁힌다.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS, 이어서 `DOCKER_CONTEXT=desktop-linux ./gradlew build` → BUILD SUCCESSFUL.

### Task 5: 실데이터 확인 (컨트롤러가 직접)

- [ ] `PAWMAP_KCISA_IMPORT_ENABLED=false PAWMAP_KTO_IMPORT_ENABLED=false DOCKER_CONTEXT=desktop-linux ./gradlew bootRun`(첫 기동 MFDS 가져오기, 최대 40분) → `import_job`의 MFDS 행: status, fetched, registered, merged, invalid, excluded 확인; `place`의 CAFE·RESTAURANT 수 증가 확인; 표본 5곳 좌표를 실제 주소와 대조.
- [ ] 결과 보고: 첫 실행이 40분 상한에 닿았으면 남은 건수를 적고, 이어서 채우기는 Task 4 테스트로 확인했다고 적는다.
