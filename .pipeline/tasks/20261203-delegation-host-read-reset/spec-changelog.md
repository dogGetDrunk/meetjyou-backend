# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | REQ-001, REQ-002 | `UserParty.markHostUnread()` 추가 대신 `PartyExitProcessor` 에서 `hostRead = false` 직접 설정 | `UserParty` 가 detekt `TooManyFunctions` 상한(11)에 걸림. baseline 추가는 규칙상 금지, 기존 `markHostRead` 시그니처 변경은 범위 밖 호출처까지 건드림 | 태스크 세션 |
