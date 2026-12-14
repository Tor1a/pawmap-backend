# 사용자 제보·신고 설계 (PR 3)

상위 설계: `2026-12-10-review-login-submission-design.md`(사람 결정). 리뷰·은퇴: `2026-12-11-review-design.md`.
"Claude 판단"은 사람이 승인한 요약(2026-12-11)에 들어 있던 내 결정, "Claude 판단(구현 세부)"는 그 뒤 코드를 보고 정한 것이다.

## 의도
공공데이터에 없는 반려동물 동반 장소를 회원이 리뷰와 함께 제보해 지도를 넓힌다. 제보는 바로 보이고, 잘못된 제보·리뷰는
회원 신고로 거른다.

## 목표 / 비목표 / 반목표
- 목표: 지도 핀 + 이름·카테고리 + 리뷰로 제보, 근처 기존 장소 안내와 서버 중복 연결, 제보 장소·리뷰 신고, 서로 다른 회원 3명 신고 시 자동 숨김(2026-12-14 대표 결정으로 10명으로 변경).
- 비목표: 관리자 화면·숨김 해제 API(DB 직접), 제보 장소 수정·삭제, 공공데이터 장소 신고, 제보 횟수 제한, 이벤트 재시도.
- 반목표: 같은 장소가 제보로 중복 생성되는 것, 숨긴 장소가 가져오기·제보로 되살아나는 것, 리뷰 검증 실패인데 장소만 생기는 것,
  한 회원이 같은 대상을 여러 번 신고하거나 자기 글을 신고해 숨기는 것.

## 접근 (사람 결정 그대로)
- 상위 설계의 방식: place가 장소를 만들고 `PlaceSubmitted` 이벤트로 review가 리뷰를 만든다. 신고는 새 `report` 컨텍스트가 받고 임계값 도달
  이벤트로 place·review가 숨긴다. 한 트랜잭션에 한 애그리거트.
- 검토한 다른 방식: review 애플리케이션이 place를 불러 차례로 두 트랜잭션을 실행(이벤트 없이 조율) — 규칙("여러 애그리거트는 이벤트로")에
  어긋나서 쓰지 않는다.

## place: 사용자 제보
- `PetDataSource.USER` 추가(표시 이름 "사용자 제보"). openapi enum에 값 추가 — 프론트 타입 재생성 필요, 커밋에 명시.
- 제보 장소는 `USER` 근거 하나로 만든다.
  - `sourceRecordId` = 새 UUID 문자열, `verifiedOn` = 제보 날짜(Asia/Seoul).
  - 반려동물 = 리뷰의 함께 간 반려동물, 범위 = 동반 구역(INDOOR→ALL_AREAS, OUTDOOR_ONLY·PARTIAL→PARTIAL), 크기·조건·요금 문구 없음.
  - 주소 없음, 반려동물 전용 아님, 카카오 링크 UNCHECKED(다음 일괄 연결 때 처리).
- `Place`에 제보자 `submittedBy`(회원 ID, 공공데이터 장소는 없음) 기록 — 자기 제보 신고 거부용(Claude 판단).
- **같은 장소 판별(제보용)** — Claude 판단(구현 세부): 기존 `PlaceMatcher.findSamePlace`는 같은 출처 근거가 있는 후보를 건너뛰므로 두 번째
  제보가 첫 제보 장소를 못 찾는다. 제보는 출처 규칙 없이 `isSamePlace`(같은 이름·100m)만 쓴다.
  1. ACTIVE 후보 중 맞는 가장 가까운 장소 → 그 장소에 연결(근거는 더하지 않음).
  2. 없으면 RETIRED 후보 중 맞는 가장 가까운 장소 → USER 근거로 `revive`(장소 ID·예전 리뷰 유지, Claude 판단). 연결로 본다.
  3. 둘 다 없으면 새 장소.
  - HIDDEN 장소는 후보가 아니다(Claude 판단).
- **숨김**: 상위 설계의 별도 `PlaceVisibility` 대신 `PlaceStatus.HIDDEN`을 더한다 — Claude 판단(구현 세부). 신고 대상은 USER 근거만 있는
  장소이고 그런 장소는 가져오기가 은퇴시키지 않으므로 RETIRED와 HIDDEN이 겹치지 않는다. 기존 조회가 모두 `status = 'ACTIVE'`라 숨김이
  자동으로 검색·상세(404)·카카오 연결·리뷰 작성 대상에서 빠진다.
  - `hide()`: ACTIVE에서만, 이미 HIDDEN이면 아무것도 안 함(이벤트 중복 대비). RETIRED면 무시.
  - 가져오기 후보 조회(`findNearbyIncludingRetired`)에서 HIDDEN 제외 → 공공데이터가 같은 곳을 가져오면 새 장소가 생긴다.
- application
  - `PlaceSubmissionService.nearby(lat, lng)`: 반경 100m 안 ACTIVE 장소, 가까운 순, 최대 10.
  - `PlaceSubmissionService.submit(memberId, name, category, location, submittedReview)`: 위 판별로 장소 ID를 정하고 커밋 뒤
    `PlaceSubmitted(placeId, memberId, submittedReview)`를 낸다. 결과 `{placeId, linkedToExisting}`.
    `submittedReview`는 place.application의 원시값 레코드(pets, sizes, visitedArea, revisit, comment) — 장소 근거에는 pets·visitedArea만 쓴다.
  - `PlaceQueryService`: `reportableBy(placeId, memberId)`(ACTIVE이고 USER 근거만 있고 제보자가 아님), `hide(placeId)`(별도 서비스여도 됨).
- 장소 응답에 `userSubmitted`(근거가 모두 USER면 true).

## review
- `Review`에 숨김(`hidden`) 추가, `hide()`는 멱등. 숨긴 리뷰는 장소 리뷰 목록·요약에서 빠진다. 작성자의 `GET /api/members/me/reviews`에는
  보이고 응답에 `hidden` 필드를 둔다(Claude 판단). 숨긴 리뷰도 작성자가 수정·삭제할 수 있고 수정해도 숨김은 유지.
- 제보 리뷰 검증: 제보 API(place.presentation)가 place를 부르기 **전에** review application의 검증(`ReviewService.validate(ReviewCommand)`,
  도메인 `ReviewChecks`·`ReviewComment` 생성 규칙 그대로)을 불러 400을 먼저 돌려준다. place.presentation → review.application 의존은 이미
  있다(리뷰 요약).
- `PlaceSubmitted` 수신: 그 회원 리뷰가 이미 있으면 건너뛰고, 없으면 작성. 실패는 로그만(첫 버전).
- `ReviewQueryService`: `reportableBy(reviewId, memberId)`(보이는 리뷰이고 작성자가 아니고 장소가 ACTIVE).

## report (새 컨텍스트)
- 애그리거트 `Report`: `ReportId`, `ReportTarget(type: PLACE|REVIEW, targetId)`, 신고자 `MemberId`, `ReportReason`, 메모(선택, 공백 정리 후 1~200자), 시각.
  - 사유: 장소 — NOT_EXIST, PETS_NOT_ALLOWED, DUPLICATE, OTHER / 리뷰 — ABUSIVE, ADVERTISEMENT, UNRELATED, OTHER. 대상과 맞지 않는 사유는 도메인에서 거부(400).
  - DB 유일 제약(target_type, target_id, reporter_id) → 409.
- `ReportService.report(memberId, command)`: 대상 확인(place·review application의 `reportableBy`; 없거나 숨김·은퇴면 404, 자기 글이면 403)
  → 저장 → 같은 대상 신고 수가 3 이상(2026-12-14 대표 결정으로 10명으로 변경)이면 `ReportThresholdReached(targetType, targetId)` 이벤트(이미 숨겨졌어도 다시 내도 무해).

## 컨텍스트 간 협력 — Claude 판단(구현 세부)
- 이벤트 타입은 보내는 쪽 application에 둔다: `place.application.PlaceSubmitted`, `report.application.ReportThresholdReached`.
- **수신기는 받는 쪽 presentation**에 둔다(외부 입력을 받는 어댑터, 기존 `PlaceImportStartupListener`와 같은 자리).
  application에 두면 report.application → place.application(대상 확인)과 place.application → report.application(이벤트 수신)이 순환한다.
  - `review.presentation`: `PlaceSubmitted` 수신 → `ReviewService`.
  - `place.presentation`, `review.presentation`: `ReportThresholdReached` 수신 → 각자 숨김.
- 수신은 `@TransactionalEventListener(AFTER_COMMIT)` + 받는 쪽 새 트랜잭션(`REQUIRES_NEW`). 같은 스레드에서 실행되므로 제보 응답이 나갈 때
  리뷰는 이미 만들어져 있다.

## API (openapi.yaml 먼저)
- `GET /api/place-submissions/nearby?lat=&lng=` (Bearer) → `[{id, name, category, lat, lng, distanceMeters}]`
- `POST /api/place-submissions` (Bearer) `{name, category, lat, lng, review{pets, sizes, visitedArea, revisit, comment?}}`
  → 201 `{placeId, linkedToExisting}`. 400(검증), 401.
- `POST /api/reports` (Bearer) `{targetType, targetId, reason, memo?}` → 201 / 400 / 403(자기 글) / 404 / 409(이미 신고).
- 장소 응답에 `userSubmitted`, `PetDataSource`에 `USER`, 내 리뷰 응답에 `hidden`. 모두 추가만(깨지는 변경 없음).

## DB
- 다음 번호부터(V10~). place: status에 HIDDEN, `submitted_by BIGINT NULL`; 근거 source에 USER; review: `hidden BOOLEAN NOT NULL DEFAULT false`;
  report 테이블(유일 제약, 대상별 조회 인덱스). 적용된 V1~V9는 고치지 않는다.

## 테스트
- 도메인 단위: USER 근거 변환(동반 구역 매핑), `hide` 전이·멱등, 사유↔대상 짝, 신고 메모 규칙, 제보용 같은 장소 판별(ACTIVE 우선, RETIRED 되살림,
  HIDDEN 제외, 같은 출처여도 연결).
- 통합: 제보 → 새 장소 + 리뷰, 같은 이름 100m 두 번째 제보 → 같은 장소 + 두 번째 회원 리뷰, 이미 리뷰가 있으면 리뷰 건너뜀, 은퇴 장소 되살림,
  리뷰 검증 실패 시 장소 안 생김, 신고 3명(2026-12-14 대표 결정으로 10명으로 변경) → 장소 숨김 → 검색·상세 404, 리뷰 숨김 → 목록·요약 제외·내 리뷰엔 보임, 중복 신고 409,
  자기 글 403, 공공데이터 장소 신고 404, 가져오기가 숨긴 장소를 되살리지 않고 USER 근거를 지우지 않음, 인증 없는 요청 401.

## 진행 방식 (사람 결정)
단계별 리뷰 없이 직접 구현, 끝에 Codex 리뷰 1번 + 반영 후 재리뷰 최대 1번.

## 구현 중 바뀐 것 (Codex 리뷰 반영, 2026-12-11)
- 숨긴 장소의 상세·리뷰 작성 차단: 장소 확인을 "은퇴가 아님"에서 "ACTIVE"로 바꿨다.
- 동반 구역 → 동반 범위 규칙은 place 도메인 `SubmittedVisitArea`, 숨김 조건(3명, 2026-12-14 대표 결정으로 10명으로 변경)은 report 도메인 서비스 `ReportHidingPolicy`.
- 동시성: 제보 전체와 대상별 신고를 PostgreSQL advisory lock 으로 직렬화, `Review`·`Place`는 `@DynamicUpdate`(수정·숨김·카카오 연결이 서로의 컬럼을 덮어쓰지 않게).
- 은퇴한 장소를 제보로 되살리면 제보자를 기록한다(`Place.reviveBySubmission`).
- 범위 밖으로 둔 것(사람 결정): 숨긴 장소 재제보 차단, 이벤트 수신 비동기화, 가져오기와 제보의 동시 생성 직렬화, 공공데이터 장소 신고(다음 기능에서 따로 설계).
