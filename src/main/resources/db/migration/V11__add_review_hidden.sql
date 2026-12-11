-- 신고가 쌓여 숨긴 리뷰 (Review 의 hidden). 숨긴 리뷰는 장소 리뷰 목록·요약에서 빠진다.
ALTER TABLE review
    ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT false;
