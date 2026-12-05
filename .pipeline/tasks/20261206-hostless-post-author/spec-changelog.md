# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-06 | REQ-003 | `PostDetailConnectionIntegrationTest` fixture saves the HOST membership | The fixture built a party without a HOST row and asserted the writer as representative, which only the removed fallback produced; real parties always have the HOST row from creation | Claude Opus 5.5 |
