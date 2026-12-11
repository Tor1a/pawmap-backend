-- 회원 제보 장소와 신고 숨김. 도메인 enum(PlaceStatus, PetDataSource)과 일치해야 한다.

-- 신고가 쌓여 숨긴 장소는 HIDDEN
ALTER TABLE place
    DROP CONSTRAINT ck_place_status,
    ADD CONSTRAINT ck_place_status CHECK (status IN ('ACTIVE', 'RETIRED', 'HIDDEN'));

-- 제보한 회원 ID. 공공데이터로 생긴 장소는 NULL
ALTER TABLE place
    ADD COLUMN submitted_by BIGINT
        CONSTRAINT ck_place_submitted_by_positive CHECK (submitted_by > 0);

-- 회원 제보 근거 출처 USER (가져오기 출처가 아니므로 import_job 은 그대로)
ALTER TABLE place_pet_evidence
    DROP CONSTRAINT ck_place_pet_evidence_source,
    ADD CONSTRAINT ck_place_pet_evidence_source CHECK (source IN ('KTO', 'KCISA', 'MFDS', 'USER'));
