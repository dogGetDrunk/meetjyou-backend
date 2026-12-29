# Spec

## 요구사항

### REQ-001 외부 코드와 권한 고정 (AC1, AC2)

- 요구사항: `deploy.yml` 의 모든 `uses:` 를 지금 쓰는 릴리스의 커밋으로 고정하고 버전을 주석으로 남김. 워크플로 권한은 `contents: read` 뿐
- 수용 기준: AC1, AC2
- 테스트: 새 `DeployPinningTest`. 기존 `DeployWorkflowSecretsTest` 는 셸 본문의 시크릿 식만 봐서 `uses` 와 권한을 확인할 수 없음. YAML 읽기는 `DeployWorkflowFile` 로 옮겨 함께 씀

### REQ-002 서버 신원 확인 (AC3, AC4)

- 요구사항: `.github/scripts/setup-deploy-ssh.sh` 가 등록한 호스트 키만 받아들이는 접속 설정을 만듦. 값이 비면 실패. 이미지 빌드 전에 실제 접속까지 확인. SSH 액션 네 곳은 `ssh`, `scp` 로 바꿈
- 수용 기준: AC3, AC4
- 테스트: 새 `DeploySshTest`. 셸 스크립트를 실행하는 기존 배포 테스트가 없음. 다른 신원의 거절 자체는 OpenSSH 동작이라, 테스트는 만들어진 설정을 `ssh -G` 로 읽어 확인하고 실제 거절은 임시 SSH 서버로 한 번 확인함

### REQ-003 원격 스크립트의 끝까지 실행 (AC5)

- 요구사항: 원격 스크립트를 `main()` 으로 감싸고 입력을 막음. 배포 단계 제한 시간은 이전 액션의 명령 제한과 같은 10분
- 수용 기준: AC5
- 테스트: 새 `DeploySshTest`. 워크플로에서 꺼낸 스크립트를 입력을 읽는 가짜 `docker` 로 실행함

### REQ-004 컨테이너 로그 상한 (AC6)

- 요구사항: 앱과 nginx에 `json-file`, `max-size: 20m`, `max-file: 5`
- 수용 기준: AC6
- 테스트: 새 `DeployPinningTest`. 기존 `ManagementPortBindingTest` 는 관리 포트만 확인하고 다른 동작을 섞지 않음

## 확정 인터페이스

- 시크릿 `DEPLOY_HOST_KEY`: `<키 종류> <base64>` 한 줄
- 접속 이름 `meetjyou-deploy`

### API 시그니처·DTO

없음

### DB 스키마

없음

## 마일스톤

1. 구현과 테스트 작성
2. 차례가 오면 고치기 전 코드에서 새 테스트 실패 확인, `mortar gate`
3. PR, 시크릿 등록 확인 뒤 머지
