# 리뷰·로그인·사용자 제보 설계

## 의도
사용자를 모으는 핵심 기능. 일반 별점·리뷰는 카카오/네이버 장소 링크로 보고(유지), 앱은 **반려동물 관점의 리뷰**에 집중한다.
공공데이터(KCISA·KTO)에 없는 장소는 사용자가 리뷰와 함께 제보한다. 이를 위해 카카오·네이버 로그인을 함께 만든다.

## 결정 (사람 확인, 2026-12-09~10)
- 리뷰 형식: 체크 항목 + 한 줄 후기. 조건·편의시설 항목은 넣지 않는다. 사진은 다음 버전.
- 사용자 제보는 첫 버전에 넣는다. 입력은 **지도 핀 + 이름·카테고리 직접 입력**(카카오에 없는 곳도 등록 가능).
- 제보 장소는 **즉시 노출**하고 "사용자 제보"로 표시한다. 잘못된 것은 신고로 거른다.
- 중복 제보: 핀 근처(100m) 기존 장소를 먼저 보여주고, 고르면 그 장소에 리뷰를 쓴다. 서버도 같은 장소 판별 규칙으로 한 번 더 막는다.
- 로그인: **카카오 + 네이버**. 받는 정보는 제공자 회원 번호·닉네임만. 두 제공자 계정은 연결하지 않는다(별도 회원).
- 인증 유지: **JWT**. 액세스 토큰 15분(응답 본문), 리프레시 토큰 14일(HttpOnly 쿠키). **Redis**에 리프레시 토큰(회전, 재사용 감지 시 전부 폐기)과
  로그아웃·정지된 액세스 토큰 무효 목록을 둔다. 역할 USER/ADMIN.
- 신고: 제보 장소와 리뷰 둘 다. 한 회원이 한 대상에 한 번. **서로 다른 회원 3건이면 자동 숨김.** (2026-12-14 대표 결정으로 10명으로 변경) 숨김 해제는 관리자 기능 전까지 DB 직접.

## 목표 / 비목표 / 반목표
- 목표: 로그인한 사용자가 장소에 반려동물 관점 리뷰를 남기고, 지도에 없는 장소를 리뷰와 함께 제보하고, 부적절한 제보·리뷰를 신고로 숨긴다.
  누구나(비로그인) 리뷰 목록과 요약을 본다.
- 비목표: 사진, 지도 필터(리뷰 기준), 관리자 화면(숨김 복구·회원 정지 UI), 계정 연결, 닉네임 정책 고도화, 이메일 수집.
- 반목표: 공공데이터 가져오기가 제보 장소나 리뷰를 지우는 것, 리뷰 요약이 공공데이터 근거와 섞여 보이는 것, 토큰·제공자 비밀값이 로그에
  남는 것, 한 사람이 같은 장소에 리뷰를 여러 개 쓰거나 같은 대상을 여러 번 신고해 숨기는 것.

## 바운디드 컨텍스트

### member (새로 만듦)
- 애그리거트 `Member`: `MemberId`, `SocialAccount(provider: KAKAO|NAVER, providerUserId)`(유일), `Nickname`(1~20자, 제공자 닉네임이 없거나
  길면 "멍냥이" + 숫자 4자리), `MemberRole`(USER|ADMIN, 기본 USER), `MemberStatus`(ACTIVE|SUSPENDED), 가입 시각.
  - `suspend()`, `isActive()`. 정지 이벤트 `MemberSuspended`(토큰 폐기용).
- application
  - `SocialLoginService.login(provider, authorizationCode, redirectUri, state)` → 제공자 토큰 교환 → 회원 조회/생성 → 토큰 발급.
    정지 회원은 로그인 거부.
  - `TokenService`: `refresh(refreshToken)`(회전), `logout(accessToken, refreshToken)`, `revokeAll(MemberId)`.
  - 포트: `SocialOAuthClient`(제공자별 구현), `RefreshTokenStore`, `AccessTokenDenylist`, `TokenIssuer`.
  - 다른 컨텍스트용 조회: `MemberQueryService.nicknames(Set<MemberId>)`(리뷰 작성자 표시용).
- infrastructure: 카카오(`kauth.kakao.com/oauth/token`, `kapi.kakao.com/v2/user/me`)·네이버(`nid.naver.com/oauth2.0/token`,
  `openapi.naver.com/v1/nid/me`) 클라이언트, Redis 저장소, JWT(HS256) 발급·검증.
- presentation: 인증 API, Spring Security 필터(Bearer 액세스 토큰 검증 + 무효 목록 확인 + 회원 상태 확인 없이 토큰만 — 정지는 무효 목록과
  리프레시 폐기로 반영).

#### 토큰 규칙
- 액세스 토큰: JWT, 15분, `sub`=회원 ID, `role`, `jti`, `gen`(발급 때의 회원 토큰 세대). 서버 저장 없음.
- 리프레시 토큰: 무작위 불투명 문자열(256비트), 14일. Redis에 해시로 저장(`refresh:{hash}` → 회원 ID·사용 여부, TTL 14일),
  회원별 토큰 해시 목록 유지(만료된 항목은 저장·회전 때 정리). 사용 시 새 토큰으로 교체하고 옛 토큰은 "사용됨"으로 남긴다(TTL 동안).
  **사용된 토큰이 다시 오면 그 회원의 모든 리프레시 토큰을 폐기**한다.
- 쿠키: `pawmap_refresh`, HttpOnly, `Path=/api/auth`, `SameSite=Lax`, 운영에서 `Secure`.
- 로그아웃: 리프레시 토큰 폐기 + 액세스 토큰 `jti`를 남은 유효 시간 동안 무효 목록(`denied:{jti}`)에.
- 회원 토큰 세대: `token-gen:{id}`(정수, 없으면 0, TTL 14일). 검증 시 `gen` < 현재 세대면 거부. 세대 올림은 그 회원 리프레시 토큰 전부 폐기와
  한 Lua 스크립트로 원자적으로 한다(정지, 리프레시 재사용 감지, 이미 회전된 토큰으로 로그아웃). 발급은 세대 읽기 → 회원 상태 확인 → 서명 순서라
  확인 뒤 올라간 세대는 그 토큰을 무효로 만들고, 같은 초에 다시 로그인한 새 토큰은 새 세대라 통과한다.
- 정지(`MemberSuspended`): DB 커밋 전에 세대 올림 + 리프레시 전부 폐기(Redis 실패면 정지 롤백), 커밋 뒤 이벤트 처리기가 한 번 더(최선 노력).
- Redis 장애 시: 리프레시·로그아웃은 실패(503), 액세스 토큰 검증은 **거부 쪽으로 실패**(쓰기 API 401/503). 조회 API는 인증 없이 동작.
- Redis 운영 수칙: 무효 목록·세대·리프레시 토큰이 모두 Redis에 있으므로 영속화(AOF)를 켠다. Redis 데이터를 잃고 복구했다면 `JWT_SECRET`을 교체해
  기존 액세스 토큰을 한꺼번에 무효화한다(남은 노출은 최대 15분). 정지와 로그인이 겹치고 커밋 뒤 폐기까지 실패하는 경우도 같은 한계(최대 15분)로 받아들인다.

### review (새로 만듦)
- 애그리거트 `Review`: `ReviewId`, `PlaceId`, `MemberId`(ID 참조), `ReviewChecks`(값 객체):
  - 함께 간 반려동물 `Set<PetType>`(DOG/CAT, 1개 이상), 아이 크기 `Set<PetSize>`(SMALL/MEDIUM/LARGE, 강아지일 때 1개 이상, 고양이만이면 비움),
    동반 구역 `VisitedArea`(INDOOR/OUTDOOR_ONLY/PARTIAL), 또 가고 싶어요 `boolean`.
  - 한 줄 후기 `ReviewComment`(선택, 공백 정리 후 1~200자).
  - `ReviewVisibility`(VISIBLE|HIDDEN), 작성·수정 시각.
  - `edit(...)`, `hide()`. 한 회원·한 장소에 하나(DB 유일 제약 + 애플리케이션 확인).
- application: `ReviewService.write/edit/delete`(본인만), 조회 전용 `ReviewQueryService.list(placeId, page)`(숨김 제외, 최신순, 작성자 닉네임은
  member application 조회), `summary(placeId)`(숨김 제외: 리뷰 수, 반려동물별 수, 크기별 수, 동반 구역별 수, 재방문 비율).
- 장소 존재 확인은 place application(`PlaceQueryService.exists(PlaceId)` — 숨김 장소는 없는 것으로).
- ~~장소가 삭제되면 그 장소 리뷰도 삭제~~ → 2026-12-11 변경: 가져오기는 장소를 지우지 않고 은퇴(RETIRED)시키며 리뷰는 남는다. `docs/superpowers/specs/2026-12-11-review-design.md` 참고.

### place (기존 확장): 사용자 제보
- `PetDataSource`에 `USER` 추가. 제보 장소는 출처 `USER` 근거 하나를 가진다(`Place`는 근거 1개 이상 불변식 유지).
  - 근거: `sourceRecordId` = 제보 ID, 반려동물·범위는 제보와 함께 쓴 리뷰의 체크 항목에서 만든다(아이 크기 → sizeLimit 문구 없음, 동반 구역 →
    AccompanyScope: INDOOR→ALL_AREAS, OUTDOOR_ONLY·PARTIAL→PARTIAL), `verifiedOn` = 제보 날짜.
  - 가져오기의 사라진 근거 제거는 출처별이라 `USER` 근거를 건드리지 않는다. 공공데이터가 같은 장소를 가져오면 `PlaceMatcher`로 병합되어
    근거가 둘이 된다.
- `Place`에 `PlaceVisibility`(VISIBLE|HIDDEN) 추가. `hide()`. 숨긴 장소는 반경 검색·상세에서 빠진다(404).
- application
  - `PlaceSubmissionService.findNearby(lat, lng)` → 반경 100m 안 보이는 장소(가까운 순, 최대 10).
  - `PlaceSubmissionService.submit(memberId, name, category, lat, lng, reviewChecks, comment)`:
    `PlaceMatcher` 규칙(같은 이름, 100m)으로 기존 장소가 있으면 그 장소 ID를, 없으면 새 장소(USER 근거)를 만든다. 한 트랜잭션에 한 애그리거트
    규칙에 따라 장소 생성 후 `PlaceSubmitted(placeId, memberId, checks, comment)` 이벤트로 review가 리뷰를 만든다(이미 그 회원 리뷰가 있으면
    만들지 않음). 응답은 장소 ID와 "기존 장소에 연결됨" 여부.
  - 제보 장소는 카카오 링크 상태 UNCHECKED로 만들어 다음 일괄 연결 때 처리된다.
- 장소 응답에 `userSubmitted`(근거 중 USER만 있으면 true)와 `reviewSummary`(review application 조회) 추가.

### report (새로 만듦)
- 애그리거트 `Report`: `ReportId`, `ReportTarget(type: PLACE|REVIEW, targetId)`, `MemberId`(신고자), `ReportReason`, 메모(선택, 200자), 시각.
  - 사유: 장소 — NOT_EXIST, PETS_NOT_ALLOWED, DUPLICATE, OTHER / 리뷰 — ABUSIVE, ADVERTISEMENT, UNRELATED, OTHER.
  - 한 회원·한 대상에 하나(유일 제약).
- 장소 신고는 **USER 근거만 있는 장소**만 받는다(공공데이터 장소는 신고 대상이 아님 — 첫 버전).
- application `ReportService.report(...)`: 저장 후 같은 대상의 서로 다른 신고자 수가 3(2026-12-14 대표 결정으로 10명으로 변경)이 되면 `ReportThresholdReached(target)` 이벤트.
  place·review가 이벤트를 받아 `hide()`. 자기 리뷰·자기 제보 신고는 거부.

### 컨텍스트 간 협력 규칙
- 다른 컨텍스트 domain을 import하지 않는다. 조회는 상대 application, 변경은 도메인 이벤트(`@TransactionalEventListener(AFTER_COMMIT)` +
  수신 쪽 새 트랜잭션). 이벤트 수신 실패는 로그로 남기고 재시도는 범위 밖(첫 버전).
- 이벤트 타입은 보내는 컨텍스트의 application(또는 공개 이벤트 패키지)에 둔다.

## API (openapi.yaml 먼저 수정)
- 인증
  - `POST /api/auth/{provider}/login` `{code, redirectUri, state?}` → `{accessToken, expiresIn, member{id, nickname, role}}` + 리프레시 쿠키
  - `POST /api/auth/refresh` (쿠키) → 같은 응답 + 새 쿠키
  - `POST /api/auth/logout` (Bearer + 쿠키) → 204, 쿠키 삭제
  - `GET /api/members/me` (Bearer) → `{id, nickname, role}`
- 리뷰
  - `GET /api/places/{id}/reviews?page=&size=` (공개) → 목록(작성자 닉네임, 내 리뷰 여부는 로그인 시)
  - `GET /api/places/{id}/review-summary` (공개)
  - `POST /api/places/{id}/reviews`, `PUT /api/reviews/{id}`, `DELETE /api/reviews/{id}` (Bearer, 본인)
- 제보
  - `GET /api/place-submissions/nearby?lat=&lng=` (Bearer)
  - `POST /api/place-submissions` (Bearer) `{name, category, lat, lng, review{...}}` → `{placeId, linkedToExisting}`
- 신고: `POST /api/reports` (Bearer) `{targetType, targetId, reason, memo?}` → 201 / 409(이미 신고)
- 장소 응답: `userSubmitted`, `reviewSummary` 추가. `PetDataSource` enum에 `USER` 추가(값 추가 — 프론트 타입 재생성 필요, 커밋에 명시).
- 오류: 401(토큰 없음·만료·무효), 403(본인 아님·정지), 404, 409(중복 리뷰·중복 신고), 503(Redis·제공자 장애).

## 설정·인프라
- `compose.yaml`에 Redis(`redis:7-alpine`) 추가, 테스트는 Testcontainers Redis.
- 설정: `pawmap.auth.jwt-secret=${JWT_SECRET:}`(32바이트 이상, 없으면 기동 실패 — 테스트는 고정값), `pawmap.auth.kakao.client-id=${KAKAO_REST_API_KEY:}`,
  `pawmap.auth.kakao.client-secret=${KAKAO_CLIENT_SECRET:}`, `pawmap.auth.naver.client-id=${NAVER_CLIENT_ID:}`,
  `pawmap.auth.naver.client-secret=${NAVER_CLIENT_SECRET:}`, `pawmap.auth.cookie-secure`, 허용 redirectUri 목록.
- 비밀값·토큰은 로그·예외 메시지·`toString`에 남기지 않는다.
- 제공자 키가 없으면 그 제공자 로그인만 503.
- DB 마이그레이션: member, review, report 테이블; place에 visibility; evidence source에 USER.

## PR 나누기
1. **로그인**: member 컨텍스트, 카카오·네이버 로그인, JWT·Redis, Spring Security, `/api/auth/*`, `/api/members/me`, compose·Testcontainers Redis.
2. **리뷰**: review 컨텍스트, 리뷰 API·요약, 장소 응답의 `reviewSummary`, 공공데이터에서 빠진 장소 은퇴·되살리기.
3. **제보·신고**: place 제보(근처 장소, USER 근거, 숨김), report 컨텍스트, 자동 숨김 이벤트, 장소 응답의 `userSubmitted`.
PR마다 백엔드(명세 먼저) → 프론트 순서.

## 테스트
- domain 단위: 닉네임 규칙, 리뷰 체크 항목 검증(강아지면 크기 필수 등), 신고 사유와 대상 타입 짝, 숨김 전이, 제보 근거 변환.
- 토큰: 회전, 재사용 감지 시 전체 폐기, 로그아웃 무효 목록, 정지 시 거부, Redis 장애 시 거부(Testcontainers Redis).
- 제공자 클라이언트: `MockRestServiceServer`(토큰 교환·회원 정보·오류·비밀값 미노출).
- 통합(Testcontainers): 리뷰 1인 1개, 숨김 리뷰 요약 제외, 제보 → 기존 장소 연결/새 장소 생성 + 리뷰 생성, 신고 3건(2026-12-14 대표 결정으로 10명으로 변경) → 숨김 → 검색 제외,
  공공데이터 가져오기가 USER 근거·리뷰를 지우지 않음, 빠진 장소는 은퇴(리뷰 유지).
- API: 인증 없는 쓰기 401, 남의 리뷰 수정 403, 중복 409.
