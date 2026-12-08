# 지명 검색(자동완성) 설계

- 작성일: 2026-12-07 (승인: 2026-12-07)
- 범위: pawmap-backend (새 컨텍스트 `geocoding`), pawmap-frontend (검색창)

## 의도와 이유

지금은 지도 중심 기준 반경 검색(`GET /api/places`)만 있어서, 내 주변이 아닌 지역은 지도를 직접 끌어서 옮겨야 볼 수 있다.
사용자가 "명동"처럼 지명을 입력하면 비슷한 후보가 자동완성으로 뜨고, 하나를 고르면 그곳 주변의 반려동물 동반 장소(식당 등)를 바로 보여주고 싶다.

## 목표 / 비목표 / 실패 조건

- 목표
  - 검색창에 동네·지명·랜드마크·역 이름을 입력하면 후보가 최대 10개 뜬다.
  - 후보를 고르면 지도가 그 좌표로 이동하고, 기존 반경 검색으로 주변 동반 장소가 목록·마커에 나온다. 반려동물 종류 필터는 그대로 적용된다.
- 비목표 (이번에 하지 않음)
  - 우리 동반 장소 이름으로 검색 (예: "스타벅스 명동점" → 우리 DB 장소로 바로 이동)
  - 최근 검색어, 카테고리(식당 등) 필터
  - 서버 쪽 캐시·IP별 rate limit (구현자 판단: 카카오 일일 무료 한도에 비해 현재 트래픽이 작고, 프론트 디바운스·react-query 캐시로 충분. 트래픽이 생기면 따로 한다)
- 실패 조건
  - 카카오 키가 브라우저에 노출됨
  - 테스트가 실제 카카오 API를 호출함
  - 기존 `/api/places` 계약이 깨짐

## 접근 방식

| 방식 | 내용 | 장단점 |
|---|---|---|
| A. 프론트에서 카카오맵 SDK `services.keywordSearch` | 백엔드 변경 없음 | 가장 빠름. 외부 검색이 프론트에 직접 붙고, 공급자 교체가 프론트 일이 됨 |
| **B. 백엔드가 카카오 로컬 REST API를 대신 호출 (선택)** | `geocoding` 컨텍스트 + `GET /api/locations/search` | REST 키를 서버에만 둠, 공급자 교체가 백엔드 한 곳에서 끝남, API 계약이 명세에 남음. 작업량이 큼 |
| C. 우리 DB 주소·이름 검색 | pg_trgm 등 | DB에 동반 장소만 있어 "명동"이라는 지역 자체를 좌표로 바꾸기 어려움 → 지명 자동완성 용도로 부적합해 제외 |

사람이 B를 골랐다. 컨텍스트는 `place` 안에 넣지 않고 새 컨텍스트 `com.pawmap.geocoding`으로 분리한다 (사람 결정). "외부 지명 후보"는 "우리 동반 장소"와 다른 개념이고 함께 바뀌지 않기 때문이다.

## 선행 작업

카카오 REST 키를 `.env/.env.local`에서 읽어야 하므로, `Tor1a/env-file-import` 브랜치(`.env/.env.<프로필>` 자동 import)를 먼저 develop에 넣는다.
이 작업은 별도 브랜치·별도 작업이며 이 설계의 구현 계획에는 포함하지 않는다. 프로필이 없거나 local이면 `.env/.env.local`, dev·prod는 각 파일을 Spring의 실제 활성 프로필 기준으로 import한다.

## API (openapi.yaml에 먼저 추가, 깨지지 않는 변경)

```
GET /api/locations/search?q={검색어}
200: [ { kind, name, address?, lat, lng } ]   # 최대 10개. 결과 없으면 []
400: q 누락, 앞뒤 공백 제거 후 0자 또는 50자 초과 (ProblemDetail)
502: 카카오 주소·키워드 검색이 둘 다 실패 (ProblemDetail, 카카오 원문·키는 메시지에 넣지 않음)
503: 서버에 카카오 키가 설정되지 않음 (ProblemDetail)
```

- `LocationCandidate` 스키마
  - `kind`: `REGION`(행정구역·주소, 카카오 주소 검색) | `PLACE`(장소·역·명소, 카카오 키워드 검색). 필수. 프론트가 아이콘·문구를 다르게 보여줄 수 있게 둔다 (구현자 판단).
  - `name`: 필수. REGION은 주소 전체(`address_name`, 예: "서울 중구 명동"), PLACE는 `place_name`.
  - `address`: 선택. PLACE만 — 도로명 주소 우선, 없으면 지번 주소, 둘 다 없으면 생략. REGION은 name이 곧 주소라 생략.
  - `lat`, `lng`: 필수.

### 두 검색 합치기 (사람 결정: 둘 다 호출해서 합친다)

- 카카오 주소 검색(`/v2/local/search/address.json`)과 키워드 검색(`/v2/local/search/keyword.json`)을 둘 다 부른다.
- 순서: 주소 결과(REGION) 먼저, 그 뒤 키워드 결과(PLACE). 각 결과 안에서는 카카오가 준 순서를 유지한다.
- 중복 제거: kind와 무관하게 이름이 같고 좌표가 소수 4자리(약 10m)까지 같으면 먼저 나온 것만 남긴다 (구현자 판단).
- 합친 뒤 최대 10개로 자른다. 주소 검색은 size=5로 요청해 키워드 자리를 최소 5개 남긴다 (구현자 판단).
- 부분 실패: 한쪽만 실패하면 남은 쪽 결과로 200을 주고 실패는 WARN 로그로 남긴다 (키·카카오 원문 제외). 둘 다 실패하면 502.
- 호출은 순차로 한다 (구현자 판단: 단순함 우선, 각 호출 read 타임아웃 3초라 최악 약 6초. 느리면 이후 병렬화).

## 백엔드 설계 (`com.pawmap.geocoding`)

```
geocoding/
├── domain/
│   ├── SearchKeyword        # record. 생성 시 strip, 1~50자 검증 → 위반 시 도메인 예외
│   ├── Coordinates          # record(lat, lng). 범위 검증 (-90~90, -180~180)
│   ├── CandidateKind        # enum REGION, PLACE
│   ├── LocationCandidate    # record(kind, name, address?, Coordinates). name 공백 불가, REGION이면 address 없음
│   └── LocationCandidates   # 합치기 규칙(순서·중복 제거·최대 개수)을 가진 도메인 객체: merge(regions, places, limit)
├── application/
│   ├── LocationSearcher            # 포트: isAvailable(); searchRegions(SearchKeyword, int size); searchPlaces(SearchKeyword, int size)
│   ├── SearchLocationsService      # 키 미설정 → Unavailable 예외. 두 검색을 각각 호출하고 실패를 잡아 둔 뒤,
│   │                               # 둘 다 실패면 Failed 예외, 아니면 LocationCandidates.merge → Result 변환
│   ├── LocationCandidateResult     # record(kind, name, address, lat, lng)
│   └── LocationSearchUnavailableException / LocationSearchFailedException
├── infrastructure/kakao/
│   ├── KakaoLocalProperties        # @ConfigurationProperties(pawmap.kakao.*): restApiKey, baseUrl
│   ├── KakaoLocalConfiguration     # RestClient 생성, connect 2s / read 3s 타임아웃
│   ├── KakaoLocalLocationSearcher  # LocationSearcher 구현. address.json?query=..&size=5 / keyword.json?query=..&size=10
│   ├── KakaoAddressResponse        # documents[].address_name, x(lng), y(lat)
│   └── KakaoKeywordResponse        # documents[].place_name, road_address_name, address_name, x(lng), y(lat)
└── presentation/
    ├── LocationController          # GET /api/locations/search
    └── LocationCandidateResponse   # record(kind, name, address, lat, lng)
```

- 합치기 규칙은 비즈니스 규칙이므로 애플리케이션 서비스가 아니라 도메인(`LocationCandidates`)에 둔다. 애플리케이션 서비스는 호출·실패 수집·변환만 한다.
- 포트(`LocationSearcher`)를 `application`에 두는 것은 기존 `place.application.PetPlaceSource` 선례를 따른 것이다 (구현자 판단). `domain`은 Spring·HTTP를 모른다.
- 이 컨텍스트에는 애그리거트·Repository·DB 테이블이 없다. 외부 조회 전용이다.
- 다른 컨텍스트(`place`)의 `Location` 등은 import하지 않고 `Coordinates`를 따로 둔다 (컨텍스트 간 domain import 금지 규칙).
- 카카오 응답 매핑: `x`→lng, `y`→lat (문자열 → double). 좌표가 비었거나 파싱·범위 검증에 실패한 문서는 건너뛴다.
- 인증: `Authorization: KakaoAK {restApiKey}` 헤더. 로그·예외 메시지에 키를 넣지 않는다.
- 설정 (application.properties)
  ```
  pawmap.kakao.rest-api-key=${KAKAO_REST_API_KEY:}
  pawmap.kakao.base-url=https://dapi.kakao.com
  ```
  - `.env.example`에 `KAKAO_REST_API_KEY=` 추가.
  - `build.gradle` test 태스크에 `systemProperty 'pawmap.kakao.rest-api-key', ''` 추가 (테스트가 실제 API를 부르지 않게).
- 오류 → HTTP 매핑: `GlobalExceptionHandler`(common)에 직접 넣지 않고 `geocoding.presentation`의 `@RestControllerAdvice(assignableTypes = LocationController.class)`로 둔다 (common에 컨텍스트 개념을 넣지 않음). 400은 Bean Validation(`@NotBlank`, `@Size`)과 `SearchKeyword` 검증 예외 둘 다 400 ProblemDetail로.

## 프론트엔드 설계 (pawmap-frontend)

```
┌─────────────────────────────────┐
│ 🔍 명동|                         │
├─────────────────────────────────┤
│ 📍 서울 중구 명동                 │  ← REGION
│ 명동역 4호선    서울 중구 충무로   │  ← PLACE
│ 명동성당        서울 중구 명동길74 │
└─────────────────────────────────┘
[ 지도 ]          [ 장소 목록 ]
```

- 백엔드 머지 후 `npm run gen:api`로 생성된 훅 사용.
- 검색창 + 후보 드롭다운 (컴포넌트 이름·위치는 프론트 구조에 맞춰 구현자 판단).
  - 입력 후 300ms 디바운스, 공백 제거 후 1자 이상일 때만 호출. 같은 검색어는 react-query 캐시 사용.
  - 키보드: ↑/↓ 이동, Enter 선택, Esc 닫기. 결과 없음·오류(502/503) 안내 문구.
  - 선택 시 `useMapStore.setCenter(후보 좌표)` + `markExplored()`. 지도 `center`가 바뀌면 기존 `usePlaces`가 반경 3km로 다시 조회.
- MSW 목업 핸들러에 `/api/locations/search` 추가 (`VITE_USE_MOCK=true`에서도 동작).

## 테스트

- 백엔드
  - domain 단위: `SearchKeyword`(공백·길이 경계), `Coordinates`(범위), `LocationCandidate`, `LocationCandidates.merge`(순서, 중복 제거, 10개 자르기, 한쪽 빈 목록).
  - application 단위 (가짜 `LocationSearcher`): 키 미설정 → Unavailable, 한쪽 실패 → 남은 쪽 결과, 둘 다 실패 → Failed, 정상 → Result 변환.
  - infrastructure: `MockRestServiceServer`로 두 API 각각의 요청(경로·query·size·헤더)과 응답 매핑, 좌표 누락 문서 건너뛰기, 4xx/5xx·타임아웃 → 예외, 메시지에 키가 없음. (KCISA 테스트 방식과 동일)
  - presentation: `@WebMvcTest`로 200/400/502/503 응답 형식.
- 프론트: 디바운스·키보드 선택·선택 시 store 갱신을 vitest로, API는 MSW.

## 구현자에게 맡긴 것

- 도메인 예외 클래스 이름과 위치, 프론트 컴포넌트 이름·CSS 배치.
- 요청 개수(주소 5, 키워드 10, 합쳐서 최대 10)는 고정 — 요청 파라미터로 열지 않는다.
- 프론트에서 REGION/PLACE 후보를 어떻게 구분해 보여줄지 (아이콘·문구).

## 작업 순서

1. `Tor1a/env-file-import` 리뷰 반영·머지 (사람이 머지).
2. 백엔드 브랜치: openapi.yaml → geocoding 컨텍스트 → 테스트 → Codex 리뷰.
3. 프론트 브랜치: gen:api → 검색창 → 테스트.
