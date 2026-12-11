# 로그인(member 컨텍스트, 카카오·네이버, JWT·Redis) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 카카오·네이버 소셜 로그인으로 회원을 만들고, JWT 액세스 토큰과 Redis에 저장한 회전형 리프레시 토큰으로 로그인 상태를 유지한다 (리뷰·제보·신고 PR의 기반).

**Architecture:** 새 바운디드 컨텍스트 `com.pawmap.member`(domain/application/infrastructure/presentation). 액세스 토큰 검증은 Spring Security OAuth2 Resource Server(Nimbus, HS256)에 Redis 무효 목록 검사를 validator로 붙인다. 리프레시 토큰은 불투명 무작위 문자열을 해시로 Redis에 저장하고 Lua 스크립트로 원자적으로 회전·재사용 감지한다. 다른 컨텍스트는 `member.application`의 `AuthenticatedMember`만 쓴다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring Security 7 (`spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`), `spring-boot-starter-data-redis`, Flyway, PostgreSQL, Redis 7, JUnit 5 + AssertJ, `MockRestServiceServer`, Testcontainers(PostGIS, Redis).

**Spec:** `docs/superpowers/specs/2026-12-10-review-login-submission-design.md` ("member", "토큰 규칙", "API" 인증 부분, "설정·인프라", PR 1)

## Global Constraints
- AGENTS.md DDD: `member.domain`에 Spring 의존 없음(JPA 애너테이션만 허용). 포트는 `member.application`, 구현은 `member.infrastructure`. 다른 컨텍스트는 `member.application`만 참조.
- `openapi.yaml`을 같은 작업에서 먼저 수정한다. 기존 엔드포인트 동작·응답은 바꾸지 않는다(공개 GET 유지).
- 비밀값(JWT 시크릿, 제공자 client secret, 제공자 액세스 토큰, 우리 리프레시 토큰)을 로그·예외 메시지·`toString`에 남기지 않는다.
- 토큰 값: 액세스 15분(`expiresIn`=900), 리프레시 14일. 쿠키 `pawmap_refresh`, HttpOnly, `Path=/api/auth`, `SameSite=Lax`, `Secure`는 `pawmap.auth.cookie-secure`(기본 false, 운영 true).
- 설정 키: `pawmap.auth.jwt-secret=${JWT_SECRET:}`(UTF-8 32바이트 미만이면 기동 실패), `pawmap.auth.allowed-redirect-uris=${AUTH_ALLOWED_REDIRECT_URIS:http://localhost:5173/auth/callback/kakao,http://localhost:5173/auth/callback/naver}`, `pawmap.auth.cookie-secure=${AUTH_COOKIE_SECURE:false}`, `pawmap.auth.kakao.client-id=${KAKAO_REST_API_KEY:}`, `pawmap.auth.kakao.client-secret=${KAKAO_CLIENT_SECRET:}`, `pawmap.auth.naver.client-id=${NAVER_CLIENT_ID:}`, `pawmap.auth.naver.client-secret=${NAVER_CLIENT_SECRET:}`.
- `build.gradle` 테스트 태스크: `pawmap.auth.jwt-secret`=고정 테스트 값(32바이트 이상), 제공자 키는 빈 값.
- Redis 키 접두사 `pawmap:`. Redis 장애 시 리프레시·로그아웃은 503, 액세스 토큰 검증은 거부(401).
- 로컬 Docker 명령·gradle 테스트는 `DOCKER_CONTEXT=desktop-linux`를 붙여 실행한다(이 맥의 전역 context가 원격 서버).
- 커밋은 사람이 요청할 때만. 각 Task의 커밋 단계는 건너뛴다.

## Review Focus
1. 같은 리프레시 토큰으로 거의 동시에 두 번 갱신(탭 두 개) → 두 번째는 재사용으로 보아 전부 폐기된다. 의도된 동작이며 프론트가 갱신을 한 번만 하도록(single-flight) PR 설명에 적는다 (Task 2 `concurrentReuseRevokesFamily`).
2. 로그아웃 후 아직 만료 전인 액세스 토큰으로 `/api/members/me` → 401 (Task 4 `logoutDeniesAccessToken`).
3. Redis가 내려간 상태에서 보호 API → 401(검증 거부), 공개 GET `/api/places` → 200 (Task 4 `redisDownDeniesProtectedButKeepsPublic`).
4. 허용 목록에 없는 `redirectUri`로 로그인 → 400, 제공자 호출 없음 (Task 3 `rejectsUnknownRedirectUri`).
5. 제공자 닉네임이 비었거나 20자 초과·이모지 포함 → 규칙대로 대체/보존, 저장 실패 없음 (Task 1 `nicknameFallbacks`).

---

### Task 1: member 도메인과 저장소

**Files:**
- Create: `src/main/java/com/pawmap/member/domain/{Member,MemberId,SocialAccount,SocialProvider,Nickname,MemberRole,MemberStatus,MemberRepository}.java`
- Create: `src/main/java/com/pawmap/member/infrastructure/{JpaMemberRepository,MemberJpaRepository}.java`
- Create: `src/main/resources/db/migration/V7__create_member.sql`
- Test: `src/test/java/com/pawmap/member/domain/{MemberTest,NicknameTest}.java`, `src/test/java/com/pawmap/member/infrastructure/JpaMemberRepositoryIntegrationTest.java`

**Interfaces:**
- Produces:
  - `enum SocialProvider { KAKAO, NAVER }`, `enum MemberRole { USER, ADMIN }`, `enum MemberStatus { ACTIVE, SUSPENDED }`
  - `record MemberId(long value)` (양수 검증)
  - `@Embeddable record SocialAccount(SocialProvider provider, String providerUserId)` — providerUserId 공백 아님, 최대 64자
  - `@Embeddable record Nickname(String value)` — 1~20 code point, 앞뒤 공백 제거; `static Nickname fromProvider(String raw, java.util.random.RandomGenerator random)`: raw가 비었거나 정리 후 20 code point 초과면 `"멍냥이" + 4자리 숫자(1000~9999)`
  - `Member`: `static Member join(SocialAccount, Nickname, Instant now)`(USER, ACTIVE), `id(): MemberId`, `socialAccount()`, `nickname()`, `role()`, `status()`, `isActive()`, `suspend(Instant now)`(이미 정지면 그대로), `joinedAt()`
  - `MemberRepository`(domain 인터페이스): `Member save(Member)`, `Optional<Member> findById(MemberId)`, `Optional<Member> findBySocialAccount(SocialAccount)`
- V7: 테이블 `member(id bigserial pk, provider varchar(16) not null, provider_user_id varchar(64) not null, nickname varchar(80) not null, role varchar(16) not null, status varchar(16) not null, joined_at timestamptz not null, suspended_at timestamptz null, unique(provider, provider_user_id))`

- [ ] **Step 1: 실패하는 테스트**
  - `NicknameTest.nicknameFallbacks`: `fromProvider(null)`·`fromProvider("  ")` → `^멍냥이\d{4}$`; 21자 → 대체; `"  초코맘 "` → `"초코맘"`; 이모지 포함 `"🐶초코"` (3 code point) → 그대로.
  - `NicknameTest.rejectsInvalid`: `new Nickname("")`, 21 code point → `IllegalArgumentException`.
  - `MemberTest`: `join` → USER·ACTIVE; `suspend` → SUSPENDED, `isActive()` false; 두 번 정지해도 예외 없음.
  - `JpaMemberRepositoryIntegrationTest`: 저장 후 `findBySocialAccount`로 찾음; 같은 provider+id 두 번 저장 → `DataIntegrityViolationException`; KAKAO와 NAVER의 같은 id는 별개.
- [ ] **Step 2: 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests 'com.pawmap.member.*'` → 컴파일 실패
- [ ] **Step 3: 구현** — place 컨텍스트의 엔티티·`JpaPlaceRepository` 어댑터 패턴을 따른다.
- [ ] **Step 4: 통과 확인**
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 2: 토큰 — JWT 발급·검증과 Redis 저장소

**Files:**
- Modify: `build.gradle` (의존성: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, `spring-boot-starter-data-redis`; 테스트: `spring-boot-starter-security-test`, Redis Testcontainers는 `GenericContainer`; 테스트 systemProperty), `compose.yaml` (`redis: image 'redis:7-alpine', ports: ['6379']`), `src/test/java/com/pawmap/TestcontainersConfiguration.java` (`@Bean @ServiceConnection(name = "redis") GenericContainer<?> redisContainer()` — `redis:7-alpine`, 포트 6379), `src/main/resources/application.properties`(pawmap.auth.* 키), `.env.example`(JWT_SECRET, KAKAO_CLIENT_SECRET, NAVER_CLIENT_ID, NAVER_CLIENT_SECRET, AUTH_ALLOWED_REDIRECT_URIS, AUTH_COOKIE_SECURE 설명)
- Create: `member/application/{TokenService,IssuedTokens,AuthenticatedMember,TokenIssuer,RefreshTokenStore,AccessTokenDenylist,InvalidRefreshTokenException,AuthUnavailableException}.java`, `member/infrastructure/{AuthProperties,JwtTokenIssuer,RedisRefreshTokenStore,RedisAccessTokenDenylist,AuthConfiguration}.java`, `src/main/resources/redis/rotate-refresh-token.lua`
- Test: `member/application/TokenServiceIntegrationTest.java`(Testcontainers Redis+DB), `member/infrastructure/{JwtTokenIssuerTest,AuthPropertiesTest}.java`

**Interfaces:**
- Consumes: Task 1 `MemberId`, `MemberRole`, `MemberRepository`, `Member`.
- Produces:
  - `record AuthenticatedMember(long memberId, String role)` (application, 다른 컨텍스트가 쓰는 유일한 타입)
  - `record IssuedTokens(String accessToken, long expiresInSeconds, String refreshToken, AuthenticatedMember member)`
  - 포트 `TokenIssuer`: `String issueAccessToken(MemberId, MemberRole, Instant now)`(claims: `sub`, `role`, `jti`(UUID), `iat`, `exp`=now+15분)
  - 포트 `RefreshTokenStore`: `void save(String tokenHash, MemberId, Instant expiresAt)`, `RotationResult rotate(String oldHash, String newHash, Instant now)` (`sealed`: `Rotated(MemberId)`, `Reused(MemberId)`, `Unknown`), `void revoke(String tokenHash)`, `void revokeAll(MemberId)`
  - 포트 `AccessTokenDenylist`: `void deny(String jti, Instant until)`, `boolean isDenied(String jti)`, `void denyAllBefore(MemberId, Instant suspendedAt)`, `boolean isDeniedForMember(MemberId, Instant issuedAt)`
  - `TokenService`: `IssuedTokens issue(Member)`, `IssuedTokens refresh(String refreshToken)`(Rotated → 회원 조회·ACTIVE 확인 후 새 쌍; Reused → `revokeAll` 후 `InvalidRefreshTokenException`; Unknown → `InvalidRefreshTokenException`; 회원 정지 → revokeAll + 예외), `void logout(String jti, Instant accessExpiresAt, String refreshTokenOrNull)`, `void revokeAll(MemberId)`
  - 리프레시 토큰: `SecureRandom` 32바이트 Base64URL(패딩 없음); 저장은 SHA-256 hex.
  - Redis 키: `pawmap:refresh:{hash}`(hash: memberId, used=0|1, TTL 14일), `pawmap:refresh-member:{memberId}`(set of hashes, TTL 14일 갱신), `pawmap:denied:{jti}`(TTL 남은 시간), `pawmap:denied-member:{memberId}`(값=정지 epoch초, TTL 15분).
  - Lua `rotate-refresh-token.lua`: 옛 키 없음 → `unknown`; used=1 → `reused:{memberId}`; 아니면 used=1로 바꾸고(TTL 유지) 새 키 생성·set 추가 → `rotated:{memberId}`. 한 번의 EVAL로 원자적.
  - `AuthProperties`(`@ConfigurationProperties("pawmap.auth")` record): jwtSecret(32바이트 미만이면 생성자에서 `IllegalStateException("pawmap.auth.jwt-secret(JWT_SECRET)은 32바이트 이상이어야 합니다")`), allowedRedirectUris(List), cookieSecure, kakao(clientId, clientSecret), naver(clientId, clientSecret); `toString`은 시크릿을 가린다.
  - Redis 예외(`DataAccessException`, 연결 실패)는 `AuthUnavailableException`으로 바꾼다.

- [ ] **Step 1: 실패하는 테스트**
  - `JwtTokenIssuerTest`: 발급 토큰을 같은 시크릿 `NimbusJwtDecoder`로 풀면 `sub`=회원 ID, `role`=USER, `exp-iat`=900초, `jti` 존재; 다른 시크릿으로는 실패.
  - `AuthPropertiesTest`: 31바이트 시크릿 → 예외, 메시지에 시크릿 값 없음; `toString`에 시크릿·client secret 없음.
  - `TokenServiceIntegrationTest`:
    - `refreshRotates`: issue → refresh(r1) → 새 r2, 액세스 토큰 발급; r2로 다시 refresh 성공.
    - `reuseRevokesFamily`: r1 → r2로 회전 후 r1 재사용 → `InvalidRefreshTokenException`, 이후 r2도 실패.
    - `concurrentReuseRevokesFamily`: 같은 r1으로 두 스레드 동시 refresh → 정확히 하나만 성공했다가 재사용 감지로 r2도 무효(최종적으로 두 토큰 모두 실패).
    - `unknownTokenRejected`, `suspendedMemberRefreshRejected`(회원 정지 후 refresh → 예외 + revokeAll).
    - `logoutRevokesRefreshAndDeniesJti`: logout 후 refresh 실패, `isDenied(jti)` true, TTL ≤ 남은 시간.
    - `redisDownThrowsAuthUnavailable`: Redis 컨테이너를 멈추거나 잘못된 포트의 별도 `LettuceConnectionFactory`로 만든 저장소 → `AuthUnavailableException`.
- [ ] **Step 2: 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests 'com.pawmap.member.*'`
- [ ] **Step 3: 구현** — `NimbusJwtEncoder`/`NimbusJwtDecoder.withSecretKey(...)`(HS256), Lua는 `DefaultRedisScript`로 `classpath:redis/rotate-refresh-token.lua`.
- [ ] **Step 4: 통과 확인** — 위 명령 + `DOCKER_CONTEXT=desktop-linux ./gradlew test` 전체(기존 테스트가 Redis·시크릿 추가로 깨지지 않는지)
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 3: 소셜 로그인 (카카오·네이버 클라이언트, SocialLoginService)

**Files:**
- Create: `member/application/{SocialLoginService,SocialOAuthClient,SocialProfile,LoginCommand,SocialLoginUnavailableException,SocialLoginFailedException,InvalidRedirectUriException,MemberSuspendedException}.java`, `member/infrastructure/{KakaoOAuthClient,NaverOAuthClient,OAuthClientConfiguration}.java`
- Test: `member/infrastructure/{KakaoOAuthClientTest,NaverOAuthClientTest}.java`(`MockRestServiceServer`), `member/application/SocialLoginServiceIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1 `Member*`, Task 2 `TokenService.issue`, `AuthProperties`.
- Produces:
  - 포트 `SocialOAuthClient`: `SocialProvider provider()`, `boolean isAvailable()`, `SocialProfile fetchProfile(String code, String redirectUri, String stateOrNull)`
  - `record SocialProfile(SocialProvider provider, String providerUserId, String nickname /* nullable */)`
  - `record LoginCommand(SocialProvider provider, String code, String redirectUri, String state)`
  - `SocialLoginService.login(LoginCommand) → IssuedTokens`: redirectUri가 `allowedRedirectUris`에 정확히 일치하지 않으면 `InvalidRedirectUriException`(제공자 호출 전); 제공자 클라이언트 `isAvailable()` false → `SocialLoginUnavailableException`; 프로필로 회원 찾기/없으면 `Member.join(... Nickname.fromProvider(nickname, random))`; 동시 가입 유일 제약 위반 시 다시 조회; 정지 회원 → `MemberSuspendedException`. 기존 회원의 닉네임은 바꾸지 않는다.
  - 카카오: `POST https://kauth.kakao.com/oauth/token` (form: grant_type=authorization_code, client_id, redirect_uri, code, client_secret(값 있을 때만)) → `access_token`; `GET https://kapi.kakao.com/v2/user/me` (Bearer) → `id`(숫자), 닉네임은 `kakao_account.profile.nickname` 없으면 `properties.nickname`.
  - 네이버: `POST https://nid.naver.com/oauth2.0/token` (form: grant_type=authorization_code, client_id, client_secret, code, state) → `access_token`(본문에 `error`가 있으면 실패); `GET https://openapi.naver.com/v1/nid/me` (Bearer) → `resultcode`=="00", `response.id`, `response.nickname`. state 없으면 `SocialLoginFailedException`.
  - 클라이언트 오류 처리: 4xx(잘못된/만료된 code) → `SocialLoginFailedException`(→ 401), 5xx·연결 실패 → `SocialLoginUnavailableException`(→ 503). 메시지에 code·토큰·시크릿 없음, cause 붙이지 않음(KCISA 클라이언트와 같은 방식). 타임아웃 연결 5s/읽기 10s, observation 태그에 URL이 남지 않게 KCISA처럼 별도 `RestClient.Builder`.
  - 기본 URL은 설정 가능하게(`pawmap.auth.kakao.auth-base-url` 등 테스트용) 하되 application.properties 기본값은 위 실제 주소.

- [ ] **Step 1: 실패하는 테스트**
  - `KakaoOAuthClientTest`: 정상(토큰 교환 form 값 확인, user/me Bearer 확인, 닉네임 우선순위), client_secret 빈 값이면 form에 없음, 401 → `SocialLoginFailedException`, 500 → `SocialLoginUnavailableException`, 예외 메시지에 code·client secret 없음.
  - `NaverOAuthClientTest`: 정상, 토큰 응답 `{"error":"invalid_request"}` → Failed, `resultcode` "024" → Failed, state 없음 → Failed.
  - `SocialLoginServiceIntegrationTest`(가짜 `SocialOAuthClient` 빈): 첫 로그인 → 회원 생성 + 토큰; 같은 프로필 재로그인 → 같은 회원, 닉네임 유지; `rejectsUnknownRedirectUri` → 예외, 가짜 클라이언트 호출 0회; 정지 회원 → `MemberSuspendedException`; 키 없는 제공자 → Unavailable.
- [ ] **Step 2: 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests 'com.pawmap.member.*'`
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인**
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 4: 보안 설정과 인증 API

**Files:**
- Modify: `openapi.yaml` (먼저: `components.securitySchemes.bearerAuth`(http bearer JWT); 경로 `POST /api/auth/{provider}/login`(provider enum kakao|naver, body `LoginRequest{code, redirectUri, state?}`), `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /api/members/me`; 스키마 `LoginResponse{accessToken, expiresIn, member: MemberSummary}`, `MemberSummary{id, nickname, role}`; 응답 401/403/503 공통 응답 추가)
- Create: `member/presentation/{SecurityConfig,AuthController,MemberController,AuthExceptionHandler,RefreshCookies,LoginRequest,LoginResponse,MemberSummaryResponse,DenylistJwtValidator}.java`, `member/application/MemberQueryService.java`
- Test: `member/presentation/AuthApiIntegrationTest.java`, `src/test/java/com/pawmap/place/presentation/PlaceApiIntegrationTest`(공개 유지 확인 1건 추가)

**Interfaces:**
- Consumes: Task 2 `TokenService`, `AccessTokenDenylist`, `AuthenticatedMember`; Task 3 `SocialLoginService`.
- Produces:
  - `MemberQueryService.me(long memberId) → MemberSummaryResult(id, nickname, role)`; 다음 PR용 `Map<Long, String> nicknames(Set<Long> memberIds)`.
  - `SecurityConfig`: stateless, CSRF 끔(리프레시 쿠키는 `SameSite=Lax` + `Path=/api/auth`로 보호), `oauth2ResourceServer().jwt()` + `JwtDecoder`에 `DenylistJwtValidator`(jti 무효·회원 단위 무효 확인; Redis 오류 → `OAuth2TokenValidatorResult.failure` = 거부)와 기본 timestamp validator. 인증 주체는 `AuthenticatedMember`로 변환(`JwtAuthenticationConverter`, 권한 `ROLE_USER`/`ROLE_ADMIN`).
  - 공개: `GET /api/places/**`, `GET /api/locations/**`, `POST /api/auth/**`, `/actuator/health`. 그 밖은 인증 필요. 401 응답은 `ProblemDetail` JSON.
  - `AuthController`:
    - `POST /api/auth/{provider}/login` → 200 `LoginResponse` + `Set-Cookie pawmap_refresh=...; HttpOnly; Path=/api/auth; Max-Age=1209600; SameSite=Lax[; Secure]`. provider 대소문자 무시, 모르는 값 → 400.
    - `POST /api/auth/refresh` → 쿠키 없음/무효 → 401 + 쿠키 삭제(`Max-Age=0`); 성공 → 200 + 새 쿠키.
    - `POST /api/auth/logout` → Bearer 있으면 jti 무효화, 쿠키 있으면 폐기; 항상 204 + 쿠키 삭제(토큰이 이미 무효여도 204).
  - `MemberController`: `GET /api/members/me` → 200 `MemberSummaryResponse`.
  - `AuthExceptionHandler`(`@RestControllerAdvice`, member.presentation): InvalidRedirectUri → 400, SocialLoginFailed·InvalidRefreshToken → 401, MemberSuspended → 403, SocialLoginUnavailable·AuthUnavailable → 503. 모두 `ProblemDetail`, 비밀값 없는 고정 문구.

- [ ] **Step 1: 실패하는 테스트** (`AuthApiIntegrationTest`, `@SpringBootTest` + MockMvc + Testcontainers, 가짜 `SocialOAuthClient` 빈)
  - `loginSetsRefreshCookie`: 200, 본문 accessToken·expiresIn 900·member.nickname, 쿠키 속성(HttpOnly, Path=/api/auth, SameSite=Lax, Max-Age 1209600).
  - `meRequiresToken`: 토큰 없음 401, 로그인 토큰으로 200.
  - `refreshRotatesCookie`: 쿠키로 refresh → 새 쿠키 값이 다름; 옛 쿠키 재사용 → 401 + `Max-Age=0`.
  - `logoutDeniesAccessToken`: logout 204 → 같은 액세스 토큰으로 `/api/members/me` 401, 옛 쿠키 refresh 401.
  - `unknownProvider400`, `invalidRedirectUri400`.
  - `redisDownDeniesProtectedButKeepsPublic`: `AccessTokenDenylist`를 예외 던지는 테스트 빈으로 바꾼 컨텍스트에서 `/api/members/me` 401, `GET /api/places?lat=37.5&lng=127` 200.
  - `PlaceApiIntegrationTest`에 `placesArePublic`(토큰 없이 200) 추가.
- [ ] **Step 2: 실패 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew test --tests '*AuthApiIntegrationTest' --tests '*PlaceApiIntegrationTest'`
- [ ] **Step 3: 구현** — openapi 먼저, 그다음 코드.
- [ ] **Step 4: 통과 확인** — `DOCKER_CONTEXT=desktop-linux ./gradlew build`
- [ ] **Step 5: 커밋 (건너뜀)**

### Task 5: 로컬 실행 확인 (컨트롤러가 직접)

- [ ] **Step 1:** 워크트리 `.env/.env.local`에 `JWT_SECRET`이 없으면 사람에게 알리고, 승인 시 무작위 값(`openssl rand -base64 48`)을 넣는다(값 출력 금지).
- [ ] **Step 2:** `DOCKER_CONTEXT=desktop-linux ./gradlew bootRun` → Postgres·Redis 컨테이너가 뜨고 기동 성공.
- [ ] **Step 3:** `curl` 확인: `GET /api/places?lat=37.5&lng=127` 200, `GET /api/members/me` 401(ProblemDetail), `POST /api/auth/refresh` 401, `POST /api/auth/kakao/login`(잘못된 code) → 401(실제 카카오가 거부) 또는 키가 없으면 503.
- [ ] **Step 4:** 실제 카카오·네이버 로그인 왕복은 프론트 PR에서 브라우저로 확인한다고 사람에게 보고(네이버 키 발급 필요 여부 포함).
