-- Six 성격 values and 기타 '음주를 하지 않아요' (NOT_DRINK was dropped in V19 and is back by product decision).
-- Only adds values: rows that already reference a preference stay as they are.
INSERT IGNORE INTO preference (type, name)
VALUES ('PERSONALITY', 'ACTIVE'),
       ('PERSONALITY', 'HUMOROUS'),
       ('PERSONALITY', 'SERIOUS'),
       ('PERSONALITY', 'INDEPENDENT'),
       ('PERSONALITY', 'ORGANIZED'),
       ('PERSONALITY', 'SPONTANEOUS'),
       ('ETC', 'NOT_DRINK');
