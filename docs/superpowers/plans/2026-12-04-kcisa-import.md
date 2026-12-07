# 한국문화정보원 가져오기 (PR 2/3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 한국문화정보원 반려동물 동반 문화시설 API를 주 1회(+ 빈 DB 첫 기동 시) 가져와 `Place`와 KCISA 근거로 저장·갱신·제거한다.

**Architecture:** `place` 컨텍스트 안. infrastructure/kcisa(클라이언트·변환기)가 application 포트 `PetPlaceSource`를 구현하고,
application `PlaceImportService`가 행마다 트랜잭션 하나로 등록·병합·갱신, 이어서 사라진 행을 제거한다. 실행 기록은
`PlaceImportJob` 애그리거트(V3 `import_job`), 실행은 presentation의 스케줄러·기동 리스너.

**Tech Stack:** Java 21, Spring Boot 4.1 (RestClient, @Scheduled, Jackson 3), JPA/Hibernate, Flyway, PostgreSQL+PostGIS, Testcontainers.

**Spec:** `docs/superpowers/specs/2026-12-04-kcisa-import-design.md` (규칙 번호 1~12는 이 문서의 "변환 규칙")

## Global Constraints
- AGENTS.md DDD 규칙: domain에 Spring 의존 금지(JPA 애너테이션만 허용), 의존 방향 presentation → application → domain ← infrastructure.
- 커밋하지 않는다. 각 Task 끝의 "Commit" 단계는 생략하고, 사용자가 `/commit`으로 결정한다.
- 테스트 이름은 기존처럼 한글 메서드명, 탭 들여쓰기, AssertJ.
- 인증키는 Encoding 키 그대로 URL에 붙인다(재인코딩 금지), 로그에 남기지 않는다. perPage = 3000.
- 기본 cron `0 0 4 * * MON`, zone `Asia/Seoul`. 병합 반경 100m. 제거 안전장치 = 받은 id 수 × 2 < 기준 집합 크기면 제거 건너뜀.
  오래된 RUNNING 기준 1시간.
- 테스트 실행 시 가져오기 자동 실행을 끈다: `build.gradle` test 태스크에 `systemProperty 'pawmap.kcisa.import.enabled', 'false'`.
- openapi.yaml은 바꾸지 않는다(엔드포인트 변경 없음).

## Review Focus
1. API가 `data` 없이 "정상"만 돌려줄 때(perPage 함정) → 작업 FAILED, 아무것도 지우지 않음. (Task 4 테스트)
2. 같은 위치의 같은 출처 두 행(남이섬/남이섬노래박물관) → 두 장소로 등록, 합치지 않음. (Task 6 테스트)
3. 다시 가져올 때 원본이 일부만 옴(기준의 50% 미만) → 제거 건너뜀, `removalSkipped=true`. (Task 6 테스트)
4. 한 행 저장이 예외(예: 다른 장소와 sourceRecordId 충돌) → 그 행만 failed, 나머지 계속, 작업 SUCCEEDED. (Task 6 테스트)
5. 서버가 가져오기 도중 죽어 RUNNING이 남음 → 1시간 뒤 다음 실행이 정리하고 진행. 1시간 안이면 건너뜀. (Task 6 테스트)

---

### Task 1: 도메인 — `Place.hasEvidenceFrom`, `PlaceImportJob`, 저장소 인터페이스

**Files:**
- Modify: `src/main/java/com/pawmap/place/domain/Place.java`
- Modify: `src/main/java/com/pawmap/place/domain/PlaceRepository.java`
- Create: `src/main/java/com/pawmap/place/domain/ImportTrigger.java`, `ImportStatus.java`, `ImportCounts.java`, `PlaceImportJob.java`, `PlaceImportJobRepository.java`
- Test: `src/test/java/com/pawmap/place/domain/PlaceTest.java`(추가), `src/test/java/com/pawmap/place/domain/PlaceImportJobTest.java`

**Interfaces:**
- Produces:
  - `boolean Place.hasEvidenceFrom(PetDataSource source)`
  - `PlaceRepository`: `Optional<Place> findBySourceRecord(PetDataSource, SourceRecordId)`, `Set<String> findSourceRecordIds(PetDataSource)`, `long count()`
  - `enum ImportTrigger { SCHEDULED, STARTUP }`, `enum ImportStatus { RUNNING, SUCCEEDED, FAILED }`
  - `@Embeddable record ImportCounts(int rawRows, int fetched, int registered, int merged, int updated, int evidenceRemoved, int placesDeleted, int invalid, int failed)` — 음수면 IAE, `static ImportCounts zero()`
  - `@Entity PlaceImportJob`: `static start(PetDataSource, ImportTrigger, Instant now)`, `succeed(ImportCounts, boolean removalSkipped, Instant now)`, `fail(String reason, Instant now)`, `boolean isStale(Instant now)`(RUNNING이고 startedAt + 1시간 < now), getters `id()`(Optional<Long>), `source()`, `trigger()`, `status()`, `startedAt()`, `finishedAt()`(Optional), `counts()`, `removalSkipped()`, `failureReason()`(Optional). 전이는 RUNNING에서만(아니면 ISE). reason은 strip 후 1000자로 자른다, 공백이면 IAE.
  - `PlaceImportJobRepository`: `PlaceImportJob save(PlaceImportJob)`, `Optional<PlaceImportJob> findById(long)`, `List<PlaceImportJob> findRunning(PetDataSource)`, `void flush()`

- [ ] **Step 1: 실패 테스트**
  - `PlaceTest`: `출처별_근거_유무를_안다` — KTO 근거만 있는 장소: `hasEvidenceFrom(KTO)` true, `hasEvidenceFrom(KCISA)` false.
  - `PlaceImportJobTest`: `시작하면_RUNNING이고_건수는_0이다`, `성공하면_건수와_종료시각을_기록한다`, `실패하면_사유를_기록한다`, `끝난_작업은_다시_끝낼_수_없다`(ISE), `실패_사유는_1000자로_자른다`, `한시간_넘은_RUNNING만_오래된_작업이다`(59분 false, 61분 true, SUCCEEDED는 false), `건수는_음수일_수_없다`.
- [ ] **Step 2:** `./gradlew test --tests 'com.pawmap.place.domain.*'` → 컴파일 실패 확인.
- [ ] **Step 3:** 구현. `PlaceImportJob` 매핑: 테이블 `import_job`, 컬럼 `source`, `trigger_type`, `status`, `started_at`, `finished_at`, `removal_skipped`, `failure_reason`(text), `ImportCounts`는 `@Embedded`(컬럼 `raw_rows, fetched, registered, merged, updated, evidence_removed, places_deleted, invalid, failed`). `PlaceRepository`의 새 메서드에 javadoc.
- [ ] **Step 4:** 같은 명령 → 통과 (JPA 구현이 없어도 domain 단위 테스트는 돈다; 전체 build는 Task 2 이후).

### Task 2: V3 마이그레이션과 저장소 구현

**Files:**
- Create: `src/main/resources/db/migration/V3__create_import_job.sql`
- Modify: `src/main/java/com/pawmap/place/infrastructure/JpaPlaceRepository.java`, `PlaceJpaRepository.java`
- Create: `src/main/java/com/pawmap/place/infrastructure/JpaPlaceImportJobRepository.java`, `PlaceImportJobJpaRepository.java`
- Test: `src/test/java/com/pawmap/place/infrastructure/JpaPlaceRepositoryIntegrationTest.java`(추가), `src/test/java/com/pawmap/place/infrastructure/PlaceImportJobRepositoryIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1 인터페이스.
- Produces: 위 저장소 구현. `PlaceJpaRepository`: `@Query("SELECT p FROM Place p JOIN p.evidences e WHERE e.source = :source AND e.sourceRecordId.value = :id") Optional<Place> findBySourceRecord(...)`, 네이티브 `SELECT source_record_id FROM place_pet_evidence WHERE source = :source`.

- [ ] **Step 1: V3 SQL** — `import_job(id BIGINT GENERATED BY DEFAULT AS IDENTITY PK, source VARCHAR(10) NOT NULL CHECK IN ('KTO','KCISA'), trigger_type VARCHAR(20) NOT NULL CHECK IN ('SCHEDULED','STARTUP'), status VARCHAR(20) NOT NULL CHECK IN ('RUNNING','SUCCEEDED','FAILED'), started_at TIMESTAMPTZ NOT NULL, finished_at TIMESTAMPTZ, 건수 9개 INT NOT NULL DEFAULT 0 CHECK (>= 0), removal_skipped BOOLEAN NOT NULL DEFAULT false, failure_reason TEXT)`, `CREATE UNIQUE INDEX uq_import_job_running ON import_job (source) WHERE status = 'RUNNING'`. V2처럼 "도메인 enum과 일치해야 한다" 주석.
- [ ] **Step 2: 실패 테스트**
  - `JpaPlaceRepositoryIntegrationTest`: `출처_레코드로_장소를_찾는다`(다른 출처·다른 id는 empty), `출처의_원본_레코드_ID를_모두_읽는다`(KCISA 2개 + KTO 1개 → KCISA 2개만), `장소_수를_센다`.
  - `PlaceImportJobRepositoryIntegrationTest`(@Transactional 없음, 커밋 후 `DELETE FROM import_job`): `작업을_저장하고_다시_읽는다`(건수·removalSkipped·reason 왕복), `같은_출처의_RUNNING은_하나뿐이다`(두 번째 save+flush → `DataIntegrityViolationException`), `끝난_작업은_여러_개_있을_수_있다`, `실행_중_작업을_찾는다`.
- [ ] **Step 3:** `./gradlew test --tests '*JpaPlaceRepositoryIntegrationTest' --tests '*PlaceImportJobRepositoryIntegrationTest'` → 실패 확인.
- [ ] **Step 4:** 구현 → 같은 명령 통과. `PlaceSchemaIntegrationTest`가 깨지면(스키마 검사 방식에 따라) V3 반영.

### Task 3: 변환기 (infrastructure/kcisa)

**Files:**
- Create: `src/main/java/com/pawmap/place/application/ImportedPlace.java`, `FetchedPlaces.java`
- Create: `src/main/java/com/pawmap/place/infrastructure/kcisa/KcisaFacilityRow.java`, `KcisaFacilityConverter.java`
- Test: `src/test/java/com/pawmap/place/infrastructure/kcisa/KcisaFacilityConverterTest.java`

**Interfaces:**
- Produces:
  - `record ImportedPlace(PlaceName name, PlaceCategory category, Address address /*nullable*/, Location location, boolean petDedicated, PetPolicyEvidence evidence)` (application)
  - `record FetchedPlaces(List<ImportedPlace> places, Set<String> seenRecordIds, int rawRows, int excluded, int invalid)` (application)
  - `record KcisaFacilityRow(...)` — Jackson `@JsonProperty`로 한글 키: `시설명`, `카테고리3`, `위도`, `경도`, `도로명주소`, `지번주소`, `기본 정보_장소설명`, `반려동물 동반 가능정보`, `반려동물 전용 정보`, `입장 가능 동물 크기`, `반려동물 제한사항`, `애견 동반 추가 요금`, `최종작성일`. 모르는 키 무시.
  - `class KcisaFacilityConverter { FetchedPlaces convert(List<KcisaFacilityRow> rows) }` (상태 없음, Spring 빈 아님 → `KcisaApiSource`가 생성)

- [ ] **Step 1: 실패 테스트** — 행을 만드는 테스트 헬퍼 `row(...)`(기본값: 카페, Y, 서울 좌표, 해당없음 등). 규칙별:
  - `문화_여가_카테고리이고_동반_Y인_행만_가져온다` — 동물약국 Y, 박물관 N 제외; `excluded` 2.
  - `고양이카페는_가져오지_않는다` — 장소설명 "고양이 카페", "애견카페, 상주묘 있음", 시설명 "냥다방"/"나비야 캣카페"/"고양이정원" 각각 제외. 펜션 이름에 "냥"은 포함.
  - `동반_Y는_DOG다`, `고양이를_허용하는_문장이면_CAT을_더한다`("5kg 미만 강아지, 고양이 입실 가능" → DOG,CAT; 크기 "소형, 고양이" → DOG,CAT), `고양이_불가면_DOG만이다`("고양이 불가, 객실당 최대 2마리", "목줄, 입마개, 고양이 입실 불가").
  - `장소를_한정하는_제한사항은_PARTIAL이다` — "야외만 반려동물 동반 가능", "실외만 동반 가능", "1층 야외테라스만 가능", "대형견 외부 공간만 가능", "루프탑 외 입장 불가", "실내, 루프탑 불가" 각각 PARTIAL; `그_외는_UNKNOWN이다` — "목줄, 배변봉투", "객실당 최대 2마리", "실내 목줄 필수", "제한사항 없음".
  - `카테고리를_바꾼다` — 카페→CAFE, 식당→RESTAURANT, 펜션/호텔→ACCOMMODATION, 박물관/미술관/문예회관→CULTURE, 여행지→TOURIST_SPOT, 여행지+장소설명 "공원"→PARK.
  - `애견카페와_반려동물_전용은_petDedicated다` — 장소설명 "애견카페, 운동장" true, 전용 정보 "반려동물 전용"(펜션) true, "관광지" false.
  - `원문_문장을_담고_해당없음은_비운다` — 크기 "10kg 이하", 제한 "목줄", 요금 "10,000원" 그대로; "해당없음"/"정보없음" → empty; "제한사항 없음", "없음" 유지. verifiedOn = 최종작성일.
  - `원본_레코드_ID는_이름과_주소로_만든다` — `" 남이섬 "`, `"강원도 춘천시  남산면 남이섬길 1"` → `남이섬|강원도 춘천시 남산면 남이섬길 1`; 도로명주소 null → 지번 사용, address도 지번.
  - `같은_원본_레코드는_최종작성일이_늦은_행만_쓴다` — 2022/2025 두 행 → 1곳, 2025 verifiedOn, `excluded` 1.
  - `값이_잘못된_행은_건너뛰고_받은_ID에는_넣는다` — 위도 "abc" → `invalid` 1, places 0, `seenRecordIds`에 포함. 200자 넘는 ID → invalid, seen에는 미포함.
  - `rawRows는_원본_행_수다`.
- [ ] **Step 2:** `./gradlew test --tests '*KcisaFacilityConverterTest'` → 실패.
- [ ] **Step 3:** 구현. 정규식 상수로 규칙 2·3·4 표현(설계 문서 문구 그대로), 공백 정리 = `strip().replaceAll("\\s+", " ")`. 검증 실패는 `IllegalArgumentException`/`NumberFormatException`/`DateTimeParseException`을 잡아 invalid로.
- [ ] **Step 4:** 통과 확인.

### Task 4: API 클라이언트와 `PetPlaceSource` 구현

**Files:**
- Create: `src/main/java/com/pawmap/place/application/PetPlaceSource.java`
- Create: `src/main/java/com/pawmap/place/infrastructure/kcisa/KcisaProperties.java`, `KcisaApiClient.java`, `KcisaPage.java`, `KcisaApiSource.java`, `KcisaApiException.java`
- Modify: `src/main/resources/application.properties`, `.env.example`
- Test: `src/test/java/com/pawmap/place/infrastructure/kcisa/KcisaApiClientTest.java`

**Interfaces:**
- Produces:
  - `interface PetPlaceSource { PetDataSource source(); boolean isAvailable(); FetchedPlaces fetch(); }` (application)
  - `@ConfigurationProperties("pawmap.kcisa") record KcisaProperties(String serviceKey, String baseUrl, String path, int pageSize)`; properties: `pawmap.kcisa.service-key=${KCISA_PET_FACILITY_SERVICE_KEY:}`, `pawmap.kcisa.base-url=https://api.odcloud.kr`, `pawmap.kcisa.path=/api/15111389/v1/uddi:41944402-8249-4e45-9e9d-a52d0a7db1cc`, `pawmap.kcisa.page-size=3000`
  - `KcisaApiClient(RestClient.Builder, KcisaProperties)`: `List<KcisaFacilityRow> fetchAll()` — page 1부터 `totalCount`까지 순회. URI는 `UriComponentsBuilder...queryParam("serviceKey", key).build(true)`로 재인코딩 없이.
  - `KcisaApiSource implements PetPlaceSource` (@Component): source KCISA, `isAvailable()` = 키가 공백 아님, `fetch()` = `new KcisaFacilityConverter().convert(client.fetchAll())`.
  - `KcisaApiException extends RuntimeException` — 메시지에 키를 넣지 않는다.

- [ ] **Step 1: 실패 테스트** (`MockRestServiceServer.bindTo(builder)`, pageSize 2):
  - `모든_페이지를_모은다` — totalCount 3 → page 1(2건), page 2(1건) 요청, 3행 반환.
  - `인증키를_다시_인코딩하지_않는다` — 키 `ab%2Bc%3D%3D` → 요청 URI에 `serviceKey=ab%2Bc%3D%3D` 그대로.
  - `data가_없는_응답이면_실패한다` — `{"code":0,"msg":"정상"}` → `KcisaApiException`.
  - `페이지_건수가_맞지_않으면_실패한다` — currentCount 2인데 data 1건 → 예외.
  - `모은_행_수가_totalCount와_다르면_실패한다` — totalCount 5, 두 번째 페이지가 빈 data → 예외 (무한 루프 없음).
  - `HTTP_오류면_실패하고_키를_노출하지_않는다` — 500 → 예외 메시지에 키 문자열 없음.
- [ ] **Step 2:** `./gradlew test --tests '*KcisaApiClientTest'` → 실패.
- [ ] **Step 3:** 구현. `@EnableConfigurationProperties(KcisaProperties.class)`는 infrastructure/kcisa의 `@Configuration` 하나에. RestClient 타임아웃(연결 10s, 읽기 60s)은 구현자 판단. `.env.example`에 `# 한국문화정보원 반려동물 동반 문화시설(odcloud, data.go.kr 15111389) 인증키 - Encoding 키 그대로` + `KCISA_PET_FACILITY_SERVICE_KEY=`.
- [ ] **Step 4:** 통과 확인.

### Task 5: 작업 기록 서비스

**Files:**
- Create: `src/main/java/com/pawmap/place/application/PlaceImportJobs.java`, `ImportJobResult.java`
- Create: `src/main/java/com/pawmap/common/config/ClockConfig.java` (`@Bean Clock systemClock()` = `Clock.systemUTC()`)
- Test: Task 6 통합 테스트에서 함께 검증

**Interfaces:**
- Produces (`@Service PlaceImportJobs`, 메서드마다 `@Transactional`):
  - `Optional<Long> start(PetDataSource source, ImportTrigger trigger)` — 같은 출처 RUNNING 중 `isStale(now)`는 `fail("중단됨: 1시간 넘게 끝나지 않음")`, 아직 실행 중인 게 남으면 empty. 아니면 `start` 저장 후 `flush`. 동시 시작으로 `DataIntegrityViolationException`이 나면 호출자(`PlaceImportService`)가 잡아 empty로 본다.
  - `ImportJobResult succeed(long jobId, ImportCounts counts, boolean removalSkipped)`, `ImportJobResult fail(long jobId, String reason)`
  - `record ImportJobResult(long id, String source, String status, ImportCounts counts, boolean removalSkipped, String failureReason)`

- [ ] **Step 1:** 구현 (테스트는 Task 6에 있음 — 이 Task는 Task 6과 함께 리뷰).

### Task 6: 가져오기 유스케이스

**Files:**
- Create: `src/main/java/com/pawmap/place/application/PlaceImportService.java`, `PlaceEvidenceSync.java`, `SyncOutcome.java`
- Test: `src/test/java/com/pawmap/place/application/PlaceImportServiceIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1·2·3·5.
- Produces:
  - `enum SyncOutcome { REGISTERED, MERGED, UPDATED, EVIDENCE_REMOVED, PLACE_DELETED, NOT_FOUND }`
  - `@Service PlaceEvidenceSync` (메서드마다 `@Transactional`, 장소 하나만 변경): `SyncOutcome sync(ImportedPlace)` — 설계 "가져오기 흐름" 1~3 (후보 = `findNearby(location, new SearchRadius(100))` 중 `!hasEvidenceFrom(source)`, 순서대로 `new PlaceMatcher().isSamePlace` 첫 일치). `SyncOutcome remove(PetDataSource, SourceRecordId)` — `isOnlyEvidence`면 delete, 아니면 removeEvidence, 없으면 NOT_FOUND.
  - `@Service PlaceImportService` (클래스 트랜잭션 없음):
    - `Optional<ImportJobResult> importFrom(PetPlaceSource source, ImportTrigger trigger)` — `isAvailable()` false면 warn 로그 후 empty(기록 없음). `jobs.start` empty/충돌이면 info 로그 후 empty. 기준 집합 = `findSourceRecordIds` → `fetch()` → 행마다 `sync`(예외는 error 로그 + failed++) → 제거(기준이 비어 있지 않고 `seen.size() * 2 >= baseline.size()`일 때만; 아니면 removalSkipped=true + warn) → `succeed`. fetch 등 행 밖의 예외는 `fail(예외 클래스명 + ": " + 메시지)` 후 결과 반환(던지지 않음).
    - `Optional<ImportJobResult> runImport(PetDataSource source, ImportTrigger trigger)` — 주입된 `List<PetPlaceSource>`에서 source로 찾아 `importFrom`.
    - `Optional<ImportJobResult> runInitialImportIfEmpty(PetDataSource source)` — `placeRepository.count() == 0`일 때만 `runImport(source, STARTUP)`.

- [ ] **Step 1: 실패 테스트** (`@SpringBootTest` + Testcontainers, @Transactional 없음, `@AfterEach`에서 `DELETE FROM place; DELETE FROM import_job`; 가짜 `PetPlaceSource`는 테스트 안의 클래스로 `FetchedPlaces`를 돌려줌):
  - `처음_가져오면_모두_등록한다` — 2곳 → registered 2, status SUCCEEDED, 장소 2개, 근거 KCISA.
  - `다시_가져오면_근거를_갱신한다` — 같은 id, 조건 문장 변경 → updated 1, 장소 수 그대로, conditions 새 값.
  - `다른_출처의_같은_장소에_합친다` — KTO 근거 "남이섬" 장소 저장 후 KCISA "남이섬" 50m 떨어짐 → merged 1, 장소 1개, 근거 2개.
  - `같은_출처끼리는_합치지_않는다` — "남이섬", "남이섬노래박물관" 같은 좌표 → registered 2.
  - `원본에서_사라진_행의_근거를_지운다` — 1차 A, B, C(C는 KTO 장소에 병합) → 2차 A, B → C의 KCISA 근거만 제거, KTO 장소와 근거 유지, evidenceRemoved 1.
  - `마지막_근거가_사라지면_장소를_지운다` — 1차 A,B,C,D, 2차 A,B,C → placesDeleted 1, 장소 3개.
  - `받은_수가_기준의_절반보다_적으면_지우지_않는다` — 1차 4곳, 2차 1곳 → removalSkipped true, 장소 4개.
  - `값이_깨진_행의_장소는_지우지_않는다` — 2차 `seenRecordIds`에 있으나 places에 없음 → 제거 안 됨.
  - `한_행이_실패해도_나머지를_가져온다` — `@MockitoSpyBean PlaceEvidenceSync`로 이름이 "실패"인 행에서 `RuntimeException`을 던지게 함 → failed 1, registered 1, SUCCEEDED.
  - `가져오기가_실패하면_FAILED로_남고_지우지_않는다` — fetch가 `RuntimeException("boom")` → status FAILED, reason에 "boom", 기존 장소 유지.
  - `인증키가_없으면_기록_없이_건너뛴다` — isAvailable false → empty, import_job 0행.
  - `실행_중인_작업이_있으면_건너뛴다` — `jobs.start(KCISA, SCHEDULED)`로 RUNNING 만든 뒤 → empty.
  - `한시간_넘은_RUNNING은_실패로_정리하고_실행한다` — `started_at = now() - 2h` RUNNING 행을 JDBC로 넣음 → 결과 SUCCEEDED, 예전 행 FAILED.
  - `장소가_비어_있을_때만_첫_가져오기를_한다` — 장소 있으면 empty. (runImport는 실제 `KcisaApiSource`를 쓰므로 키가 없는 테스트 환경에서 empty가 되는 것도 함께 확인)
- [ ] **Step 2:** `./gradlew test --tests '*PlaceImportServiceIntegrationTest'` → 실패.
- [ ] **Step 3:** 구현.
- [ ] **Step 4:** 통과 확인.

### Task 7: 스케줄러와 첫 기동 실행 (presentation)

**Files:**
- Create: `src/main/java/com/pawmap/place/presentation/PlaceImportScheduler.java`, `PlaceImportStartupListener.java`, `src/main/java/com/pawmap/common/config/SchedulingConfig.java`
- Modify: `src/main/resources/application.properties`, `build.gradle`(test systemProperty)
- Test: `src/test/java/com/pawmap/place/presentation/PlaceImportSchedulerTest.java`

**Interfaces:**
- Consumes: `PlaceImportService.runImport`, `runInitialImportIfEmpty`.
- Produces:
  - `SchedulingConfig`: `@Configuration @EnableScheduling @ConditionalOnProperty(name = "pawmap.kcisa.import.enabled", havingValue = "true", matchIfMissing = true)`
  - `PlaceImportScheduler`(같은 조건부): `@Scheduled(cron = "${pawmap.kcisa.import.cron}", zone = "Asia/Seoul") void importKcisa()` → `runImport(KCISA, SCHEDULED)`.
  - `PlaceImportStartupListener`(같은 조건부): `@EventListener(ApplicationReadyEvent.class)` → 주입된 `TaskExecutor`(Boot의 `applicationTaskExecutor`)로 `runInitialImportIfEmpty(KCISA)` 실행. 예외는 로그.
  - properties: `pawmap.kcisa.import.enabled=true`, `pawmap.kcisa.import.cron=0 0 4 * * MON`.

- [ ] **Step 1: 실패 테스트** (`ApplicationContextRunner`, 서비스는 Mockito mock):
  - `기본으로_스케줄러와_기동_리스너가_등록된다`, `꺼져_있으면_등록되지_않는다`(`pawmap.kcisa.import.enabled=false`),
  - `스케줄러는_KCISA를_SCHEDULED로_가져온다`(직접 호출 → verify), `기동_리스너는_빈_DB_가져오기를_요청한다`(동기 TaskExecutor 주입 → verify).
  - `cron_표현식이_유효하다` — `CronExpression.parse("0 0 4 * * MON")`.
- [ ] **Step 2:** `./gradlew test --tests '*PlaceImportSchedulerTest'` → 실패.
- [ ] **Step 3:** 구현 + `build.gradle` test 태스크 `systemProperty 'pawmap.kcisa.import.enabled', 'false'`.
- [ ] **Step 4:** 통과 확인.

### Task 8: 실데이터 검증과 마무리

- [ ] **Step 1:** `./gradlew build` → BUILD SUCCESSFUL.
- [ ] **Step 2: 실제 API로 로컬 적재** — Docker 실행 상태에서 `.env/.env.local`을 환경변수로 읽어 `./gradlew bootRun`. 로그에서 작업 SUCCEEDED와 건수 확인(기대: rawRows 70,650, fetched 약 2,290, registered = fetched, invalid 0 근처, 제거 0). DB에서 `SELECT category, count(*) FROM place GROUP BY 1`, PARTIAL 수(약 240), CAT 근거 수(4) 확인. `GET /places?lat=37.5665&lng=126.9780&radius=3000` 응답 확인. 재시작 시 재가져오기 안 함(장소 있음) 확인.
- [ ] **Step 3:** PlaceMatcher 검토 결과(같은 출처 비병합으로 오병합 4쌍 방지, 일반명 오병합 0건)를 사용자 보고에 포함. 메모리 `pet-evidence-series` 갱신.
- [ ] **Step 4:** Codex 리뷰: `codex exec -s workspace-write "AGENTS.md의 리뷰어 규칙대로 이 브랜치를 리뷰하고 REVIEW.md에 써" </dev/null` → 요약해 사용자에게 반영 여부 질문.
