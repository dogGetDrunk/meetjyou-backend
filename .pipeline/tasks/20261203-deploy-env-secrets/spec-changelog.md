# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | REQ-003 | `build.gradle.kts` 의 모든 `Test` task 입력에 `deploy.yml`, `write-dotenv.sh` 선언 추가 | mutation 확인 중 스크립트만 바꾸면 `dockerTest` 가 UP-TO-DATE로 건너뛰는 것 발견(런타임에 읽는 파일이라 Gradle이 모름). 그대로 두면 로컬과 build cache에서 낡은 통과가 남음 | claude-opus-5-5 |
