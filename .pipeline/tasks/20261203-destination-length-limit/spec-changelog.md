# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | 변경 파일 | `Party.destination`, `Plan.destination` 의 `@Column(length = NAME_MAX_LENGTH)` 추가 철회 | `Plan` 생성자는 detekt `LongParameterList` 기존 발견(baseline 고정)이고 baseline ID가 생성자 원문이라 어노테이션 추가가 새 발견으로 잡힘. baseline 항목 수정(고정 baseline 손대기)과 생성자 재구성(범위 이탈) 대신 철회. 이 추가는 H2 스키마 정렬용 덤이었고 intent 성공 기준과 AT-001(요청 검증으로 400)은 영향 없음 | Claude Opus 5.5 |
