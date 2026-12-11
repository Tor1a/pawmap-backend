# 리뷰 (PR 2) 설계

상위 설계: `docs/superpowers/specs/2026-12-10-review-login-submission-design.md`의 review 섹션과 "PR 나누기" 2번.
이 문서는 그 내용을 구현할 수준으로 구체화하고, 상위 설계에서 바뀐 점(장소 은퇴)을 적는다.

## 의도
사용자를 모으는 핵심 기능. 일반 별점·리뷰는 카카오 장소 링크로 보고, 앱은 **반려동물 관점의 리뷰**(누구와 갔고, 어디까지 들어갈 수 있었고,
또 가고 싶은지)에 집중한다. 로그인(PR 1, #9)은 끝났고, 이 PR은 장소에 리뷰를 쓰고 읽는 기능을 만든다. 제보·신고는 PR 3.

## 결정 (사람 확인)
- 리뷰 형식: 체크 항목 + 한 줄 후기(상위 설계, 2026-12-09). 한 회원·한 장소에 하나, 목록·요약은 비로그인 조회.
- **공공데이터에서 빠진 장소는 지우지 않고 은퇴(RETIRED)시킨다**(2026-12-11, B안 + 1번 방식). 리뷰 유무와 관계없이 모든 장소에 적용.
  은퇴한 장소는 지도·상세·리뷰에서 빠지고, 같은 장소가 다시 들어오면 되살아나 장소 ID와 리뷰가 이어진다.
  - 이유: 회원이 쓴 리뷰가 데이터 사정(식약처의 나눠 조회, 이름·주소 변경, 일시적 누락)으로 영구히 사라지지 않게 한다.
  - 상위 설계의 "장소 삭제 시 `PlaceDeleted` 이벤트로 리뷰 삭제"는 **없앤다**(가져오기가 장소를 지우지 않으므로).

## 목표 / 비목표 / 반목표
- 목표: 로그인한 회원이 보이는 장소에 리뷰를 쓰고·고치고·지운다. 누구나 장소의 리뷰 목록과 요약을 본다. 장소 응답에 리뷰 요약이 붙는다.
  공공데이터에서 빠졌다 돌아온 장소는 같은 ID와 리뷰를 유지한다.
- 비목표: 사진, 리뷰 기준 지도 필터, 신고·숨김(PR 3), 제보(PR 3), 정지 회원 리뷰 처리, 내 리뷰 전체 목록 화면, 리뷰 좋아요.
- 반목표: 가져오기가 리뷰나 리뷰가 달린 장소를 지우는 것, 한 회원이 한 장소에 리뷰를 둘 이상 갖는 것, 남의 리뷰를 고치거나 지우는 것,
  리뷰 요약이 공공데이터 동반 근거와 섞여 보이는 것, 은퇴한 장소가 지도에 남거나 은퇴한 레코드가 가져오기 안전장치(50%) 계산을 흐리는 것.

## 장소 은퇴 (place 컨텍스트 변경)
- `Place`에 `PlaceStatus`(ACTIVE|RETIRED, 기본 ACTIVE) 추가. 마이그레이션은 `place.status`(기존 행 ACTIVE).
- 불변식 "근거 1개 이상"은 유지한다. 은퇴한 장소는 **마지막 근거를 지우지 않고 그대로 둔다**(이 근거를 "남은 근거"라 부른다).
- 은퇴: `PlaceEvidenceSync.remove`에서 마지막 근거면 삭제 대신 `place.retire()`. `SyncOutcome.PLACE_DELETED`와 `ImportCounts.placesDeleted`는
  은퇴를 뜻하도록 이름·설명을 바꾼다(컬럼 이름 변경 여부는 구현자 판단, 바꾸면 같은 마이그레이션에서).
- 가져오기에서 은퇴한 장소의 근거는 **없는 것으로** 본다.
  - `findSourceRecordIds`(baseline·50% 기준)와 `findVerifiedOnBySourceRecordId`(알려진 레코드)는 ACTIVE 장소의 근거만 센다.
    그래서 은퇴한 레코드가 매 실행 제거 대상으로 다시 잡히거나 안전장치 계산을 부풀리지 않는다.
  - 돌아온 레코드는 "새 레코드"로 취급되어 정상 경로로 조회·반영된다.
- 되살리기(`PlaceEvidenceSync.sync`):
  - 같은 출처 레코드(`findBySourceRecord`)가 은퇴한 장소의 남은 근거면, 근거를 갱신하고 `revive()`.
  - 아니면 `PlaceMatcher` 후보에 은퇴한 장소도 넣는다. 은퇴한 장소의 남은 근거는 `retiring`처럼 "곧 없어질 근거"로 취급해 같은 출처라도
    합칠 수 있다. 은퇴한 장소에 합치면 새 근거를 더하고 **같은 출처의** 남은 근거만 지운 뒤 `revive()`(남은 근거는 원본에 이미 없으므로).
    다른 출처의 남은 근거는 남겨 두어, 그 출처의 원래 레코드가 돌아오면 레코드 ID로 같은 장소에 붙는다(Codex 리뷰 반영).
  - **단, 남은 근거의 레코드가 이번 실행에서 받은 레코드(`seenRecordIds`)에 있으면 "곧 없어질 근거"로 보지 않는다**(Claude 판단).
    같은 실행에서 이름이 비슷한 이웃 레코드가 먼저 와 은퇴한 장소를 가로채고, 정작 원래 레코드는 새 장소로 등록되어 장소 ID·리뷰가 엉뚱한
    곳에 붙는 일을 막는다. 그래서 `sync`는 이번 실행에서 받은 레코드 집합을 함께 받는다. 같은 실행 안 순서 케이스를 통합 테스트로 고정한다.
  - 같은 이름·100m 규칙(기존 `isSamePlace`)은 그대로. 후보 중 ACTIVE와 RETIRED가 함께 맞으면 ACTIVE 후보를 먼저 고르고, ACTIVE가 없을 때만 가장 가까운 RETIRED 후보를 고른다(Codex 리뷰 반영).
- 은퇴한 장소는 반경 검색·상세(404)·카카오 일괄 연결 대상·리뷰 쓰기/목록/요약(404)에서 빠진다.
- PR 3의 신고 숨김은 별도 상태로 다룬다(은퇴와 섞지 않는다: 숨긴 장소는 가져오기로 되살아나면 안 된다).

## review 컨텍스트 (새로 만듦)
- 애그리거트 `Review`: `ReviewId`, `PlaceId`·`MemberId`(ID 참조, review 도메인 안의 자체 값 객체 — 다른 컨텍스트 domain을 import하지 않는다),
  `ReviewChecks`, `ReviewComment`(선택), 작성·수정 시각.
  - `ReviewChecks`: 함께 간 반려동물 `Set<PetType>`(DOG/CAT, 1개 이상), 아이 크기 `Set<PetSize>`(SMALL/MEDIUM/LARGE —
    DOG가 있으면 1개 이상, 고양이만이면 비어 있어야 함), 동반 구역 `VisitedArea`(INDOOR/OUTDOOR_ONLY/PARTIAL), 또 가고 싶어요 `boolean`.
    `PetType`은 review 도메인에 자체 enum으로 둔다(place의 것을 import하지 않음).
  - `ReviewComment`: 앞뒤 공백 제거·연속 공백 하나로 줄인 뒤 1~200자. 비었으면 없음.
  - `Review.write(...)`, `edit(checks, comment, now)`, `isWrittenBy(MemberId)`.
- DB: `review(id, place_id, member_id, pets, sizes, visited_area, revisit, comment, created_at, updated_at)`,
  `UNIQUE(place_id, member_id)`. `place_id`는 `place(id)` 외래 키(장소를 지우지 않으므로 안전), `member_id`는 `member(id)` 외래 키.
  반려동물·크기 저장 방식(컬렉션 테이블 또는 배열·비트)은 구현자 판단 — 요약 집계 쿼리가 단순한 쪽.
- application
  - `ReviewService.write(memberId, placeId, checks, comment)`: 장소가 보이는지 place application으로 확인(아니면 404), 이미 그 회원 리뷰가
    있으면 409(애플리케이션 확인 + DB 유일 제약 위반도 409로 변환). `edit`·`delete`: 리뷰가 없으면 404, 본인이 아니면 403.
    삭제는 실제 삭제(지운 뒤 다시 쓸 수 있음).
  - 은퇴한 장소의 리뷰(Claude 판단): 수정은 404(장소가 보이지 않으므로), **삭제는 허용**(내 글은 언제나 지울 수 있게),
    `mine`은 빈 목록. 장소가 되살아나면 모두 원래대로.
  - 조회 전용 `ReviewQueryService`
    - `list(placeId, page, size)`: 최신순(작성 시각 내림차순, 같으면 ID 내림차순), 작성자 닉네임은 member application `nicknames`로 한 번에.
    - `summary(placeId)`, `summaries(Set<placeId>)`(장소 목록용, 한 번의 집계 쿼리).
    - `mine(memberId, placeId)`: 내 리뷰(없으면 비어 있음).
- place 쪽 협력: place application에 `PlaceQueryService.isVisible(placeId)`(또는 같은 의미의 조회) 추가. review는 이것만 쓴다.
  장소 응답의 요약은 place presentation이 review application `summaries`를 불러 붙인다.

## API (openapi.yaml 먼저 수정)
- `GET /api/places/{id}/reviews?page=0&size=20` (공개): `size` 1~50, 기본 20. 응답 `{items: [Review], page, size, totalElements}`.
  `Review` = `{id, nickname, pets[], sizes[], visitedArea, revisit, comment?, createdAt, updatedAt}`. 장소가 없거나 은퇴면 404.
- `GET /api/places/{id}/review-summary` (공개): `ReviewSummary` = `{reviewCount, pets{DOG, CAT}, sizes{SMALL, MEDIUM, LARGE},
  visitedAreas{INDOOR, OUTDOOR_ONLY, PARTIAL}, revisitCount}`(모두 개수). 리뷰가 없으면 0들.
- `POST /api/places/{id}/reviews` (Bearer): `ReviewRequest` = `{pets[], sizes[], visitedArea, revisit, comment?}` → 201 + `Review`.
  400(검증), 401, 404(장소), 409(이미 씀).
- `PUT /api/reviews/{id}` (Bearer): 같은 요청 → 200 + `Review`. 400, 401, 403(남의 리뷰), 404(리뷰 없음 또는 장소 은퇴).
- `DELETE /api/reviews/{id}` (Bearer) → 204. 401, 403, 404. 장소가 은퇴해도 지울 수 있다.
- `GET /api/members/me/reviews?placeId={id}` (Bearer): 내 리뷰 목록(이번 PR에서는 `placeId` 필수, 0개 또는 1개).
  응답은 `{items: [Review]}`. "내 리뷰 여부"를 공개 목록 대신 여기서 준다 — 공개 경로(`GET /api/places/**`)는 Bearer를 무시하기 때문.
  장소가 은퇴했으면 빈 목록.
- 장소 응답(`Place`, 목록·상세)에 `reviewSummary`(`ReviewSummary`, 항상 있음) 추가. 값 추가라 깨지는 변경 아님.

## 테스트
- domain 단위: 체크 항목 규칙(반려동물 0개, DOG인데 크기 없음, CAT만인데 크기 있음), 후기 공백 정리·200자, 편집 시각, 작성자 확인,
  장소 은퇴·되살리기 전이와 남은 근거 처리.
- 통합(Testcontainers):
  - 1인 1리뷰(애플리케이션 409 + 동시 요청에서 DB 제약 409), 남의 리뷰 수정·삭제 403, 지운 뒤 다시 쓰기.
  - 요약 집계 값, 목록 최신순·페이지·닉네임, 장소 목록 응답의 요약이 장소별로 맞음.
  - 가져오기: 마지막 근거가 빠진 장소는 은퇴(행·리뷰 유지, 검색·상세 404), baseline·알려진 레코드에서 빠짐, 같은 레코드가 돌아오면 되살아남,
    이름이 바뀐 같은 출처 레코드가 100m 안에 오면 은퇴한 장소에 합쳐져 되살아나고 남은 근거는 지워짐, 은퇴 장소가 50% 기준을 흐리지 않음.
  - 같은 실행에서 이웃 레코드가 남은 근거 레코드보다 먼저 와도, 남은 근거 레코드가 이번에 받은 것이면 원래 장소가 원래 레코드로 되살아남.
  - 은퇴한 장소에 리뷰 쓰기·목록·요약·수정 404, 삭제는 204, `mine`은 빈 목록.
- API: 인증 없는 쓰기 401, 검증 오류 400 형식, `GET /api/members/me/reviews` 인증 필요.

## 구현자에게 남긴 것
- 리뷰 반려동물·크기 저장 방식, `placesDeleted` 컬럼 이름 변경 여부, 페이지 응답 클래스 형태, 오류 응답 형식(기존 핸들러 방식 따름).
