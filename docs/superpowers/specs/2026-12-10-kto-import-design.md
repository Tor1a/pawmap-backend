# 한국관광공사 반려동물 동반여행 가져오기 (PR 3/3) 설계

## 의도
PR 2(한국문화정보원 가져오기)와 같은 구조로 한국관광공사 "반려동물 동반여행 서비스"(KorPetTourService2) 데이터를 가져와
`Place`와 KTO `PetPolicyEvidence`로 저장한다. 두 출처는 거의 겹치지 않아(약 118곳) 지도에 장소가 약 1.4배 늘어난다.
리뷰 기능(사용자 모으기) 전에 장소를 늘려 두려는 것이다.

## 목표 / 비목표 / 반목표
- 목표: 매일 가져오기, 이 출처의 근거가 하나도 없을 때 첫 기동에서 1회 가져오기, 갱신·제거, KCISA 장소와 병합, 가져온 뒤
  카카오 장소 연결 실행.
- 비목표: 이미지(저작권 Type3), 관리자 API, 기존 장소 속성 갱신(PR 2와 같이 근거만 바꾼다), API 변경(출처 `KTO`는 이미 명세에 있음).
- 반목표: 면세점(SH04)·보조견 전용 장소가 지도에 뜨는 것, 하루 호출 한도에 걸린 가져오기가 받은 것까지 버리는 것, 빈/잘린 응답으로
  대량 삭제되는 것.

## 데이터 사실 (2026-12-09~10 실측)
- 키: data.go.kr 공용 키 `DATA_GO_KR_SERVICE_KEY` (`.env/.env.local`). 공통 파라미터 `MobileOS=ETC&MobileApp=PawMap&_type=json`.
- 목록 `GET https://apis.data.go.kr/B551011/KorPetTourService2/areaBasedList2?numOfRows=1000&pageNo=N` → 전체 9,571곳(10페이지).
  필드: contentid, title, addr1, addr2, mapx(경도), mapy(위도), modifiedtime(yyyyMMddHHmmss), lclsSystm1/2/3, contenttypeid 등.
  `petTourSyncList2`는 같은 목록에 `showflag`(1=노출)가 더 붙는다.
- 상세 `detailPetTour2?contentId=` — **contentId 필수(한 번에 한 곳)**. 필드: acmpyTypeCd("전구역 동반가능"/"일부구역 동반가능"),
  acmpyPsblCpam(동반 가능 동물, 예 "전 견종 동반 가능", "5kg 이하 동반 가능(이동장 이용 필수)", "보조견 동반 입장 가능"),
  acmpyNeedMtr(필요 사항, 예 "목줄 착용,이동장(켄넬)사용"), etcAcmpyInfo(기타 안내), relaAcdntRiskMtr(대부분 acmpyPsblCpam과 같음),
  relaPosesFclty/relaFrnshPrdlst/relaRntlPrdlst/relaPurcPrdlst(부대시설·비치·대여·구매 품목).
- 개발 키 한도: **기능(오퍼레이션)별 하루 1,000회**. 운영 키는 관광공사 승인(1~3일) 필요.
- 분류(lclsSystm1): SH 쇼핑(SH04 면세점 8,590곳), EV 축제/공연/행사, C01 추천코스, AC 숙박, FD 음식, NA 자연관광, VE 문화관광,
  HS 역사관광, EX 체험관광, LS 레저스포츠. SH·EV·C01을 빼면 945곳. 실측에서 EV·C01은 0건, SH04를 뺀 SH는 36곳(시장·쇼핑몰 등).
- SH04 면세점은 백화점·아울렛 브랜드 매장·마트·약국이며 상세가 "전구역 동반가능"에 동반 정보가 비어 있어(표본 7건) 제외한다 (사람 결정 2026-12-10).
- 반려동물 종: 개만 나온다(고양이 언급 0건).

## 변환 규칙 (`place/infrastructure/kto`, 순수 단위 테스트)
1. **제외**: lclsSystm2 = SH04(면세점), lclsSystm1 = C01(추천코스: 한 지점 좌표가 없어 invalid로 세면 제거가 계속 막힌다). 상세의 동반 가능 동물(acmpyPsblCpam, 비었으면 relaAcdntRiskMtr)이 보조견·안내견만
   말하면 제외(예 "보조견 동반 입장 가능"; "전 견종"·"반려" 같은 일반 동반 표현이 함께 있으면 포함). acmpyTypeCd가 비었거나
   동반 불가를 뜻하면 제외.
2. **필수 값**: title·좌표·contentid가 없거나 좌표가 범위를 벗어나면 값 검증 실패(invalid)로 센다 → 사라진 근거 제거를 막는다(PR 2와 같음).
3. **카테고리**: FD05 → CAFE, 나머지 FD → RESTAURANT, AC → ACCOMMODATION, NA04 자연공원·VE03 도시공원 → PARK,
   VE06 공연시설·VE07 전시시설·HS02 역사유물 → CULTURE, 그 밖(NA·VE·HS·EX·LS·SH·EV) → TOURIST_SPOT.
4. **허용 반려동물**: DOG만. 고양이는 추정하지 않는다.
5. **동반 범위**: "전구역 동반가능" → ALL_AREAS, "일부구역 동반가능" → PARTIAL, 그 밖 → UNKNOWN.
6. **원문 보존**: sizeLimit ← acmpyPsblCpam, conditions ← acmpyNeedMtr와 etcAcmpyInfo를 이은 것, extraFee ← 없음. 앞뒤 공백만 정리.
7. **기준일**: verifiedOn ← modifiedtime의 날짜. sourceRecordId ← contentid. 주소 ← addr1(+addr2). petDedicated ← false.

## 호출 수 줄이기 (구현자 판단, 사람에게 공유함)
- 목록은 매번 전체를 받는다(10회).
- 상세는 **새 레코드이거나 목록의 수정일이 저장된 근거의 기준일보다 늦을 때만** 부른다. 바뀌지 않은 레코드는 "봤음"
  (seenRecordIds)에만 넣어 제거되지 않게 하고 근거는 그대로 둔다.
  → 출처가 저장된 기준일을 알아야 하므로 가져오기 서비스가 출처 레코드별 기준일(`PlaceRepository`)을 읽어 `fetch`에 넘긴다.
  KCISA는 이 값을 쓰지 않는다.
- 상세 호출이 한도 초과·실패로 끝까지 못 가면 더 부르지 않고, **그때까지 받은 레코드는 반영**하고 상세를 못 받은 레코드는
  "봤음"에 넣고 값 검증 실패(invalid)로 센다 → 이번 실행은 사라진 근거 제거를 하지 않는다. 다음 실행은 반영된 레코드의 기준일이
  저장돼 있어 남은 레코드만 이어서 부른다(한도보다 많아도 며칠에 걸쳐 채워진다).
- 목록 페이지 번호 불일치·레코드(contentid) 중복은 불완전한 목록으로 보고 작업을 실패시킨다.
- 목록 totalCount가 페이지마다 다르면 실패시키고, 상세 응답의 contentid가 요청과 다르면 그 레코드만 invalid로 센다.
- 상세가 '데이터 없음'(resultCode 03)이나 HTTP 404면 그 레코드만 invalid로 세고 다음 레코드를 계속 조회한다. 한도 초과·인증 오류 등은 상세 조회를 멈춘다.
- 첫 실행은 상세 약 980회로 한도 근처다. 같은 날 다시 돌려도 바뀐 것만 부른다.

## 실행 시점
- 스케줄: 매일 04:30 (Asia/Seoul), KCISA(월 04:00)와 겹치지 않게. 끝나면 카카오 장소 연결.
- 첫 기동: 출처마다 "이 출처의 근거가 하나도 없으면" 1회 가져온다(KCISA가 이미 있어도 KTO는 돈다). 끝나면 카카오 장소 연결.
- 설정: `pawmap.kto.service-key=${DATA_GO_KR_SERVICE_KEY:}`, `pawmap.kto.base-url`, `pawmap.kto.import.enabled`, `pawmap.kto.import.cron`.
  테스트(`build.gradle`)는 키를 빈 값으로 고정한다.

## 병합·제거
- PR 2의 가져오기 서비스·작업 기록·사라진 근거 제거(50% 안전장치)·`PlaceMatcher` 병합을 그대로 쓴다.
- 제거 기준 건수는 이번 목록에서 확인된 유효 레코드 수로 기록한다(증분 실행에서도 줄지 않게).
- 목록에서 사라졌거나(또는 제외 규칙에 걸리게 된) 레코드의 KTO 근거는 제거하고, 그 근거만 있던 장소는 삭제한다.

## 접근 방식
- (선택) 기존 `PetPlaceSource` 구현 추가: 가져오기 흐름을 재사용하고 출처별 차이는 infrastructure에 가둔다.
- (버림) KTO 전용 가져오기 서비스: 작업 기록·제거·병합을 중복 구현하게 된다.
- (버림) 매번 전체 상세 호출: 개발 키 한도에서 같은 날 재실행이 실패한다.

## 테스트
- 변환기 단위 테스트(제외·카테고리·범위·보조견·원문), 클라이언트 `MockRestServiceServer`(페이지, 오류 코드, 한도 초과),
  증분 판단 단위 테스트, 가져오기 통합 테스트(Testcontainers, 가짜 KTO 출처: KCISA 장소와 병합, 변경분만 상세, 상세 실패 시 받은 것만 반영하고 제거 안 함),
  기동 리스너·스케줄러 테스트.
- 실데이터: 로컬에서 실제 키로 전체 가져오기를 돌려 건수·병합·카카오 연결을 확인한다.
