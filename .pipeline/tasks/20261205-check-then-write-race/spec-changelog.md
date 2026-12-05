# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-05 | REQ-001 | AC-1a test seeds a chat room and asserts chat room and HOST membership survive a rejected delete | C-r1-04 | claude-opus-5-5 |
| 2026-12-05 | REQ-005 | AC-5a test setup fixed: no test-managed transaction, writer paused before commit on its own thread, /check on another thread | C-r1-01 | claude-opus-5-5 |
| 2026-12-05 | REQ-006 | AC-6 test moved to MySQL dockerTest; AC-6b per-batch commit checked by annotation test | C-r1-02, C-r1-03 | claude-opus-5-5 |
| 2026-12-05 | REQ-005 | AC-5b `AppVersionCacheStaleTest` changed, not as it is: its write stub moves to `findForUpdateByVersionAndPlatform` | setForceUpdate now reads through the lock query; scenario and assertions unchanged | claude-opus-5-5 |
| 2026-12-05 | REQ-001, REQ-002 | AC-1a/AC-2a test: writer list became an enum of four writers; seed adds a chat room | One parametrized block covers edits and both deletes with the same assertions | claude-opus-5-5 |
