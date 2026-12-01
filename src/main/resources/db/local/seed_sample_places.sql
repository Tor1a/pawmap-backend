-- 로컬(local 프로필) 전용 샘플 데이터. 서울시청(37.5665, 126.9780) 주변.
-- Flyway 마이그레이션이 아니다. 앱을 켤 때마다 실행되므로(application-local.properties) 반복 실행해도 안전해야 한다.
--
-- 허용 반려동물은 이번 실행에서 새로 삽입된 장소(RETURNING)에만 붙인다.
-- 이미 있는 장소는 id·이름이 샘플과 같더라도 건드리지 않는다.
-- 따라서 이미 들어간 샘플의 값을 이 파일에서 바꿔도 기존 로컬 DB에는 반영되지 않고, 지운 샘플은 다음 실행 때 다시 생긴다.
WITH inserted AS (
INSERT INTO place (id, name, category, address, latitude, longitude)
VALUES (1, '멍멍 카페 시청점', 'CAFE', '서울 중구 세종대로 110', 37.5670, 126.9785),
       (2, '냥이와 브런치', 'RESTAURANT', '서울 중구 명동길 14', 37.5636, 126.9850),
       (3, '덕수궁 돌담길 산책로', 'PARK', '서울 중구 정동길', 37.5658, 126.9752),
       (4, '서울숲', 'PARK', '서울 성동구 뚝섬로 273', 37.5444, 127.0374),
       (5, '펫프렌들리 호텔 광화문', 'ACCOMMODATION', '서울 종로구 새문안로 97', 37.5704, 126.9720),
       (6, '한강 반려견 놀이터', 'PARK', '서울 마포구 마포나루길 296', 37.5447, 126.9358),
       (7, '고양이 다락방', 'CAFE', '서울 마포구 와우산로 94', 37.5509, 126.9227),
       (8, '남산 펫 레스토랑', 'RESTAURANT', '서울 용산구 소월로 323', 37.5512, 126.9882)
ON CONFLICT (id) DO NOTHING
RETURNING id
)
INSERT INTO place_allowed_pet (place_id, pet_type)
SELECT inserted.id, seed.pet_type
FROM inserted
         JOIN (VALUES (1, 'DOG'),
                      (2, 'DOG'), (2, 'CAT'),
                      (3, 'DOG'),
                      (4, 'DOG'),
                      (5, 'DOG'), (5, 'CAT'),
                      (6, 'DOG'),
                      (7, 'CAT'),
                      (8, 'DOG')) AS seed (id, pet_type) ON seed.id = inserted.id;

-- 시퀀스가 최대 id보다 뒤에 있을 때만 앞으로 옮긴다. (뒤로 되돌리면 삭제된 장소의 id가 재사용된다)
SELECT setval(pg_get_serial_sequence('place', 'id'), max(id))
FROM place
HAVING max(id) > COALESCE(pg_sequence_last_value(pg_get_serial_sequence('place', 'id')::regclass), 0);
