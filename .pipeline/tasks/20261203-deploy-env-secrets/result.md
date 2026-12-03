# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 배포 `.env` 의 비밀값이 원격 셸과 Docker Compose 두 단계에서 해석되던 결함 수정(#303)
- 이제 `$`, backtick, `\`, `"`, `'`, ` #`, 여러 줄 값도 GitHub Secrets에 등록한 그대로 컨테이너 환경변수에 도착함
- 애플 `.p8` 키를 한 줄로 펴지 않고 원본 그대로 등록 가능

## 변경 내용

- `.github/scripts/write-dotenv.sh` 신규: `DOTENV_*` 환경변수를 `NAME="값"` 으로 기록, compose 큰따옴표 규칙으로 인코딩(`\` → `\\`, `"` → `\"`, `$` → `$$`, 줄바꿈 → `\n`), `umask 077`
- `.github/workflows/deploy.yml`
  - ".env 업로드"(원격 heredoc) → 러너에서 ".env 생성" + `scp-action` 업로드 + `if: always()` 러너 `.env` 삭제
  - 비밀값 41개를 `DOTENV_<NAME>: ${{ secrets.<NAME> }}` 로 이동, `COMPOSE_PROJECT_NAME`, `IMAGE_TAG` 포함. 이전 heredoc과 변수 이름 집합 동일(diff로 대조)
  - `DOCKER_USERNAME`(이미지 빌드), `DISCORD_WEBHOOK_URL`(실패 알림)도 step `env` 로
  - `on.push.paths` 에 스크립트 추가, ".env 생성"이 이미지 빌드 뒤여야 하는 이유 주석(builder 단계 `COPY . .`)
- `build.gradle.kts`: 모든 `Test` task 입력에 `deploy.yml`, `write-dotenv.sh` 선언. 런타임에 읽는 파일이라 선언 없이는 두 파일만 바꿨을 때 테스트가 UP-TO-DATE로 건너뜀(구현 중 mutation 확인에서 발견)
- 테스트
  - `WriteDotenvDockerTest`(dockerTest): 스크립트로 쓴 `.env` 를 `docker compose config --format json` 으로 읽어 원래 값과 비교. 특수문자 11종 + 생성한 여러 줄 PKCS8 EC 키, 그 키가 `AppleClientSecretFactory.parsePrivateKey` 로 읽히는지까지 확인. Docker CLI만 필요(데몬 불필요)
  - `DeployWorkflowSecretsTest`(test): `deploy.yml` 모든 step의 `run`, `with.script` 에 `${{ secrets.` 가 없는지
- 테스트 수(base와 비교, 없으면 0): 추가 4, 고침 0, 합침 0, 삭제 0 (Kotest leaf 기준, 두 클래스 각 2개)

## 비평 결정

- S 태스크, 비평 생략

## 구현 후 검증

- S 태스크, 검증 생략
- 대신 수행한 확인
  - RED: `DeployWorkflowSecretsTest` 가 변경 전 `deploy.yml` 에서 실패
  - mutation: 스크립트를 이슈 제안 방식(따옴표 없는 `printf '%s=%s\n'`)으로 바꾸면 `WriteDotenvDockerTest` 실패, 원복 후 통과
  - `actionlint`(내장 shellcheck 포함) 통과

## gate 근거

- base 머지 후 최종: run `20261203T135531Z-cca7f676`, 2026-12-03T13:55:31Z, 4.3초, 커밋 `50b790fcd9d997546ffbc9437a9b662405010c6a`, tests passed, exit 0. base `879f86f` 머지. 직전 base `ca038cd` 머지 후 run `20261203T135300Z-2731dcd5`(커밋 `eb03f16`, 140.4초)에서 테스트 실행 통과, 이후 base 변경은 `.claude/rules/auth.md` 와 다른 태스크 문서뿐이라 Gradle 입력 불변(13 up-to-date)
- base 머지 전: run `20261203T134102Z-d1930369`, 2026-12-03T13:41:02Z, 118.8초, 커밋 `6be535fba103410006cdded33bcb7a84119cace6`, tests passed, exit 0 (재사용 아님)
- 직전 run `20261203T133830Z-01c689fd`(커밋 `fd3af77`)도 통과, `test` 1072개 중 skip 0, 실패 0
- `./gradlew dockerTest --tests 'com.dogGetDrunk.meetjyou.deploy.WriteDotenvDockerTest'` 최종 커밋에서 통과. gate는 `dockerTest` 를 돌리지 않음, CI `./gradlew build dockerTest` 가 돌림

## 핵심 결정과 기각한 대안

- 근본 원인: 비밀값이 데이터가 아니라 스크립트 텍스트로 들어가고, `.env` 값 형식(compose 따옴표 규칙)도 정하지 않아 셸과 compose에서 두 번 해석됨
- 러너에서 `.env` 를 만들어 업로드, 원격 셸은 내용에 손대지 않음
  - 기각: 이슈 제안 `printf '%s\n'` 만. compose가 따옴표 없는 값의 `$VAR` 를 보간하고 ` #...` 를 잘라냄(로컬 compose v5.6.1로 확인: `p$ss` → `p`, `a #b` → `a`)
  - 기각: `ssh-action` 의 `envs:`. `@master` 외부 액션의 escape 구현에 기대야 해서 레포에서 검증 불가
  - 기각: 작은따옴표 감싸기. compose 작은따옴표 안에는 `'` 를 넣을 방법이 없음(파싱 실패 확인)
- 이름 목록은 `DOTENV_` 접두사로 워크플로 `env:` 한 곳에만 둠. 기각: 스크립트 인자로 이름 나열. 두 목록이 어긋나면 값이 조용히 빠짐
- 테스트 oracle = 실제 compose 파서. 기각: 스크립트 출력 텍스트 골든 비교. 우리 가정을 우리 가정으로 검사하게 됨
- 보안 측면은 약함(Secrets 등록 권한자는 이미 워크플로를 고칠 수 있음). 이 변경의 실제 가치는 특수문자 비밀번호 하나로 새 버전과 롤백이 함께 죽는 전체 중단 방지

## 남은 후속 작업

- 사람이 할 일
  - 운영 배포(사람 수행). 배포 후 앱 기동과 헬스체크 정상인지 확인
  - 확인 완료: 기존 Secrets 중 앞뒤 따옴표로 등록된 값 없음(호스트 `.env` 에서 `grep -oE "^[A-Z_]+=[\"']"` 출력 없음, 사람 확인 2026-12-03). 따옴표째 등록된 값이 있었다면 새 방식에선 따옴표가 값에 남음
  - 원하면 애플 `.p8` 키를 원본(여러 줄) 그대로 다시 등록 가능, 지금 한 줄 값도 계속 동작
- 별개 작업 후보
  - `appleboy/ssh-action@master`, `scp-action@master` 버전 고정(공급망 위험, intent 제외 범위)
  - `.dockerignore` 없음: 지금은 ".env 생성"이 이미지 빌드 뒤라 안전하지만 순서에만 기대는 상태(주석으로 고정)
