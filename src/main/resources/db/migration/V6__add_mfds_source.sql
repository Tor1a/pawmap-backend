-- 출처에 식품의약품안전처(MFDS)를 추가한다. 출처 CHECK 제약을 다시 만든다.
-- (V5 는 이 브랜치에 없다. Flyway 는 번호 공백을 허용한다.)

ALTER TABLE place_pet_evidence
    DROP CONSTRAINT ck_place_pet_evidence_source,
    -- 도메인 enum(PetDataSource)과 일치해야 한다
    ADD CONSTRAINT ck_place_pet_evidence_source CHECK (source IN ('KTO', 'KCISA', 'MFDS'));

ALTER TABLE import_job
    DROP CONSTRAINT ck_import_job_source,
    -- 도메인 enum(PetDataSource)과 일치해야 한다
    ADD CONSTRAINT ck_import_job_source CHECK (source IN ('KTO', 'KCISA', 'MFDS'));
