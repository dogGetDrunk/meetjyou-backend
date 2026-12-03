# Spec

## 요구사항

### REQ-001 `.env` 생성 스크립트

- 요구사항: `.github/scripts/write-dotenv.sh <출력 파일>` 가 `DOTENV_` 접두사가 붙은 환경변수를 모두 읽어 접두사를 뗀 이름으로 `NAME="<인코딩 값>"` 한 줄씩 기록. 인코딩 순서 `\` → `\\`, `"` → `\"`, `$` → `$$`, 줄바꿈 → `\n`. 파일은 `umask 077` 로 생성
  - 접두사 방식 근거: 워크플로 `env:` 블록이 이름 목록의 유일한 출처가 됨(이름을 인자로 따로 나열하면 둘이 어긋날 때 값이 조용히 빠짐)
- 수용 기준(intent 성공 기준 1, 3, 4)
  - `$`, backtick, `\`, `"`, `'`, ` #`, `${...}`, `$(...)`, 리터럴 `\n` 글자, 앞뒤 공백, 빈 값, 끝 줄바꿈 포함 여러 줄 값이 compose 해석 후 원래 값과 같음
  - 현재 형식 값(특수문자 없는 한 줄, 공백으로 편 PEM 한 줄)이 그대로 나옴
  - 여러 줄 `.p8` 형식 PKCS8 EC 키가 compose를 거친 뒤 `AppleClientSecretFactory.parsePrivateKey` 로 읽힘
- 수용 테스트 ID: AT-001
- 테스트: 새 테스트 `src/dockerTest/.../deploy/WriteDotenvDockerTest.kt`. 스크립트를 실행해 만든 `.env` 를 `env_file` 로 쓰는 임시 compose 파일에 대해 `docker compose config --format json` 을 돌려 서비스 environment를 원래 값과 비교(config 출력은 리터럴 `$` 를 `$$` 로 표기하므로 비교 전 `$$` → `$`). 기존 테스트 중 배포 스크립트나 compose 해석을 다루는 것이 없어 새로 만듦. Docker CLI가 필요해 `src/test` 가 아닌 `dockerTest` 소스셋(CI `./gradlew build dockerTest` 에서 실행). 데몬은 필요 없음

### REQ-002 `deploy.yml` 이 비밀값을 셸 텍스트로 넣지 않음

- 요구사항
  - ".env 업로드" 단계 → ".env 생성"(러너, `env:` 에 `DOTENV_<NAME>: ${{ secrets.<NAME> }}`, `COMPOSE_PROJECT_NAME`, `IMAGE_TAG` 포함) + `scp-action` 업로드(`source: ".env"`, `target: "~/meetjyou/"`) + `if: always()` 러너 `.env` 삭제
  - 이미지 빌드: `DOCKER_USERNAME` 을 step `env` 로, 스크립트에서 `"$DOCKER_USERNAME/meetjyou:..."`
  - Discord 알림: `DISCORD_WEBHOOK_URL` 을 step `env` 로, `curl ... "$DISCORD_WEBHOOK_URL"`
  - `on.push.paths` 에 `.github/scripts/write-dotenv.sh` 추가(스크립트가 바뀌면 `.env` 내용이 바뀔 수 있음)
  - 롤백 `sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=$PREV_TAG/"` 는 줄 전체를 바꾸므로 그대로 동작(따옴표 유무 무관)
- 수용 기준(intent 성공 기준 2): 모든 step의 `run` 과 `with.script` 문자열에 `${{ secrets.` 가 없음. 이전 `.env` 의 변수 이름 집합이 새 `env:` 에 빠짐없이 있음
- 수용 테스트 ID: AT-002
- 테스트: 새 테스트 `src/test/.../deploy/DeployWorkflowSecretsTest.kt`. snakeyaml로 `deploy.yml` 을 읽어 모든 step의 `run`, `with.script` 를 검사. 워크플로를 검사하는 기존 테스트가 없음. 변수 이름 집합은 구현 시 수동 대조(diff로 확인, 테스트로 고정하지 않음: 고정할 원본이 이번 변경으로 사라짐)

### REQ-003 기존 게이트

- 수용 기준(intent 성공 기준 5): `./gradlew test build` 통과, `./gradlew dockerTest --tests '*WriteDotenvDockerTest'` 통과
- 수용 테스트 ID: AT-003
- 테스트: 기존 전체 테스트 그대로
- 빌드 설정: `build.gradle.kts` 의 `tasks.withType<Test>` 입력에 `.github/workflows/deploy.yml`, `.github/scripts/write-dotenv.sh` 선언(두 테스트가 런타임에 읽는 파일이라 선언 없으면 변경 후에도 UP-TO-DATE)

## 확정 인터페이스

### API 시그니처·DTO

- 없음(앱 코드 변경 없음)
- 스크립트: `write-dotenv.sh <out>`, 입력 = `DOTENV_*` 환경변수, 출력 = compose `.env`, 종료 코드 0 외 실패

### DB 스키마

- 없음

## 마일스톤

1. 스크립트 + AT-001
2. `deploy.yml` 변경 + AT-002
3. gate, dockerTest 단일 실행
