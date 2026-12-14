# 사용자 제보·신고 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 회원이 지도에 없는 장소를 리뷰와 함께 제보하고, 제보 장소·리뷰를 신고해 3명(2026-12-14 대표 결정으로 10명으로 변경)이 신고하면 자동으로 숨긴다.

**Architecture:** place에 `USER` 출처와 `HIDDEN` 상태, 제보용 같은 장소 판별을 더한다. 제보는 `PlaceSubmitted` 이벤트로 review가 리뷰를
만들고, 새 `report` 컨텍스트가 `ReportThresholdReached` 이벤트로 place·review 숨김을 일으킨다. 이벤트 수신기는 받는 쪽 presentation에 둔다.

**Tech Stack:** Java 21, Spring Boot 4, Spring Data JPA, JdbcTemplate, Flyway, PostgreSQL+PostGIS, Testcontainers.

**Spec:** `docs/superpowers/specs/2026-12-11-submission-report-design.md`

## Global Constraints
- AGENTS.md DDD 규칙: 다른 컨텍스트 `domain` import 금지, domain에 Spring 금지(JPA 애너테이션만 허용), 한 트랜잭션 한 애그리거트.
- `openapi.yaml`을 같은 태스크에서 먼저 고친다. 변경은 추가만.
- 적용된 V1~V9 수정 금지. 새 마이그레이션: V10(place), V11(review hidden), V12(report).
- 테스트·docker는 `direnv exec . ./gradlew ...` (worktree 루트). Docker Desktop을 켜지 않는다.
- 커밋하지 않는다(사람이 `/commit`). 태스크 끝마다 `git add -A`로 스테이징만.
- 응답·주석은 한글.

## Review Focus
1. 같은 이름 다른 표기("멍멍 카페" vs "멍멍카페")로 같은 곳을 두 번 제보 → 같은 장소에 연결 (Task 1 매처 테스트).
2. 제보 리뷰가 강아지인데 크기 없음 → 400이고 장소 행이 늘지 않음 (Task 3).
3. 이미 숨긴 대상에 4번째 신고 → 404(대상 없음), 오류 로그 없음 (Task 4).
4. 숨긴 장소에 리뷰 작성·내 리뷰 조회 → 404 / 빈 목록 (Task 1 `isVisible`가 ACTIVE만 보는지 테스트).
5. 숨긴 리뷰를 작성자가 수정 → 200, 여전히 숨김 (Task 2).

---

### Task 1: place 도메인 — USER 출처, HIDDEN, 제보자, 제보용 판별

**Files:**
- Modify: `place/domain/PetDataSource.java`(USER), `PlaceStatus.java`(HIDDEN), `Place.java`, `PlaceMatcher.java`
- Modify: `place/infrastructure/PlaceJpaRepository.java`(`findNearbyIncludingRetired`에 `p.status <> 'HIDDEN'`)
- Modify: `place/presentation/PetPolicyResponse.java`(`"USER" -> "사용자 제보"`), `PlaceResult`/`PlaceResponse`(`userSubmitted`)
- Create: `src/main/resources/db/migration/V10__add_place_submission.sql`
- Modify: `openapi.yaml`(PetDataSource enum에 USER, Place 스키마에 `userSubmitted: boolean` required)
- Test: `PlaceTest`, `PlaceMatcherTest`, `JpaPlaceRepositoryIntegrationTest`, `PlaceApiIntegrationTest`

**Interfaces (Produces):**
- `Place.submit(PlaceName, PlaceCategory, Location, PetPolicyEvidence userEvidence, long submittedBy): Place` — USER 근거가 아니면 IllegalArgumentException, 주소 없음, petDedicated=false.
- `Place.hide(): void` — ACTIVE→HIDDEN, HIDDEN이면 무시, RETIRED면 무시. `Place.isHidden()`, `Place.isActive()`.
- `Place.submittedBy(): OptionalLong`, `Place.isUserSubmittedOnly(): boolean`(근거가 모두 USER).
- `PlaceMatcher.findSubmissionMatch(PlaceName, Location, List<Place> nearestFirst): Optional<Place>` — HIDDEN 제외, 출처 규칙 없음, 맞는 ACTIVE 중 가장 가까운 것, 없으면 맞는 RETIRED 중 가장 가까운 것.
- `PlaceResult.userSubmitted()` boolean.

- [ ] **Step 1: 실패 테스트**
  - `PlaceTest`: `submitCreatesActivePlaceWithUserEvidenceAndSubmitter`, `submitRejectsNonUserEvidence`, `hideMovesActiveToHidden`, `hideIsIdempotent`, `hideIgnoresRetired`, `userSubmittedOnlyIsFalseWhenPublicEvidenceExists`.
  - `PlaceMatcherTest`: `submissionMatchesPlaceWithSameSource`(USER 장소에 USER 제보 → 연결), `submissionPrefersActiveOverNearerRetired`, `submissionRevivesRetiredWhenNoActive`, `submissionSkipsHidden`, `submissionMatchesSpacingVariant`("멍멍 카페"/"멍멍카페" 50m).
  - `JpaPlaceRepositoryIntegrationTest`: `hiddenPlaceExcludedFromSearchDetailAndImportCandidates`(findNearby·findNearbyIncludingRetired·findIdsByKakaoLinkStatus 모두 제외).
  - `PlaceApiIntegrationTest`: 상세 응답 `userSubmitted`(USER만 → true), USER 근거 `sourceName` = "사용자 제보", 숨긴 장소 상세 404.
- [ ] **Step 2: 실행해 실패 확인** — `direnv exec . ./gradlew test --tests '*PlaceTest' --tests '*PlaceMatcherTest'` → 컴파일 실패/FAIL.
- [ ] **Step 3: 구현.** V10:
  - `place.status` CHECK에 'HIDDEN', `place.submitted_by BIGINT NULL`(CHECK > 0),
  - `place_pet_evidence.source` CHECK에 'USER'(V6처럼 DROP 후 ADD).
- [ ] **Step 4: 통과 확인** — 위 테스트 + `PlaceImportServiceIntegrationTest`.
- [ ] **Step 5: `git add -A`**

### Task 2: review 숨김과 신고·제보용 application 메서드

**Files:**
- Modify: `review/domain/Review.java`(`hidden` 컬럼, `hide()`, `isHidden()`), `JdbcReviewQueries`(목록·개수·요약 `AND NOT hidden`)
- Modify: `ReviewResult`(+`hidden`), `MyReviewsResponse`/`ReviewResponse`가 내 리뷰에서 `hidden` 노출, `ReviewService`
- Create: `V11__add_review_hidden.sql`(`hidden BOOLEAN NOT NULL DEFAULT false`)
- Modify: `openapi.yaml`(내 리뷰 항목에 `hidden: boolean`)
- Test: `ReviewTest`, `ReviewReadApiIntegrationTest`, `ReviewWriteApiIntegrationTest`

**Interfaces (Produces):**
- `ReviewService.validate(ReviewCommand): void` — `toChecks` + `ReviewComment.of`만, 위반 시 `InvalidReviewException`.
- `ReviewService.writeForSubmission(long memberId, long placeId, ReviewCommand): void` — `@Transactional(propagation = REQUIRES_NEW)`, 이미 리뷰가 있으면 아무것도 안 함, 그 외 `write`와 같은 규칙.
- `ReviewService.hide(long reviewId): void` — REQUIRES_NEW, 없으면 무시.
- `ReviewQueryService.reportTarget(long reviewId): Optional<ReviewReportTarget>`; `record ReviewReportTarget(long reviewId, long authorId)` — 숨기지 않았고 장소가 보이는 리뷰만.

- [ ] **Step 1: 실패 테스트**
  - `ReviewTest.hideIsIdempotent`.
  - 읽기 API: `hiddenReviewExcludedFromListAndSummary`, `hiddenReviewShownInMineWithHiddenTrue`.
  - 쓰기 API: `authorCanEditHiddenReviewAndItStaysHidden`.
  - 서비스(통합): `writeForSubmissionSkipsWhenReviewExists`, `validateRejectsDogWithoutSize`.
- [ ] **Step 2: 실패 확인** — `direnv exec . ./gradlew test --tests 'com.pawmap.review.*'`
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** (같은 명령)
- [ ] **Step 5: `git add -A`**

### Task 3: 제보 API

**Files:**
- Create: `place/application/PlaceSubmissionService.java`, `SubmitPlaceCommand.java`, `SubmittedReview.java`, `PlaceSubmitted.java`, `PlaceSubmissionResult.java`, `NearbyPlaceResult.java`
- Create: `place/presentation/PlaceSubmissionController.java`, `PlaceSubmissionRequest.java`, `PlaceSubmissionResponse.java`, `NearbyPlaceResponse.java`
- Create: `review/presentation/PlaceSubmittedListener.java`
- Modify: `openapi.yaml`(두 엔드포인트)
- Test: `place/presentation/PlaceSubmissionApiIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1 `Place.submit`, `findSubmissionMatch`, `Place.revive`; Task 2 `ReviewService.validate`, `writeForSubmission`.
- `record SubmittedReview(Set<String> pets, Set<String> sizes, String visitedArea, boolean revisit, String comment)`.
- `record PlaceSubmitted(long placeId, long memberId, SubmittedReview review)`.
- `PlaceSubmissionService.nearby(double lat, double lng): List<NearbyPlaceResult>` — ACTIVE, 100m, 가까운 순, 최대 10. `record NearbyPlaceResult(long id, String name, String category, double lat, double lng, int distanceMeters)`.
- `PlaceSubmissionService.submit(long memberId, SubmitPlaceCommand): PlaceSubmissionResult(long placeId, boolean linkedToExisting)`
  - 후보는 `findNearbyIncludingRetired(location, matcher.candidateRadius())`.
  - 새 장소·되살림은 USER 근거(UUID, 오늘 Asia/Seoul, INDOOR→ALL_AREAS 그 외 PARTIAL, pets→place PetType)로 만든다.
  - ACTIVE 연결이면 장소는 바꾸지 않는다.
  - 끝에 `events.publishEvent(new PlaceSubmitted(...))`.
  - 모르는 category·pets 값은 400.
- 컨트롤러 순서: `reviewService.validate(...)` → `submit` → 201.
- 수신기: `@TransactionalEventListener(AFTER_COMMIT)` → `writeForSubmission`, 예외는 `log.warn` 후 삼킴.
- 응답 `{placeId, linkedToExisting}`.

- [ ] **Step 1: 실패 테스트**(`PlaceSubmissionApiIntegrationTest`)
  - 생성·연결: `submitCreatesPlaceAndReview`, `secondSubmissionSameNameWithin100mLinksAndAddsSecondMembersReview`, `submissionBySameMemberTwiceLinksWithoutSecondReview`.
  - 은퇴·숨김: `submissionNearRetiredPlaceRevivesItWithSameId`, `submissionNearHiddenPlaceCreatesNewPlace`.
  - 검증·인증: `invalidReviewReturns400AndCreatesNoPlace`(dog, sizes 빈 값 → place count 그대로), `unknownCategoryReturns400`, `withoutTokenReturns401`.
  - 근처 장소: `nearbyReturnsActivePlacesWithin100mNearestFirst`.
  - 가져오기: `importDoesNotRemoveUserEvidence`(KCISA 가져오기 실행 뒤에도 제보 장소 ACTIVE).
- [ ] **Step 2: 실패 확인** — `--tests '*PlaceSubmissionApiIntegrationTest'`
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인**
- [ ] **Step 5: `git add -A`**

### Task 4: report 컨텍스트와 자동 숨김

**Files:**
- Create: `report/domain/`(Report, ReportId, ReportTarget, ReportTargetType, ReportReason, ReportMemo, ReporterId, InvalidReportException, ReportAlreadyExistsException, ReportRepository)
- Create: `report/application/`(ReportService, ReportCommand, ReportThresholdReached, ReportTargetNotFoundException, SelfReportException, DuplicateReportException)
- Create: `report/infrastructure/`(JpaReportRepository, ReportJpaRepository), `report/presentation/`(ReportController, ReportRequest, ReportExceptionHandler)
- Create: `place/presentation/PlaceReportListener.java`, `review/presentation/ReviewReportListener.java`
- Create: `place/application/PlaceModerationService.java`(`hide(long)` REQUIRES_NEW, `reportTarget(long): Optional<PlaceReportTarget(long placeId, long submitterId)>` — ACTIVE이고 USER 근거만)
- Create: `V12__create_report.sql`(유일 제약 `uq_report_target_reporter(target_type, target_id, reporter_id)`, CHECK로 enum 값)
- Modify: `openapi.yaml`(`POST /api/reports`)
- Test: `report/domain/ReportTest.java`, `report/presentation/ReportApiIntegrationTest.java`

**Interfaces:**
- `ReportReason`: NOT_EXIST, PETS_NOT_ALLOWED, DUPLICATE, OTHER(장소) / ABUSIVE, ADVERTISEMENT, UNRELATED, OTHER(리뷰). `OTHER`는 둘 다 허용. `Report.file(ReportTarget, ReporterId, ReportReason, ReportMemo|null, Instant)`가 짝을 검증.
- `ReportService.report(long memberId, ReportCommand(String targetType, long targetId, String reason, String memo)): void`
  - 대상 없음 404 → 자기 글 403 → 중복 409(사전 확인 + 유일 제약).
  - 저장 → `countByTarget >= 3`(2026-12-14 대표 결정으로 10명으로 변경)이면 `ReportThresholdReached(String targetType, long targetId)`.
- `ReportThresholdReached` 상수 `THRESHOLD = 3` (2026-12-14 대표 결정으로 10명으로 변경, 실제 위치: `ReportHidingPolicy.THRESHOLD = 10`).

- [ ] **Step 1: 실패 테스트**
  - `ReportTest`: `placeReasonOnReviewRejected`, `otherAllowedForBoth`, `memoBlankBecomesEmpty`, `memoOver200Rejected`.
  - API 통합:
    - 숨김: `threeDistinctReportersHidePlace`(2026-12-14 대표 결정으로 10명으로 변경, 새 이름 `thresholdDistinctReportersHidePlace`)(→ 상세 404, 검색 제외), `threeReportersHideReview`(새 이름 `thresholdReportersHideReview`)(→ 목록·요약 제외), `reportOnHiddenTarget404`.
    - 거부: `duplicateReport409`, `selfReport403`(제보자, 리뷰 작성자), `publicPlaceReport404`, `reasonMismatch400`, `withoutToken401`.
- [ ] **Step 2: 실패 확인** — `--tests 'com.pawmap.report.*'`
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인**
- [ ] **Step 5: 전체 빌드** `direnv exec . ./gradlew build --rerun-tasks` → BUILD SUCCESSFUL, 테스트 수 보고. `git add -A`.

### 마무리
- Codex 리뷰 1번(`codex exec -s workspace-write "AGENTS.md의 리뷰어 규칙대로 이 브랜치를 리뷰하고 REVIEW.md에 써"`), 요약해 사람에게 묻고 반영, 재리뷰 최대 1번.
