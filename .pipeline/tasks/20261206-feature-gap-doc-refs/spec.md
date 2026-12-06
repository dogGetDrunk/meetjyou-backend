# Spec

## 요구사항

### REQ-001 줄 번호 참조 빌드 검사

- 요구사항: `./gradlew build`(테스트 단계)가 상시 파일의 줄 번호 참조를 찾으면 실패한다
- 구현
  - 새 테스트 `src/test/java/com/dogGetDrunk/meetjyou/convention/LineReferenceConventionTest.kt` (Kotest `BehaviorSpec`, 기존 `ConventionTest`, `MigrationVersionTest` 와 같은 패키지와 형식, 작업 디렉터리 = 프로젝트 루트)
  - 검사 대상 목록: `git ls-files -z --cached --others --exclude-standard` (추적 파일과 아직 add 안 한 새 파일, `.gitignore` 대상 제외). git 실행 실패나 0이 아닌 종료 코드는 테스트 실패(빈 목록으로 조용히 통과 금지). 목록에 있지만 디스크에 없는 파일(작업 트리에서 지운 파일)은 건너뜀
  - 텍스트 판정: 바이트에 NUL(0x00)이 있으면 바이너리로 보고 건너뜀, 나머지는 UTF-8로 읽음
  - 제외 경로(시점 기록): `.pipeline/tasks/` 아래 전부, `docs/adr/` 아래 전부, `docs/agent-process/gap-log.md`. 그리고 이 테스트 파일 자신(검출 예시 문자열을 담음)
  - 검출 규칙(한 줄에 하나라도 맞으면 위반)
    - `FILE_EXTENSION_LINE`: `(?:\.(?:kt|kts|java|md|ya?ml|sql|py|sh|gradle|properties|xml|toml|json|conf|html|js|ts|txt)|\b(?:Dockerfile|Makefile)):\d+` — 범위 표기(`:180~`, `:12-20`)는 앞부분 `:숫자` 로 이미 맞음
    - `KOREAN_LINE_ORDINAL`: `\d+\s*번째\s*줄`
    - `GITHUB_LINE_ANCHOR`: `#L\d+`
  - 파일명 없는 `` `:숫자` `` 는 잡지 않음: 백틱 안 단독 포트(`` `:8080` ``)와 구분할 수 없음(C-r1-02, 사람 결정). intent 성공 기준 "네 모양" 중 이 모양은 미충족으로 result.md에 기록
  - 확장자를 목록으로 한정하는 이유: `db.example:3306` 같은 도메인 포트가 "점 + 글자 + `:숫자`" 모양이라, 임의 확장자를 허용하면 걸림
  - 실패 메시지: 위반 전부를 `경로:줄번호: 줄 내용` 으로 나열하고, 앞에 "줄 번호 대신 경로와 심볼 이름(함수, 클래스, 상수)으로 가리킬 것, 시점 기록은 제외 경로에" 안내. Kotest 컬렉션 매처는 긴 목록을 잘라 출력하므로 `fail(message)` 로 직접 구성
  - 줄 단위 예외 장치 없음
  - 실행 환경(C-r1-03): 테스트는 CI `ci.yml` 의 `./gradlew build dockerTest`(actions/checkout, git 있음)와 로컬 작업 트리에서만 돈다. `deploy.yml` 의 Docker 빌드는 `./gradlew clean bootJar` 만 실행(테스트 없음). 그래서 git 실패는 실패로 처리
  - 측정(C-r1-01, 2026-12-06): 검사 대상 843개 파일에 위 규칙을 돌린 결과 위반은 `docs/spec/feature-gap.md` 17줄뿐, 그 밖 0건(`docs/superpowers/plans/`, `docs/agent-process/README.md` 포함). 구현 때 테스트 실패 메시지로 다시 확인하고, 다른 파일이 나오면 구현 전에 사람 게이트
- 수용 기준
  - AT-001: 수정 전 `docs/spec/feature-gap.md` 로 실행하면 실패하고 위반 17줄이 모두 메시지에 나옴, 수정 후 전체 레포에서 통과
  - AT-002: 검출 예시가 모두 위반으로 판정됨 — `PartyService.kt:243`, `party/PartyService.kt:180~`, `Foo.kt:12-20`, `README.md:3`, `application.yml:10`, `V1__init.sql:5`, `deploy.sh:7`, `Dockerfile:12`, `파일:37번째 줄`, `https://github.com/o/r/blob/main/a/B.kt#L12`
  - AT-003: 오탐 예시가 모두 통과로 판정됨 — `04:30`, `2026-12-06T10:00:00Z`, `"+09:00"`, `http://localhost:8080`, `jdbc:mysql://db.example:3306/app`, `"80:80"`, `mysql:8.0`, `amazoncorretto:21.0.12`, `"io.mockk:mockk:1.13.12"`, `{"lat":37.5,"idx":3}`, `${JWT_ROTATION_OVERLAP_SECONDS:30}`, `1:1`, `1,000행`, `놓친 층: L1`, `argv[1:]`, `accept-version:1.2`, `` 포트 `:8080` ``
  - AT-004: 제외 판정 — `.pipeline/tasks/x/spec.md`, `docs/adr/0002-a.md`, `docs/agent-process/gap-log.md` 는 제외, `.pipeline/project.yaml`, `docs/spec/feature-gap.md`, `docs/agent-process/README.md`, `CLAUDE.md` 는 검사 대상
- 수용 테스트 ID: AT-001, AT-002, AT-003, AT-004
- 테스트(기존 테스트와 방법): 새 테스트. 기존 `ConventionTest` 는 Konsist로 프로덕션 Kotlin 코드만 읽어 문서, 설정, 테스트 코드를 볼 수 없고, 다른 기존 테스트에도 레포 파일 전체를 읽는 검사가 없음. 같은 파일 안에 실제 레포 검사(AT-001)와 규칙 단위 검사(AT-002~004)를 둠. AT-001의 "수정 전 실패"는 문서 수정 전 커밋에서 실행한 출력으로 확인하고 `result.md` 에 기록(빨강 확인)

### REQ-002 기능 격차 문서 갱신

- 요구사항: intent "포함 범위"의 `docs/spec/feature-gap.md` 항목 전부
- 참조 교체 규칙: `경로` 와 심볼 이름(예: `post/view/PostViewService.kt` 의 `incrementIfEligible`). 줄 위치를 뜻하던 "180~" 같은 범위는 해당 함수 이름(`applyJoinRequestState` 의 상태 분기)으로
- 기준 커밋: 작업 시점 `origin/main` 의 짧은 해시
- 수용 기준
  - AT-001 통과(줄 번호 0)
  - AT-005: 문서의 백틱 경로가 모두 존재하고(`docs/` 로 시작하면 레포 루트 기준, 나머지는 `src/main/java/com/dogGetDrunk/meetjyou/` 기준, C-r1-05), 각 참조에 붙인 심볼이 그 파일에 존재함 — 구현 뒤와 PR 직전(`origin/main` 반영 뒤) 일회성 셸 확인 출력을 `result.md` 에 기록
  - intent의 대조 결과 6항목 반영, 회원 탈퇴 항목이 1장에서 빠지고 부록 A에 있음 (diff 검토)
- 수용 테스트 ID: AT-001, AT-005
- 테스트: 문서 서술의 사실 대조는 자동 테스트로 판정할 수 없어(서술의 의미 대조) 새 테스트 없음. 참조 존재는 AT-005 셸 확인, 줄 번호는 AT-001

### REQ-003 탈퇴 정리 서비스 클래스 주석

- 요구사항: `user/WithdrawnUserPurgeService.kt` 의 클래스 KDoc이 지우는 대상과 이유, 남기는 대상과 이유를 담음
  - 지움: 소셜 계정(같은 소셜 계정으로 새로 가입할 수 있게), 선호 정보와 알림 설정, 멱등 키(계정이 없어지면 쓸모없는 사용자별 데이터), 세션(refresh/push token), 남은 파티 참여 기록(거절, 탈퇴, 강퇴 행), 파티와 모집글에 연결 안 된 계획서와 마커(본인만 쓰던 활동 기록), 마지막에 사용자 행 익명화. 프로필 이미지는 스케줄러가 트랜잭션 전에 지움
  - 남김: 사용자 행(모집글, 파티, 채팅이 FK로 가리킴, 익명화만), 약관 동의(동의 증거), 모집글 조회 기록(서비스 이용 기록), 파티나 모집글에 연결된 계획서(팀 결정 대기)
- 수용 기준: 이 파일의 diff가 클래스 KDoc 줄 안에만 있음(`git diff` 로 확인), 주석이 위 대상을 모두 언급. 주석은 영어(프로젝트 규칙)
- 수용 테스트 ID: 없음(주석 전용)
- 테스트: 주석 변경이라 테스트 없음, diff 검토

### REQ-004 CLAUDE.md 빌드 강제 목록

- 요구사항: `CLAUDE.md` 의 "Enforced in `./gradlew build`" 줄에 `LineReferenceConventionTest`(상시 파일의 줄 번호 참조, 제외 = 태스크 폴더, ADR, gap-log)를 추가
- 수용 기준: diff 검토
- 테스트: 없음(문서)

## 확정 인터페이스

### API 시그니처·DTO

- 없음(API 변경 없음)

### DB 스키마

- 없음

## 마일스톤

1. REQ-001 테스트 추가 → 문서 수정 전 상태에서 실행해 실패(17줄) 확인, 커밋
2. REQ-002 문서 갱신 → AT-001 통과, AT-005 확인
3. REQ-003, REQ-004
4. `fetch-base` 반영, gate, 구현 뒤 검증
5. PR 직전(C-r1-04): `<작성 기준 커밋>..<반영한 base>` 에서 문서가 가리키는 파일과 `user/WithdrawnUserPurgeService.kt`, `user/WithdrawnUserActivityPurger.kt` 를 바꾼 커밋을 `git log --oneline -- <파일들>` 로 나열, 서술과 KDoc 재대조, AT-005 재실행, 결과를 result.md에. 머리말 기준 커밋은 마지막으로 반영한 base의 짧은 해시
