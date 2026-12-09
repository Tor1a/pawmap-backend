-- 장소와 카카오 장소의 연결 상태 (Place 의 kakaoLinkStatus, kakaoPlaceId, kakaoCheckedAt).
-- 기존 장소는 모두 아직 확인하지 않은 상태(UNCHECKED)로 시작한다. 가져오기 뒤 일괄 작업이 UNCHECKED 장소만 찾는다.

ALTER TABLE place
    -- 도메인 enum(KakaoLinkStatus)과 일치해야 한다
    ADD COLUMN kakao_link_status VARCHAR(20) NOT NULL DEFAULT 'UNCHECKED'
        CONSTRAINT ck_place_kakao_link_status CHECK (kakao_link_status IN ('UNCHECKED', 'LINKED', 'NOT_FOUND')),
    -- 도메인 값 객체(KakaoPlaceId)와 일치해야 한다: ASCII 숫자만
    ADD COLUMN kakao_place_id    VARCHAR(20)
        CONSTRAINT ck_place_kakao_place_id_digits CHECK (kakao_place_id ~ '^[0-9]+$'),
    -- 카카오에서 마지막으로 찾아본 시각
    ADD COLUMN kakao_checked_at  TIMESTAMPTZ,
    -- 카카오 장소 ID 는 연결했을 때(LINKED)만 있다
    ADD CONSTRAINT ck_place_kakao_place_id_linked
        CHECK ((kakao_link_status = 'LINKED') = (kakao_place_id IS NOT NULL)),
    -- 확인 시각은 찾아본 뒤(UNCHECKED 가 아닐 때)만 있다
    ADD CONSTRAINT ck_place_kakao_checked_at
        CHECK ((kakao_link_status = 'UNCHECKED') = (kakao_checked_at IS NULL));

-- 아직 확인하지 않은 장소를 id 순으로 읽는다. 확인을 마치면 인덱스에서 빠지므로 작게 유지된다.
CREATE INDEX idx_place_kakao_unchecked ON place (id) WHERE kakao_link_status = 'UNCHECKED';
