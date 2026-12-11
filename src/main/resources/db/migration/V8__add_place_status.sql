-- 장소 은퇴 상태 (Place 의 status). 공공데이터에서 빠진 장소는 지우지 않고 RETIRED 로 둔다.
-- 기존 장소는 모두 ACTIVE 로 시작한다. 도메인 enum(PlaceStatus)과 일치해야 한다.
ALTER TABLE place
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'
        CONSTRAINT ck_place_status CHECK (status IN ('ACTIVE', 'RETIRED'));

-- 가져오기가 장소를 지우지 않고 은퇴시키므로 건수 이름도 바꾼다.
ALTER TABLE import_job RENAME COLUMN places_deleted TO places_retired;
ALTER TABLE import_job RENAME CONSTRAINT ck_import_job_places_deleted TO ck_import_job_places_retired;
