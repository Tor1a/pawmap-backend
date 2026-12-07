# 한국문화정보원 반려동물 동반 문화시설 가져오기 (PR 2/3) 설계

## 의도
PR 1(backend #2)에서 만든 출처별 동반 근거 모델에 실제 공공데이터를 채운다. 한국문화정보원 "전국 반려동물 동반 가능 문화시설
데이터"(data.go.kr 15111389)에서 반려동물과 함께 갈 수 있는 장소만 골라 `Place`와 KCISA `PetPolicyEvidence`로 저장한다.
로컬 개발 DB도 같은 코드로 API에서 전체를 적재해, PR 1에서 지운 가짜 샘플을 대신한다. 관광공사(KTO)는 PR 3이다.

## 목표 / 비목표 / 반목표
- 목표: 스케줄러로 주기 가져오기, 첫 기동 시(장소가 비어 있으면) 1회 가져오기, 다시 가져올 때 갱신·제거, 다른 출처 장소와 병합.
- 비목표: 이미지, 관리자 API·로그인(필요해지면 별도 PR), KTO, 기존 장소 속성(이름·카테고리·주소·좌표·petDedicated) 갱신 —
  갱신·병합 때는 근거만 바꾸고 장소 속성은 처음 등록한 값을 유지한다(구현자 판단), 근거 동시 제거 잠금(PR 3).
- 반목표: 동반 불가 장소나 동물약국·병원이 지도에 뜨는 것, 다른 장소끼리 잘못 합치는 것, 빈/잘린 API 응답으로 대량 삭제되는 것.

## 데이터 사실 (2026-12-04 실측)
- data.go.kr 표기: 업데이트 주기 "수시 (1회성 데이터)", 2022년 구축, 2025-03 보완. 이용허락범위 제한 없음.
- 오픈 API: `GET https://api.odcloud.kr/api/15111389/v1/uddi:41944402-8249-4e45-9e9d-a52d0a7db1cc?page&perPage&serviceKey`.
  응답 `{page, perPage, totalCount, currentCount, matchCount, data:[{한글 키...}]}`. 전체 70,650행. uddi는 파일 버전별로 바뀐다.
- `serviceKey`는 **Encoding 키를 그대로** 붙인다 (다시 인코딩하면 `-4 등록되지 않은 인증키`).
- `perPage > 3000`이면 오류 없이 `{"code":0,"msg":"정상"}`만 온다(`data` 없음). 3000건 × 24페이지, 약 20초.
- 필드: 시설명, 카테고리1~3, 위도, 경도(문자열), 도로명주소(없을 수 있음), 지번주소, 기본 정보_장소설명,
  반려동물 동반 가능정보(Y/N), 반려동물 전용 정보(반려동물 전용/해당없음), 입장 가능 동물 크기, 반려동물 제한사항,
  애견 동반 추가 요금, 최종작성일(yyyy-MM-dd) 등.
- 규칙 적용 결과 약 2,300곳 (여행지 873, 카페 약 785, 펜션 411, 박물관 201, 미술관 19, 식당 14, 문예회관 4, 호텔 1).
  최종작성일 2022-11-30 / 2025-03-24. 도로명주소 없음 303곳.
- 사라지는 행: 현재 데이터에는 Y/N 충돌·주소 변경이 없고, 2025 보완은 덧붙이기였다. 사라짐은 새 파일 버전(uddi 교체)·필터
  규칙 변경·API 이상에서만 생긴다.

## 변환 규칙 (`place/infrastructure/kcisa`, 순수 단위 테스트)
0. **필수 값**: 시설명·카테고리3·반려동물 동반 가능정보 중 하나라도 없거나 (정리 후) 비어 있으면 가져올지 판단할 수 없는
   깨진 행이다. 제외가 아니라 값 검증 실패(규칙 12)로 센다 → 사라진 근거 제거를 막는다. 아래 규칙보다 먼저 본다.
1. **포함**: 카테고리3 ∈ {카페, 식당, 펜션, 호텔, 여행지, 박물관, 미술관, 문예회관} 이고 동반 = `Y`. 나머지(동물약국·병원·미용·
   반려동물용품·위탁관리, 동반 `N` 등 `Y`가 아닌 값)는 제외.
2. **고양이카페 제외**: 카테고리3 = 카페이고, 장소설명에 `고양이 카페` 또는 `상주묘`가 있거나 시설명에 `고양이`·`캣`·`냥`·`cat`(대소문자 무시)이
   있으면 제외 (손님이 반려동물을 데려가는 곳이 아니라 가게 고양이를 보는 곳). 실측 25곳. 애매한 곳도 보수적으로 뺀다.
   예: "2Cats"는 장소설명이 "애견카페"여도 제외한다.
3. **허용 반려동물**: 항상 DOG(데이터에 종 구분이 없어서 정한 가정). 장소설명·제한사항·크기를 쉼표로 나눈 구절 중
   `고양이`를 포함하고 `불가`를 포함하지 않는 구절이 있으면 CAT 추가. ("고양이 불가", "고양이 입실 불가"는 DOG만)
4. **동반 범위**: 제한사항의 쉼표 구절 중 장소 한정 표현이 있으면 `PARTIAL`, 아니면 `UNKNOWN`(이 데이터는 전 구역 여부를
   밝히지 않는다). 장소 한정 = (`야외|실외|테라스|루프탑|외부|1층|산책로|정원|좌석|사이트` 중 하나 + `만`, 단
   `만원`·`만약`·`만큼`의 `만`은 아님) 또는
   `외 입장 불가` 또는 `실내`와 `불가`가 함께 있는 구절. 예: "야외만 반려동물 동반 가능", "실외만 동반 가능",
   "1층 야외테라스만 가능", "대형견 외부 공간만 가능", "루프탑 외 입장 불가", "실내, 루프탑 불가".
   "캠핑 사이트 1만원 추가", "좌석 이용 시 1만원"은 `UNKNOWN`.
5. **카테고리**: 카페→CAFE, 식당→RESTAURANT, 펜션·호텔→ACCOMMODATION, 박물관·미술관·문예회관→CULTURE,
   여행지→TOURIST_SPOT (단, 장소설명 첫 구절이 `공원`이면 PARK).
6. **petDedicated**: 반려동물 전용 정보 = `반려동물 전용` 이거나 장소설명에 `애견카페`가 있으면 true.
7. **문장 필드**: sizeLimit = 입장 가능 동물 크기, conditions = 반려동물 제한사항, extraFee = 애견 동반 추가 요금. 원문 그대로
   두되 `해당없음`·`정보없음`은 null. ("제한사항 없음", "없음", "모두 가능"은 유지)
8. **verifiedOn** = 최종작성일.
9. **주소** = 도로명주소, 없으면 지번주소. **좌표** = 위도·경도.
10. **sourceRecordId** (사용자 확인) = `정리(시설명) + "|" + 정리(주소)`. 정리 = 앞뒤 공백 제거 + 연속 공백을 하나로.
    해시하지 않는다. 예: `남이섬|강원도 춘천시 남산면 남이섬길 1`, `날아라멍멍|충청남도 아산시 탕정면 매곡리 111-17`.
    이름·주소가 바뀌면 새 레코드가 되고 예전 것은 "사라진 행"으로 처리된다. 새 레코드가 옛 장소와 같은 장소로 판정되면
    (`PlaceMatcher`: 이름 포함 + 100m 이내) 옛 장소에 합쳐져 장소 id가 유지되고, 아니면 새 장소가 된다(장소 id가 바뀜,
    알려진 한계). ("가져오기 흐름" 참고)
    200자를 넘으면 그 행은 건너뛴다.
11. **중복 제거**: 같은 sourceRecordId면 최종작성일이 가장 늦은 행 하나만 쓴다.
12. 값 검증 실패(규칙 0의 필수 값 누락, 좌표 범위·날짜 형식 등 도메인 생성자 예외, 200자 넘는 sourceRecordId)는 그 행만
    건너뛰고 `invalid` 건수에 센다.

## 가져오기 흐름 (`place/application`)
- 포트 `PetPlaceSource` (application): `PetDataSource source()`, `FetchedPlaces fetch()`. 구현은 `KcisaApiSource`
  (infrastructure/kcisa). PR 3의 KTO도 같은 포트를 구현한다.
- `FetchedPlaces`(application record) = `places: List<ImportedPlace>`, `seenRecordIds: Set<String>`, `rawRows`, `excluded`,
  `invalid`. `ImportedPlace`는 도메인 값 객체(`PlaceName`, `PlaceCategory`, `Address`, `Location`, petDedicated,
  `PetPolicyEvidence`)를 담는다 → 규칙 12의 검증은 변환기에서 일어난다. (구현자 판단)
  - `seenRecordIds` = 규칙 1·2를 통과한 모든 행의 sourceRecordId 문자열(검증 실패 행 포함). 이번에 값이 깨진 행 때문에
    예전에 정상이던 장소가 지워지지 않게 하기 위해서다.
- 행 하나 = 장소 애그리거트 하나 = 트랜잭션 하나.
  1. `findBySourceRecord(KCISA, id)`가 있으면 `applyEvidence` → **갱신**.
  2. 없으면 `findNearby(좌표, PlaceMatcher.candidateRadius())`(판정 거리 100m에서 만든 반경, 100m를 한 곳에서만 정한다.
     판정은 구면(하버사인) 거리, 후보 조회는 PostGIS WGS84 타원체 거리라 두 모델 차이(최대 약 0.56%)를 덮도록 1% 여유를 더해
     101m로 조회하고, 같은 장소 판정은 구면 100m로 한다. 예: (37.0, 127.0)–(37.0, 127.001125)는 구면 99.90m, 타원체 100.14m) 중 이번 제거 대상(`retiring`, 아래 "제거")을 빼고도 KCISA 근거가 남는 장소는 건너뛰고
     (`!place.hasEvidenceFromExcept(KCISA, retiring)`), 나머지를 가까운 순으로 `PlaceMatcher.findSamePlace`에 넣어 처음 맞는
     장소에 `applyEvidence` → **병합**. 같은 출처 행끼리는 합치지 않는다(실측 남이섬↔남이섬노래박물관 같은 오병합 4쌍 방지).
     단, 장소의 KCISA 근거가 모두 이번에 사라질 레코드면 합친다: 이름·주소가 바뀐 레코드가 옛 장소(다른 출처와 합쳐진 장소든
     KCISA만의 장소든)를 이어 받아 장소 id가 유지되고, 이어지는 제거에서 옛 근거만 빠진다(**근거 제거**, 장소는 남음).
  3. 아니면 `Place.register` → **등록**.
  4. 행 처리 중 예외는 그 행만 **실패**로 세고 계속한다.
- **제거** (사용자 결정: 제거 + 50% 안전장치): 원본을 받기 전에 DB의 KCISA sourceRecordId 집합(기준 집합)을 읽어 둔다.
  제거 대상 = 기준 집합 − `seenRecordIds`. 규칙은 도메인 `SourceRemovalPolicy`에 둔다.
  0. **기준 건수**(50% 비교 대상) = 그 출처의 마지막 "정상 완료" 작업(SUCCEEDED, `removalSkipped=false`, `fetched > 0`,
     `failed = 0`, `invalid = 0`, `PlaceImportJob.isRemovalReference()`)의 `fetched`. 정상 완료 = 작업이 끝난 뒤 DB의 그 출처
     레코드 집합이 이번에 받은 원본 집합과 정확히 같아진 작업이다. 그래야 기준 건수가 원본 크기이자 DB 상태다. 그런 작업이 없으면 기준 집합 크기를 쓴다
     (`SourceRemovalPolicy.referenceCount`). 원본을 받기 전에 `PlaceImportJobRepository.findLatestRemovalReference`
     (종료 시각, 같으면 id가 큰 순)로 읽는다.
     - 기준 집합 크기를 그대로 쓰지 않는 이유: 반영 실패로 제거를 건너뛴 실행은 새 레코드만 더하고 옛 레코드를 남겨 DB 건수가
       원본보다 커진다(예: 옛 4건이 새 2건으로 바뀌고 1건 반영 실패 → DB 5건). 그 수를 기준으로 삼으면 같은 원본(2건)이 다음부터
       계속 50% 미만이 되어 제거가 영원히 막힌다.
     - 제거를 건너뛴 실행은 기준이 되지 않으므로, 몇 행만 돌려주는 고장 난 원본은 기준을 끌어내리지 못하고 계속 안전장치에 걸린다.
     - `fetched = 0`인 성공(다른 인스턴스가 먼저 적재해 바로 끝낸 첫 기동 작업)은 원본 건수를 알려 주지 않으므로 기준에서
       뺀다. 기준이 0이면 어떤 원본이든 50% 이상이 되어 안전장치가 꺼지기 때문이다. 같은 이유로 기준 건수 0이면 제거하지
       않는다. (구현자 판단)
     - `failed > 0`인 작업은 기준이 아니다. 행 반영 실패는 제거를 건너뛰게 하지만, 사라진 레코드 제거 실패는 제거를 시도한
       뒤라 `removalSkipped=false`로 끝난다. 이 작업을 기준으로 삼으면 기준 8건 → 4건을 받아 제거가 모두 실패(DB는 여전히
       8건) → 기준이 4건으로 내려가 다음에 2건만 받아도 6건을 한꺼번에 지운다.
     - `invalid > 0`인 작업도 기준이 아니다. 기준 집합이 비어 있던 첫 적재는 깨진 행이 있어도 `removalSkipped=false`로 끝나므로
       이 조건으로 따로 뺀다. 그런 첫 적재 다음 실행은 기준 집합 크기를 기준으로 쓴다. 깨진 행이 없으면 KCISA 변환기의
       `fetched`(레코드 id로 중복 제거한 행 수)와 `seenRecordIds` 수가 같아져, 기준과 안전장치 비교값의 단위가 맞는다.
     - 도메인 판정(`isRemovalReference`)과 저장소 쿼리(`findLatestRemovalReference`, JPQL)는 같은 조건이어야 한다. 테스트가
       같은 경우 표(`ImportJobFixtures`)로 둘을 함께 검증한다.
  1. 원본을 받은 직후 `allowsRemoval(seen, 기준 집합 크기, 기준 건수, invalid)`로 원본만 보고 제거할 수 있는지 판단한다.
     `seenRecordIds` 수가 기준 건수의 50% 미만이거나 값이 깨진 행(`invalid`)이 있거나 기준 집합이 비어 있으면 불가. 가능하면
     제거 대상(기준 집합 − `seenRecordIds`, 현재 DB 기준)을 `retiring`으로 정해 행 처리(위 2단계 병합)에 넘기고, 불가하면
     `retiring`은 비어 있다.
  2. **행을 모두 처리한 뒤에** 제거한다. `allowsRemovalAfterSync(seen, 기준 집합 크기, 기준 건수, invalid, failed)` — 1의 조건에 더해 행 처리
     실패가 0건이어야 한다. 제거를 먼저 하면, 이름·주소가 바뀐 레코드의 새 행 처리가 실패했을 때 옛 근거만 지워져 장소가
     사라지기 때문이다(작업은 성공으로 끝나 알아채기 어렵다). 행 처리를 먼저 해도 1의 `retiring` 덕분에 새 레코드가 옛
     장소에 합쳐지므로 중복 장소는 생기지 않는다.
  3. 건너뛰면 작업은 성공, `removalSkipped=true`, 경고 로그(건수·기준 건수 포함). 기준 집합이 비어 있으면(첫 적재) 제거 없음.
  4. 대상마다 트랜잭션 하나: `isOnlyEvidence`면 `PlaceRepository.delete`(**장소 삭제**), 아니면 `removeEvidence`(**근거 제거**).
  - 작업이 다른 경로(오래된 작업 정리, 서버 종료)로 끝났는지는 행 처리 전, 행 처리 중 일정 간격, 제거 시작 전과 제거 중 일정
    간격으로 확인하고, 끝났으면 기록 없이 중단한다. 작업은 다른 경로가 남긴 FAILED 그대로이므로 기준이 되지 않는다.
  5. 사라진 레코드 제거가 하나라도 실패하면 `failed`에 더하고 경고 로그를 남긴다. 작업은 SUCCEEDED·`removalSkipped=false`로
     끝나지만 기준이 되지 않는다(0 참고).

  **제거 안전 불변식** (테스트: `PlaceImportJobTest`·`PlaceImportJobRepositoryIntegrationTest`가 같은 표 `ImportJobFixtures`로,
  `SourceRemovalPolicyTest`, `PlaceImportServiceIntegrationTest`)

  실행 결과와 기준 갱신 — 기준은 깨끗하게 끝난 실행만 바꾼다.

  | 실행 결과 | 작업 기록 | 기준 갱신 |
  |---|---|---|
  | 정상 완료(제거 포함·사라진 것 없음·첫 적재) | SUCCEEDED, skipped=false, failed=0, invalid=0, fetched>0 | 예 |
  | 값 검증 실패 행 있음(기준 집합 있음) | SUCCEEDED, skipped=true, invalid>0 | 아니오 |
  | 첫 적재에 값 검증 실패 행 있음 | SUCCEEDED, skipped=false, invalid>0 | 아니오 |
  | 행 반영 실패(기준 집합 있음) | SUCCEEDED, skipped=true, failed>0 | 아니오 |
  | 첫 적재에 행 반영 실패 | SUCCEEDED, skipped=false, failed>0 | 아니오 |
  | 사라진 레코드 제거 전부·일부 실패 | SUCCEEDED, skipped=false, failed>0 | 아니오 |
  | 절반 안전장치·기준 0으로 제거 건너뜀 | SUCCEEDED, skipped=true | 아니오 |
  | 다른 인스턴스가 먼저 적재해 0건으로 끝낸 첫 기동 | SUCCEEDED, 건수 모두 0 | 아니오 |
  | 조회 실패 등 예외 | FAILED | 아니오 |
  | 도중에 작업이 다른 경로로 끝남(오래된 작업 정리, 서버 종료), 종료 경합에서 밀림 | 다른 경로가 남긴 FAILED | 아니오 |
  | 진행 중 | RUNNING | 아니오 |

  이번 실행에서 제거를 막는 조건 — 하나라도 맞으면 제거하지 않는다.

  | 조건 | 판단 시점 | 이유 |
  |---|---|---|
  | 기준 집합이 비어 있음(첫 적재) | 받은 직후 | 지울 것이 없다 |
  | 기준 건수 0 | 받은 직후 | 0이면 어떤 원본이든 50% 이상이 되어 안전장치가 꺼진다 |
  | 받은 레코드 수 × 2 < 기준 건수 | 받은 직후 | 비정상(잘린) 원본으로 대량 삭제 방지 |
  | 값 검증 실패 행 > 0 | 받은 직후 | 이름·주소가 바뀐 새 행이 깨지면 옛 근거만 지워진다 |
  | 행 반영 실패 > 0 | 반영 뒤 | 이름·주소가 바뀐 새 행 반영이 실패하면 옛 근거만 지워진다 |
  | 작업이 더 이상 RUNNING이 아님 | 제거 시작 전·일정 간격 | 다른 실행에 넘어간 작업이 계속 쓰지 않게 한다 |

  회복(liveness)
  - 일시 장애(행 반영·제거 실패, 중단) 뒤에는 기준이 마지막 정상 완료 작업에 머문다. 정상 원본으로 다시 가져오면 남은
    레코드를 지우고 그 실행이 새 기준이 된다(영구 잠김 없음).
  - 고장 난(줄어든) 원본은 기준을 바꾸지 못하므로 반복해도 계속 건너뛴다.
  - 알려진 한계(사람 결정 필요 시 개입): 원본이 마지막 정상 완료 작업 대비 절반 미만으로 실제로 줄었으면(예: 새 uddi로
    교체) 계속 건너뛴다. 정상 완료 사이에 실패한 실행이 끼어 기준이 갱신되지 못한 경우도 같다. 이때는 작업 기록·설정을
    사람이 정리해야 한다(관리자 API 없음). 매번 값이 깨진 행이 있는 원본도 제거하지 않는다.
  - 기준은 정상 완료 실행마다 최대 절반까지 내려갈 수 있다(8 → 4 → 2). 실행마다 절반씩 줄어드는 고장 원본은 여러 번에 걸쳐
    지울 수 있다. 50% 안전장치의 설계 범위이며 원본을 믿는 쪽으로 정했다.
- 도메인 추가: `Place.hasEvidenceFrom(PetDataSource)`, `Place.hasEvidenceFromExcept(PetDataSource, Set<SourceRecordId>)`,
  `PlaceMatcher.findSamePlace(..., retiring, ...)`, `PlaceMatcher.candidateRadius()`, `SourceRemovalPolicy`, `PlaceImportJob.isRemovalReference()`,
  `PlaceImportJobRepository.findLatestRemovalReference`, `PlaceRepository.findBySourceRecord`, `findSourceRecordIds(source)`,
  `count()`(첫 기동 판단용).

## 작업 기록 (`PlaceImportJob` 애그리거트, V3 마이그레이션)
- `place.domain.PlaceImportJob`: id, source, status(RUNNING/SUCCEEDED/FAILED), trigger(SCHEDULED/STARTUP), startedAt,
  finishedAt, 건수(rawRows, fetched, registered, merged, updated, evidenceRemoved, placesDeleted, invalid, failed),
  removalSkipped, failureReason. 의도 메서드 `start`, `succeed`, `fail` (RUNNING에서만 전이).
- `import_job` 테이블. `CREATE UNIQUE INDEX ... ON import_job(source) WHERE status = 'RUNNING'`으로 출처당 동시 실행 하나를
  DB가 보장한다(여러 인스턴스가 같은 cron에 깨어나도 하나만 실행). 시작 실패(이미 실행 중)는 info 로그 후 건너뛴다.
- 시작 시 1시간 넘게 RUNNING인 작업은 FAILED("중단됨")로 바꾼 뒤 시작한다 (재시작으로 남은 RUNNING이 영원히 막지 않게).
  (구현자 판단)
- 정상 종료(재배포 등) 중에 가져오기가 진행 중이면, 이 인스턴스가 시작한 RUNNING 작업을 FAILED("종료됨: 서버가 가져오기
  중에 멈춤")로 바꾼다. 강제 종료처럼 이것도 못 하면 위의 1시간 정리가 처리한다.
- 조회 API는 없다. 기록은 DB와 로그로 확인한다.

## 실행 (`place/presentation`)
- `KcisaImportScheduler`: `@Scheduled(cron = "${pawmap.kcisa.import.cron}", zone = "Asia/Seoul")`로 애플리케이션 서비스만
  호출한다. 기본 cron = 매주 월요일 04:00 (`0 0 4 * * MON`). 데이터가 1회성이라 주 1회면 충분하다. (구현자 판단)
- 첫 기동: `ApplicationReadyEvent`에서 장소가 0개면 가져오기를 한 번 실행한다(별도 스레드, 기동을 막지 않음).
  로컬 개발 DB도 이것으로 전체가 채워진다(약 20초 + 저장 시간).
- `pawmap.kcisa.import.enabled`(기본 true)로 스케줄·첫 기동 실행을 끈다. 테스트는 false.
- 인증키(`pawmap.kcisa.service-key`)가 비어 있으면 경고 로그만 남기고 건너뛴다(작업 기록 없음).
- `@EnableScheduling`은 설정 클래스 하나(`common/config/SchedulingConfig`)에 둔다. 이 클래스는 KCISA 설정에 의존하지
  않고, 끄기는 스케줄러·기동 리스너 쪽 조건으로 한다.

## 설정
- `pawmap.kcisa.service-key=${KCISA_PET_FACILITY_SERVICE_KEY:}`, `pawmap.kcisa.base-url`(테스트에서 바꿈), page size 3000.
- `.env.example`에 `KCISA_PET_FACILITY_SERVICE_KEY=` 추가 (주석: data.go.kr **Encoding** 키). (사용자 확인)
- 클라이언트는 `RestClient`. 각 페이지에 `data` 배열이 없거나 `currentCount`와 크기가 다르면 예외 → 작업 FAILED.
  모은 행 수가 `totalCount`와 다르면 예외. 키를 로그에 남기지 않는다. 요청 URL에 키가 들어가므로 Boot가 관측(메트릭·
  트레이싱)을 붙인 `RestClient.Builder` 빈이 아니라 `RestClient.builder()`로 만든다.

## API 명세
엔드포인트 변경 없음 → openapi.yaml 변경 없음. 기존 `GET /places` 응답에 실제 데이터가 채워질 뿐이다.

## 접근 방식 (검토한 대안)
- 데이터 받기: **오픈 API**(선택) / 파일을 레포에(갱신이 수작업).
- 로컬 데이터: **로컬도 API로 전체**(선택, 운영과 같은 경로) / 전체 파일 커밋 / 서울 샘플.
- 실행: **스케줄러 + 첫 기동 1회**(선택) / 관리자 API(인증이 먼저 필요) / 수동 러너.
- 작업 기록: **DB 테이블**(선택, 다중 인스턴스 동시 실행 방지) / 메모리.
- 코드 위치: **place 안**(선택, PR 1 결정과 일치) / 별도 dataimport 컨텍스트.
- 사라진 행: **제거 + 50% 안전장치**(선택) / 제거 안 함.
- sourceRecordId: **원문 이름|주소**(선택) / SHA-256 해시.
- CAT: **"불가" 구절 제외 + 고양이카페 제외**(선택).

## 테스트
- 단위: 변환 규칙 0~12 각각(필수 값 누락 → invalid, 포함/제외, 고양이카페, DOG/CAT·"고양이 불가", PARTIAL/UNKNOWN, 카테고리·PARK, petDedicated,
  placeholder→null, sourceRecordId 정리, 중복 시 최신 행), `PlaceImportJob` 상태 전이, `Place.hasEvidenceFrom`·`hasEvidenceFromExcept`, `PlaceMatcher`의 `retiring` 병합,
  `SourceRemovalPolicy`(50%·invalid·반영 실패·기준 건수), `PlaceImportJob.isRemovalReference`(위 불변식 표 각 행, 저장소
  쿼리와 같은 표로 검증), `PlaceMatcher.candidateRadius`(판정 거리 + 거리 모델 여유, 판정은 구면 100m).
- 클라이언트: `MockRestServiceServer`로 페이지 순회, `data` 없는 응답(perPage 함정)·건수 불일치 시 예외.
- Testcontainers: 가져오기 유스케이스(가짜 `PetPlaceSource`) — 등록, 재실행 시 갱신, 다른 출처 장소와 병합, 같은 출처끼리
  비병합, 사라진 행의 근거 제거·장소 삭제, 이름이 바뀐 레코드의 옛 장소 이어 받기(장소 id 유지), 새 행 처리 실패 시 제거
  건너뜀, 50% 안전장치, 첫 적재 시 제거 없음, 행 실패 시 계속, 반영 실패로 건너뛴 뒤 같은 원본으로 재시도하면 제거,
  고장 난 원본은 반복해도 계속 건너뜀, 건수 0인 첫 기동 작업은 기준이 아님, 제거가 전부·일부 실패한 작업은 기준이 아니라
  다음에 원본이 더 줄면(8 → 4 실패 → 2) 지우지 않고 정상 원본(4)으로 회복, 첫 적재에 깨진 행이 있으면 기준이 아님, 제거 중
  중단된 작업은 기준이 아님, 구면 100m 이내·타원체 100m 초과 경계 좌표의 다른 출처 장소에 병합. 저장소 새 쿼리
  (`findLatestRemovalReference`가 `failed>0`·`invalid>0` 작업을 건너뛰는지 포함).
  동시 시작 방지(부분 유니크 인덱스), 오래된 RUNNING 정리. 첫 기동 실행 조건(장소 0개일 때만).

## 구현자에게 맡긴 것
클래스 이름, 패키지 내부 배치, 건수 필드의 JPA 매핑 방식, 로그 문구, RestClient 타임아웃 값.
