## How the unit is used

Post, plan and party creation accept an optional Idempotency-Key header. The service records (scope, user, key, created resource uuid, request hash) in the same transaction as the resource, and on a retry looks the row up by (scope, user id, key) and returns the stored resource uuid so the client gets the resource it created the first time. Production runs MySQL 8 with the schema from Flyway migrations; the migration for this table is shown below.

### common/idempotency/IdempotencyScope.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

enum class IdempotencyScope {
    CREATE_POST,
    CREATE_PLAN,
    CREATE_PARTY,
}
```

### src/main/resources/db/migration/V31__create_idempotency_key.sql

```sql
CREATE TABLE IF NOT EXISTS idempotency_key
(
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    scope           VARCHAR(30)  NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    resource_uuid   CHAR(36)     NOT NULL,
    request_hash    CHAR(64)     NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id         INT          NOT NULL,
    UNIQUE KEY uk_idempotency_scope_user_key (scope, user_id, idempotency_key)
);

ALTER TABLE idempotency_key
    ADD FOREIGN KEY (user_id) REFERENCES user (id);
```
