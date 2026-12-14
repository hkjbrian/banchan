-- 로컬 개발·테스트용 샘플 가게. 실제 가게 정보가 아니다.
-- 몇 번을 돌려도 가게는 slug 기준으로 1개, 반찬은 가게에 하나도 없을 때만 넣는다.
-- 사장님이 나중에 반찬을 고쳤더라도 다시 돌려서 덮어쓰지 않는다.

INSERT INTO store (name, slug, phone, open_time, close_time, business_days, created_at, updated_at)
VALUES ('샘플반찬', 'sample-banchan', '02-000-0000', '09:00:00', '20:00:00', 'MON,TUE,WED,THU,FRI', NOW(6), NOW(6))
ON DUPLICATE KEY UPDATE slug = slug;

INSERT INTO menu_item (store_id, name, price, category, display_order, active, created_at, updated_at)
SELECT s.id, v.name, v.price, v.category, v.display_order, TRUE, NOW(6), NOW(6)
FROM store s
JOIN (VALUES
        ROW('소불고기', 12000, 'TODAY_SPECIAL', 1),
        ROW('계란말이', 5000, 'TODAY_SPECIAL', 2),
        ROW('미역국', 7000, 'SOUP', 1),
        ROW('된장찌개', 7000, 'SOUP', 2),
        ROW('잡채', 6000, 'MAIN', 1),
        ROW('닭볶음탕', 15000, 'MAIN', 2),
        ROW('고등어구이', 9000, 'FISH', 1),
        ROW('갈치조림', 12000, 'FISH', 2),
        ROW('시금치나물', 4000, 'NAMUL', 1),
        ROW('콩나물무침', 3000, 'NAMUL', 2),
        ROW('감자볶음', 4000, 'STIR_FRIED', 1),
        ROW('어묵볶음', 4000, 'STIR_FRIED', 2),
        ROW('멸치볶음', 4000, 'DRIED', 1),
        ROW('콩자반', 4000, 'DRIED', 2),
        ROW('깻잎장아찌', 4000, 'PICKLED', 1),
        ROW('무말랭이', 4000, 'PICKLED', 2),
        ROW('돈까스', 5000, 'FRIED', 1),
        ROW('새우튀김', 10000, 'FRIED', 2)
) AS v (name, price, category, display_order)
WHERE s.slug = 'sample-banchan'
  AND NOT EXISTS (SELECT 1 FROM menu_item m WHERE m.store_id = s.id);
