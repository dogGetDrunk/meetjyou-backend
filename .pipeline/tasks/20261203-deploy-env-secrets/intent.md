# Intent

> 메인 설계 에이전트가 사람과 대화로 작성. 작성을 마치면 첫 줄의 template 표시 삭제.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- `deploy.yml` 의 ".env 업로드" 단계가 `${{ secrets.X }}` 를 따옴표 없는 heredoc(`cat <<EOF`) 안에 그대로 넣어 원격 셸이 값을 해석함
  - 비밀값의 `$`, backtick, `\` 가 바뀌거나 사라짐 → 새 컨테이너 기동 실패, 롤백도 같은 `.env` 를 써서 전체 중단
  - backtick, `$(...)` 는 EC2 호스트에서 명령으로 실행됨
  - 여러 줄 비밀값(애플 `.p8` 키 원본)은 줄마다 별개 줄이 되어 `.env` 가 깨짐 → 지금은 한 줄로 펴서 등록해야 함
- 셸 문제만 고쳐도 남는 두 번째 해석 단계: Docker Compose가 `.env` 를 읽을 때 따옴표 없는 값의 `$VAR` 를 보간하고 ` #...` 를 주석으로 잘라냄(로컬 `docker compose` v5.6.1 `config` 로 확인: `A=p$ss` → `p`, `G=a #b` → `a`)
- 지금 등록된 값은 정상 배포 중(요청 원문)

## 근본 원인과 구조적 선택지

- 근본 원인: 비밀값이 데이터가 아니라 코드(셸 스크립트 텍스트)로 끼워 넣어지고, `.env` 의 값 형식(compose 따옴표 규칙)도 지정하지 않아 셸과 compose 두 단계에서 값이 해석됨
- 선택한 방향: 비밀값을 step `env` 로만 넘기고, 러너에서 스크립트가 compose 형식에 맞게 인코딩한 `.env` 를 만들어 기존 `scp-action` 으로 업로드. 원격 셸은 `.env` 내용을 만지지 않음
- 기각한 대안
  - 이슈 제안 그대로 `printf '%s\n'` 로 기록: 셸 해석은 막지만 compose의 `$` 보간과 ` #` 주석 처리가 남음(위 확인 결과)
  - `ssh-action` 의 `envs:` 로 원격 셸에 넘김: 안전성이 `@master` 로 고정된 외부 액션의 내부 escape 구현에 달려 있어 레포에서 검증할 수 없음
  - 값을 작은따옴표로 감싸기: compose 작은따옴표 안에서는 `'` 를 표현할 수 없음(로컬 확인: `'it'\''s'` 파싱 실패)

## 의도

- 어떤 문자가 든 비밀값도 GitHub Secrets에 등록한 그대로 컨테이너 환경변수에 도착하게 함
- 워크플로 안에서 `${{ secrets.* }}` 가 셸 스크립트 텍스트로 들어가는 곳을 없애 같은 종류의 결함이 다시 생기지 않게 함

## 포함 범위

- `.env` 생성 스크립트 신규(레포 안 셸 스크립트 1개): 변수 이름 목록을 받아 환경변수 값을 compose 큰따옴표 형식으로 기록(`\` → `\\`, `"` → `\"`, `$` → `$$`, 줄바꿈 → `\n`)
- `deploy.yml`
  - ".env 업로드" 단계를 러너에서 스크립트로 `.env` 생성 + `scp-action` 업로드로 교체, 업로드 후 러너의 `.env` 삭제
  - 같은 종류인 나머지 두 곳도 step `env` 로 이동: 이미지 빌드의 `secrets.DOCKER_USERNAME`, Discord 알림의 `secrets.DISCORD_WEBHOOK_URL`
  - 롤백의 `sed` 가 `IMAGE_TAG` 줄을 계속 바꿀 수 있게 유지
- 스크립트 인코딩이 compose 해석을 거쳐 원래 값으로 돌아오는지 확인하는 자동 테스트

## 제외 범위

- 운영 배포 실행(사람이 수행), GitHub Secrets 값 변경
- `appleboy/*-action@master` 버전 고정(공급망 위험, 별개 작업)
- 호스트 수동 배치 파일 시크릿(firebase, oci) 처리 방식
- 원격 스크립트의 `${{ github.sha }}` (16진수만 오므로 해석 위험 없음)

## 성공 기준

1. `$`, backtick, `\`, `"`, `'`, `#`(앞 공백 포함), `${...}`, `$(...)`, 앞뒤 공백, 빈 값, 여러 줄 값이 compose를 거쳐 원래 값과 같게 나옴을 자동 테스트로 확인
2. `deploy.yml` 의 셸 스크립트(`run:`, `script:`) 안에 `${{ secrets.` 가 없음
3. 현재 등록 형식의 값(특수문자 없는 한 줄 값, 한 줄로 편 애플 키)이 바뀌지 않고 그대로 전달됨
4. 여러 줄 애플 `.p8` 키를 그대로 등록해도 앱이 읽을 수 있는 값으로 전달됨(`AppleClientSecretFactory.parsePrivateKey` 는 이미 여러 줄 허용)
5. `./gradlew test build` 통과

## 작업 크기

S — 워크플로 1개와 작은 스크립트 1개, 앱 코드 변경 없음

## 요청 원문과 다른 점

- 이슈의 수정 방향(`printf '%s\n'`)만으로는 부족해 compose 형식 인코딩을 더함(근거: 위 compose 보간 확인)
- `.env` 를 원격 셸이 아니라 러너에서 만들어 업로드함
- 같은 종류 결함인 `DOCKER_USERNAME`, `DISCORD_WEBHOOK_URL` 두 곳까지 범위에 넣음

## 출처

- 노션 태스크: https://app.notion.com/p/42156d9a97d981148785cdd4d9d266e2
- GitHub 이슈: dogGetDrunk/meetjyou-backend#303
