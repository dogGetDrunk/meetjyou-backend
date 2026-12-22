-- 식사습관 '기타' and 기타 '비흡연자' (NOT_SMOKE was dropped in V19 and is back by product decision).
-- Only adds values: rows that already reference a preference stay as they are.
INSERT IGNORE INTO preference (type, name)
VALUES ('DIET', 'OTHER'),
       ('ETC', 'NOT_SMOKE');
