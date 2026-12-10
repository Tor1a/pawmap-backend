# 한국관광공사(KTO) 반려동물 동반여행 가져오기 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** KorPetTourService2 데이터를 기존 가져오기 흐름(`PetPlaceSource` → `PlaceImportService`)으로 매일 가져와 `Place`와 KTO `PetPolicyEvidence`로 저장한다.

**Architecture:** `place/infrastructure/kto`에 클라이언트·변환기·출처(`KtoApiSource`)를 KCISA와 같은 모양으로 둔다. 상세 API 호출 한도를 지키려고 `PetPlaceSource.fetch`가 "저장된 레코드별 기준일"을 받아 바뀐 레코드만 상세를 부른다. 기동 리스너·스케줄러는 출처마다 켜고 끌 수 있게 바꾼다.

**Tech Stack:** Java 21, Spring Boot 4 `RestClient`, Jackson, JUnit 5 + AssertJ, `MockRestServiceServer`, Testcontainers(PostGIS).

**Spec:** `docs/superpowers/specs/2026-12-10-kto-import-design.md`

## Global Constraints
- AGENTS.md DDD 규칙: 포트는 `application`, 구현은 `infrastructure`; `domain`에 Spring 의존 금지; 다른 컨텍스트 `domain` import 금지.
- API 변경 없음 (`openapi.yaml` 수정 없음; 출처 `KTO`는 이미 명세에 있음).
- 인증키를 로그·예외 메시지·`toString`·observation 태그에 남기지 않는다 (KCISA와 같은 방식).
- 설정: `pawmap.kto.service-key=${DATA_GO_KR_SERVICE_KEY:}`, `pawmap.kto.base-url=https://apis.data.go.kr/B551011/KorPetTourService2`, `pawmap.kto.import.enabled=true`, `pawmap.kto.import.cron=0 30 4 * * *` (zone `Asia/Seoul`).
- 공통 쿼리: `MobileOS=ETC&MobileApp=PawMap&_type=json`. 목록 `areaBasedList2?numOfRows=1000&pageNo=N`, 상세 `detailPetTour2?contentId=ID`.
- `build.gradle` 테스트 태스크: `pawmap.kto.service-key=''`, `pawmap.kto.import.enabled='false'`.
- 커밋 메시지: `git commit -m "<prefix>: <한글>" -m "<본문>"` (제목 뒤 빈 줄), "Claude Code" 문구 금지. 커밋은 사람이 요청할 때만 — 각 Task의 커밋 단계는 **건너뛰고** 변경만 남긴다.

## Review Focus
1. 상세 응답이 비어 있거나(`items: ""`) 레코드가 없는 contentId → 그 레코드만 invalid로 세고 제거를 막는다 (Task 3 `KtoApiSourceTest.emptyDetailCountsInvalid`).
2. 하루 한도 초과 응답(HTTP 200 + XML `OpenAPI_ServiceResponse`, `returnReasonCode` 22) → `KtoApiException`, 작업 실패, 제거 없음 (Task 1 `quotaExceededXmlThrows`, Task 4 `detailFailureFailsJobWithoutRemoval`).
3. 보조견 제외 레코드는 근거가 저장되지 않아 매번 "새 레코드"로 상세를 다시 부른다 → 수십 건 수준이라 허용, 단 제외 행도 `seenRecordIds`에 넣지 **않아야** 예전 근거가 제거된다 (Task 2 `assistanceDogOnlyExcludedAndNotSeen`).
4. 목록 수정일이 저장 기준일과 같은 날 → 상세를 부르지 않는다 (`>`만 다시 부름) (Task 3 `sameDayModifiedSkipsDetail`).
5. `mapx`/`mapy`가 빈 문자열·숫자 아님·범위 밖 → invalid (Task 2 `badCoordinatesInvalid`).

---

### Task 1: KTO 설정과 API 클라이언트

**Files:**
- Create: `src/main/java/com/pawmap/place/infrastructure/kto/KtoProperties.java`, `KtoConfiguration.java`, `KtoApiClient.java`, `KtoApiException.java`, `KtoListItem.java`, `KtoPetDetail.java`
- Modify: `src/main/resources/application.properties` (kcisa 블록 뒤에 kto 블록), `build.gradle:43-45`
- Test: `src/test/java/com/pawmap/place/infrastructure/kto/KtoApiClientTest.java`, `KtoConfigurationTest.java`

**Interfaces:**
- Produces:
  - `record KtoProperties(String serviceKey, String baseUrl)` — `@ConfigurationProperties("pawmap.kto")`, `toString`이 키를 가린다(KcisaProperties와 같게).
  - `record KtoListItem(String contentid, String title, String addr1, String addr2, String mapx, String mapy, String modifiedtime, String lclsSystm1, String lclsSystm2, String lclsSystm3)` (`@JsonIgnoreProperties(ignoreUnknown = true)`)
  - `record KtoPetDetail(String contentid, String acmpyTypeCd, String acmpyPsblCpam, String acmpyNeedMtr, String etcAcmpyInfo, String relaAcdntRiskMtr)` (`ignoreUnknown`)
  - `KtoApiClient(RestClient.Builder, KtoProperties)`: `List<KtoListItem> fetchList()`, `Optional<KtoPetDetail> fetchDetail(String contentId)`
  - `KtoApiException extends RuntimeException` (메시지에 키·전체 URL 없음)
  - `KtoConfiguration`: KCISA와 같은 타임아웃(연결 10s / 읽기 60s)과 `HttpMessageConvertersRestClientCustomizer`만 쓰는 별도 `RestClient.Builder` 빈, `@EnableConfigurationProperties(KtoProperties.class)`

응답 형태: `{"response":{"header":{"resultCode":"0000","resultMsg":"OK"},"body":{"items":{"item":[...]}|"","numOfRows":..,"pageNo":..,"totalCount":..}}}`. 키는 KCISA처럼 Encoding 키를 URI에 그대로 넣는다(`build(true)`).

- [ ] **Step 1: 실패하는 테스트 작성** (`KtoApiClientTest`, `MockRestServiceServer.bindTo(builder)`)
  - `fetchListReadsAllPages`: totalCount 1500 → `pageNo=1`, `pageNo=2` 두 번 호출, 각 요청에 `numOfRows=1000`, `MobileOS=ETC`, `MobileApp=PawMap`, `_type=json`; 결과 1500건.
  - `fetchListThrowsWhenCollectedDiffersFromTotal`: totalCount 1500인데 2페이지가 0건 → `KtoApiException`.
  - `fetchDetailReturnsItem`: `contentId=123` 요청 → `acmpyTypeCd == "전구역 동반가능"`.
  - `fetchDetailEmptyItemsReturnsEmpty`: `"items": ""` → `Optional.empty()`.
  - `resultCodeNotOkThrows`: header.resultCode `"22"` → `KtoApiException`.
  - `quotaExceededXmlThrows`: 200 + `<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>22</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>` (Content-Type text/xml) → `KtoApiException`, 메시지에 서비스키 문자열 없음.
  - `httpErrorThrowsWithoutKey`: 500 → `KtoApiException`, 메시지에 키 없음.
  - `KtoConfigurationTest.toStringHidesKey`: `new KtoProperties("secret", url).toString()`에 `"secret"` 없음.
- [ ] **Step 2: 실행해 실패 확인** — `./gradlew test --tests 'com.pawmap.place.infrastructure.kto.*'` → 컴파일 실패.
- [ ] **Step 3: 구현.** 본문을 `JsonNode`로 받지 말고 `String`으로 받아 XML(`<`로 시작)이면 한도/오류로 던진 뒤 Jackson으로 파싱한다. `items`가 문자열이면 빈 목록, `item`이 객체 하나면 한 건으로 다룬다. `application.properties`·`build.gradle`에 Global Constraints의 값을 넣는다.
- [ ] **Step 4: 실행해 통과 확인** — 같은 명령 → PASS.
- [ ] **Step 5: 커밋 (건너뜀 — 사람 요청 시)**

### Task 2: 변환기 (`KtoPlaceConverter`)

**Files:**
- Create: `src/main/java/com/pawmap/place/infrastructure/kto/KtoPlaceConverter.java`
- Test: `src/test/java/com/pawmap/place/infrastructure/kto/KtoPlaceConverterTest.java`

**Interfaces:**
- Consumes: `KtoListItem`, `KtoPetDetail` (Task 1); `ImportedPlace`, `PetPolicyEvidence.of(...)`, `PlaceCategory`, `AccompanyScope`, `PetType`, `SourceRecordId`, `PlaceName`, `Address`, `Location` (기존).
- Produces:
  - `static boolean isCandidate(KtoListItem item)` — lclsSystm1 ∉ {SH, EV, C01}.
  - `sealed interface Conversion permits Converted, Excluded, Invalid` — `record Converted(ImportedPlace place)`, `record Excluded()`, `record Invalid(String reason)`.
  - `Conversion convert(KtoListItem item, KtoPetDetail detail)`

규칙은 스펙 "변환 규칙" 1~7 그대로. 보조견 판단: 동반 가능 동물 텍스트(acmpyPsblCpam, 비었으면 relaAcdntRiskMtr)에 `보조견` 또는 `안내견`이 있고 `전 견종`·`반려`·`소형견`·`중형견`·`대형견`·`kg` 중 어느 것도 없으면 제외. acmpyTypeCd가 비었거나 `불가`를 포함하면 제외. 주소는 `addr1`과 `addr2`(비지 않으면 공백으로 이음).

- [ ] **Step 1: 실패하는 테스트 작성**
  - `categoryMapping` (파라미터화): `FD05→CAFE`, `FD01→RESTAURANT`, `AC03→ACCOMMODATION`, `NA04→PARK`, `VE03→PARK`, `VE06→CULTURE`, `VE07→CULTURE`, `HS02→CULTURE`, `NA01→TOURIST_SPOT`, `EX01→TOURIST_SPOT`, `LS02→TOURIST_SPOT` (lclsSystm2 기준; lclsSystm1은 앞 2글자).
  - `isCandidateExcludesShoppingEventCourse`: SH/EV/C01 → false, AC → true.
  - `scopeMapping`: `"전구역 동반가능"→ALL_AREAS`, `"일부구역 동반가능"→PARTIAL`, `"기타"→UNKNOWN`.
  - `assistanceDogOnlyExcludedAndNotSeen`: acmpyPsblCpam `"보조견 동반 입장 가능"` → `Excluded`; `"전 견종 동반 가능(보조견 포함)"` → `Converted`.
  - `emptyOrForbiddenTypeExcluded`: acmpyTypeCd `""`/`"동반불가"` → `Excluded`.
  - `evidenceFields`: source KTO, sourceRecordId = contentid, petTypes = `{DOG}`, sizeLimit = `"5kg 이하 동반 가능(이동장 이용 필수)"`, conditions = `"목줄 착용,이동장(켄넬)사용 / 기타"`(acmpyNeedMtr와 etcAcmpyInfo를 `" / "`로 이음, 둘 중 빈 것은 생략), extraFee null, verifiedOn = `2026-03-16`(modifiedtime `20260316103559`), petDedicated false, 위치 lat=mapy·lng=mapx.
  - `badCoordinatesInvalid`: mapx `""`, `"abc"`, mapy `"95"` → `Invalid`; title 빈 값 → `Invalid`; contentid 빈 값 → `Invalid`.
- [ ] **Step 2: 실행해 실패 확인** — `./gradlew test --tests '*KtoPlaceConverterTest'` → 컴파일 실패.
- [ ] **Step 3: 구현** — 값 객체 생성 시 `IllegalArgumentException`은 `Invalid`로 바꾼다.
- [ ] **Step 4: 통과 확인**
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 3: 증분 상세 호출 — 포트 변경과 `KtoApiSource`

**Files:**
- Modify: `src/main/java/com/pawmap/place/application/PetPlaceSource.java`, `PlaceImportService.java` (`run`), `src/main/java/com/pawmap/place/domain/PlaceRepository.java`, `src/main/java/com/pawmap/place/infrastructure/JpaPlaceRepository.java`, `PlaceJpaRepository.java`, `infrastructure/kcisa/KcisaApiSource.java`, 테스트의 가짜 출처들(`PlaceImportServiceIntegrationTest` 등 `fetch()` 구현 전부)
- Create: `src/main/java/com/pawmap/place/infrastructure/kto/KtoApiSource.java`
- Test: `src/test/java/com/pawmap/place/infrastructure/kto/KtoApiSourceTest.java`, `JpaPlaceRepositoryIntegrationTest`(추가 케이스)

**Interfaces:**
- Consumes: `KtoApiClient` (Task 1), `KtoPlaceConverter` (Task 2).
- Produces:
  - `PetPlaceSource`: `FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn)` — 키는 sourceRecordId 값. 기존 `fetch()`는 없앤다.
  - `PlaceRepository`: `Map<String, LocalDate> findVerifiedOnBySourceRecordId(PetDataSource source)`.
  - `PlaceImportService.run`: `source.fetch(placeRepository.findVerifiedOnBySourceRecordId(dataSource))`.
  - `KtoApiSource` — `@Component`. Spring이 쓰는 생성자 `KtoApiSource(KtoApiClient, KtoProperties)`는 간격 100ms로 아래 생성자를 부른다. 테스트용 package-private 생성자 `KtoApiSource(KtoApiClient, KtoProperties, Duration detailInterval)`. 변환기는 KCISA처럼 내부에서 `new KtoPlaceConverter()`.

`KtoApiSource.fetch` 알고리즘:
```
rows = client.fetchList(); rawRows = rows.size()
for row in rows:
  if !isCandidate(row): excluded++; continue
  if contentid blank: invalid++; continue
  known = knownVerifiedOn.get(contentid); listed = modifiedtime 날짜(파싱 실패 → invalid++, continue)
  if known != null && !listed.isAfter(known): seen.add(contentid); continue   // 바뀌지 않음
  detail = client.fetchDetail(contentid)   // 예외는 그대로 던진다 → 작업 실패
  sleep(detailInterval)
  if detail.isEmpty(): invalid++; seen.add(contentid); continue
  switch convert(row, detail): Converted → places.add, seen.add; Excluded → excluded++; Invalid → invalid++, seen.add
```
같은 contentid가 목록에 두 번 나오면 두 번째는 excluded로 센다.

- [ ] **Step 1: 실패하는 테스트 작성** (`KtoApiSourceTest`, `KtoApiClient`는 Mockito 대신 손으로 만든 가짜 하위 클래스 또는 `MockRestServiceServer`; 간격은 `Duration.ZERO`)
  - `newRecordFetchesDetail`: known 비어 있음 → 상세 1회, places 1건.
  - `sameDayModifiedSkipsDetail`: known `{id: 2026-03-16}`, 목록 modifiedtime `20260316…` → 상세 0회, seen에 id, places 0건.
  - `newerModifiedFetchesDetail`: known `2026-03-15` → 상세 1회.
  - `nonCandidateNotFetched`: SH 행 → 상세 0회, excluded 1.
  - `emptyDetailCountsInvalid`: 상세 빈 응답 → invalid 1, seen에 id.
  - `detailFailurePropagates`: 상세가 `KtoApiException` → `fetch`가 던진다.
  - `isAvailableFalseWhenKeyBlank`.
  - `JpaPlaceRepositoryIntegrationTest.findVerifiedOnBySourceRecordId`: KTO 근거 2건·KCISA 1건 저장 → KTO 맵 2건, 기준일 일치.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests '*KtoApiSourceTest' --tests '*JpaPlaceRepositoryIntegrationTest'`.
- [ ] **Step 3: 구현** — 포트 변경 후 KCISA와 테스트 가짜 출처는 인자를 무시하도록 고친다. 레포지토리 쿼리는 `findSourceRecordIds`와 같은 테이블에서 `source_record_id, verified_on`을 읽는다.
- [ ] **Step 4: 통과 확인** — 위 명령 + `./gradlew test --tests 'com.pawmap.place.*'` 전체 PASS.
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 4: 실행 시점 — 출처별 첫 기동, KTO 스케줄, 통합 테스트

**Files:**
- Modify: `src/main/java/com/pawmap/place/application/PlaceImportService.java`, `presentation/PlaceImportStartupListener.java`, `presentation/PlaceImportScheduler.java`
- Test: `src/test/java/com/pawmap/place/application/PlaceImportServiceIntegrationTest.java`, `presentation/PlaceImportSchedulerTest.java`, `presentation/PlaceImportWiringIntegrationTest.java`, 리스너 테스트(있으면 수정, 없으면 `PlaceImportStartupListenerTest` 생성)

**Interfaces:**
- Consumes: Task 3의 `fetch(Map)`, `KtoApiSource`.
- Produces:
  - `PlaceImportService.runInitialImportIfNoEvidence(PetDataSource source)` — `placeRepository.findSourceRecordIds(source).isEmpty()`일 때만 `runImport(source, STARTUP)`. 기존 `runInitialImportIfEmpty`·`runInitialKcisaImportIfEmpty`는 없앤다.
  - `PlaceImportService.runScheduledImport(PetDataSource source)` — 기존 `runScheduledKcisaImport`를 대체.
  - 리스너: `@ConditionalOnProperty` 제거, `@Value("${pawmap.kcisa.import.enabled:true}")`·`@Value("${pawmap.kto.import.enabled:true}")`로 켜진 출처만 순서대로(KCISA → KTO) 각자 try/catch 실행, 하나라도 켜져 있으면 끝에 `linkUnchecked()` 1회.
  - 스케줄러: `@ConditionalOnProperty` 제거, `importKcisa()`(기존 cron)와 `importKto()`(`${pawmap.kto.import.cron}`, `Asia/Seoul`) — 각 메서드는 자기 enabled가 false면 아무것도 안 함, 가져오기 뒤 `linkUnchecked()`.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `PlaceImportServiceIntegrationTest` (가짜 KTO 출처):
    - `ktoMergesIntoKcisaPlace`: KCISA로 장소 1곳 저장 → 같은 이름·좌표 30m 안 KTO 레코드 가져오기 → 장소 1곳, 근거 2건.
    - `unchangedRecordKeepsEvidence`: 첫 실행 2건 → 두 번째 실행에서 가짜 출처가 `knownVerifiedOn` 2건을 받았는지 확인하고 places 0건·seen 2건을 돌려줌 → 근거 2건 유지, 작업 성공.
    - `detailFailureFailsJobWithoutRemoval`: 첫 실행 2건 → 두 번째 실행 `fetch`가 `KtoApiException` 던짐 → 작업 FAILED, 근거 2건 유지.
    - `initialImportRunsWhenSourceHasNoEvidence`: KCISA 장소가 있어도 `runInitialImportIfNoEvidence(KTO)`가 실행되고, KTO 근거가 생긴 뒤 다시 부르면 `Optional.empty()`.
  - `PlaceImportSchedulerTest`: `importKto()`가 `runScheduledImport(KTO)` 뒤 `linkUnchecked()` 호출; kto disabled면 둘 다 호출 안 함; 가져오기가 예외를 던져도 `linkUnchecked()` 호출.
  - 리스너 테스트: 둘 다 켜짐 → KCISA, KTO, link 순서; KCISA가 예외를 던져도 KTO와 link 실행; 둘 다 꺼짐 → 아무것도 안 함.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests '*PlaceImport*'`.
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew build` 전체 PASS (Docker 필요).
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 5: 실데이터 확인 (컨트롤러가 직접 수행)

- [ ] **Step 1:** worktree에서 `.env`의 `DATA_GO_KR_SERVICE_KEY`를 환경 변수로 넣고(값 출력 금지) 로컬 DB로 `./gradlew bootRun` → 첫 기동에서 KTO 가져오기 실행.
- [ ] **Step 2:** 로그와 `place_import_job`에서 KTO 작업 결과 확인: 목록 9,571행, 후보 약 945, 등록·병합·제외·invalid 건수, 상세 호출 수. 이어서 카카오 연결 결과.
- [ ] **Step 3:** 서버를 다시 띄우거나 가져오기를 한 번 더 돌려 상세 호출이 0~소수로 줄었는지 확인.
- [ ] **Step 4:** `GET /api/places`(반경 검색)로 KTO 근거가 붙은 장소가 보이는지 확인. 결과를 사람에게 보고.
