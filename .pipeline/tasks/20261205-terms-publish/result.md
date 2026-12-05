# 결과

## 결과 요약

- 게시된 약관 본문은 앱의 어떤 경로로도 바꿀 수 없게 됨: 업로드 URL은 임시 경로(`terms/staging/`)로만 발급하고, 게시 때 서버가 해시 검증한 바이트를 약관마다 고유한 게시 경로(`terms/published/<UUID>.html`)에 "이미 있으면 실패" 조건으로 저장
- 같은 타입 약관을 동시에 게시하면 하나만 성공하고 나머지는 409(`CONCURRENT_REQUEST_CONFLICT`), 활성 약관은 타입당 1건을 DB가 보장(운영 migration V54)
- 게시 중 OCI 호출(본문 읽기, 저장)은 DB 접근 전, 트랜잭션 밖에서 실행돼 커넥션을 잡지 않음
- 출처: 이슈 #304, #231(노션 251, 240)

## 변경 내용

- 키 공간 분리(`TermsContentKeys`): 임시, 게시, 기존 게시 키가 문자열 접두사로 겹치지 않음. 버전 문자열에 `../` 등이 들어가도 깨지지 않음(OCI 오브젝트 이름은 평면)
- 업로드 URL 발급(`TermsContentUrlGeneratorImpl.generateUploadPar`)은 임시 키로만
- 게시(`TermsService.publishTerms`): 바깥 트랜잭션 없음. ① 임시 본문 읽기와 해시 검증 → 같은 바이트를 새 게시 키에 `If-None-Match: *` 로 저장 ② 짧은 쓰기 트랜잭션에서 중복 버전 확인 → 이전 활성 버전 비활성화 후 flush → 새 버전 저장 → 재동의 이벤트
- OCI 조건부 저장(`OracleObjectStorageService.putObjectIfAbsent`) 추가, 본문 조회와 저장의 OCI 오류는 503(`IMAGE_STORAGE_UNAVAILABLE`)
- migration `V54__terms_single_active_per_type.sql`: 활성일 때만 타입 값을 갖는 생성 컬럼 + `uk_terms_active_type`, 제약 이름을 `UniqueConstraintConflicts` 에 409로 매핑
- 테스트 프로필 `hikari.minimum-idle: 2`: 운영 `minimum-idle: 50` 이 테스트 컨텍스트마다 커넥션 50개를 미리 열어, merge queue에서 공유 MySQL(`max_connections` 500)이 넘침(아래 "merge queue 1차 실패")
- Swagger 설명과 `.claude/rules/terms.md`(본문 불변, 활성 1건 제약, 롤백 복구, 미해결 이슈의 후속 태스크) 갱신
- 테스트 수(base와 비교): 추가 16, 고침 8, 합침 0, 삭제 0
  - 추가: 키 공간 3, 생성기 5, OCI 조건부 저장 3, 게시 중 커넥션 0 통합 1, MySQL 동시 게시 4
  - 고침: `TermsServiceTest` 게시 4, OCI 조회 오류 503 1, 게시 생성기 스텁을 바꾼 기존 통합 테스트 3(재동의 실패, 재동의 재발송 API, 재발송 동시성)

## 비평 결정

- 1라운드 4건(같은 회사 모델: 다른 회사 모델 사용 불가로 엔진이 `claude-opus-5-5` 로 실행)
- 수용 3건
  - 동시성 테스트의 겹침 강제는 두 게시 작업 스레드에만 걸고 시간 제한과 통과 확인을 둠
  - 이전 활성 버전 조회는 상태만(시행일 조건 없음)으로 고정하고 미래 시행일 경계 케이스 추가
  - OCI 412는 SDK 재시도로 버그 없이도 생기므로 500이 아닌 503
- 기각-감수 1건(사람 승인 "감수하고 기록"): V54 적용 뒤 배포가 자동 롤백되면 이전 코드는 새 버전을 먼저 넣어 관리자 게시가 500. 영향은 관리자 게시뿐(동의 변경, 가입 정상). 복구는 수정본 재배포 또는 `ALTER TABLE terms DROP INDEX uk_terms_active_type, DROP COLUMN active_type`

## 구현 후 검증

- 1라운드, 검증 커밋 `09414678c530`, 결과 `No defects found.`, 실행 실패와 재시도 없음
- 그 뒤 base 병합(`5bdebb2ef3a0`, 잘못된 요청 500 태스크)은 이 태스크가 바꾸지 않은 파일만 바꿔 gate가 라운드 유효로 판정
- 2라운드(테스트 풀 설정 변경과 base `38dc6d03ce2c` 병합 뒤), 결과 `No defects found.`, 실행 실패와 재시도 없음

## merge queue 1차 실패

- PR #332가 큐 CI에서 `dockerTest` 19개 실패(`SQLNonTransientConnectionException`, 4개 건너뜀)로 큐에서 제외됨. 최신 main 병합 후 로컬에서 같은 19개로 재현
- 원인: 풀 크기를 지정하지 않은 docker 테스트 Spring 컨텍스트 10개 x 50 + 지정한 7개 x 5 = 535 > 공유 MySQL `max_connections` 500. 이 태스크(`TermsPublishConcurrencyDockerTest`)와 직전 머지 #331(`PostViewLogCleanupDockerTest`)이 각각 1개씩 추가해 합쳐진 큐에서 처음 초과
- 수정: 테스트 프로필 `minimum-idle: 2`. 기각한 대안: 이 태스크 테스트만 풀 5로 제한(490으로 겨우 한도 아래, 다음 테스트 추가 때 재발)
- 수정 후 `./gradlew dockerTest` 203개 통과(건너뜀 0, 실패 0)

## gate 근거

- 최종 gate `20261205T052102Z-c94cb11d`: 2026-12-05T05:21:02Z, 1.7초, 커밋 `9fe0f0799d5a`, 테스트는 원래 실행 재사용
- 원래 실행 `20261205T051511Z-29fb4923`: 2026-12-05T05:15:12Z 시작, 280.6초, 커밋 `9fe0f0799d5a`(테스트 풀 수정과 base `38dc6d03ce2c` 병합 후), `./gradlew test build` 통과
- gate 밖에서 직접 실행: `./gradlew dockerTest` 203개 통과(건너뜀 0, 실패 0, 같은 코드), 이전 `./gradlew test` 1112개 통과
- 회귀 확인(red): V54를 빼면 동시 게시 2케이스 실패(활성 2건), 쓰기 순서를 예전으로 되돌리면 순차 게시와 미래 시행일 케이스가 `Duplicate entry ... uk_terms_active_type` 로 실패

## 핵심 결정과 기각한 대안

- 덮어쓰기: 업로드 경로와 게시 경로 분리 + 서버 복사 채택
  - 기각: 업로드 URL 발급 전 게시 여부 확인(게시 전에 받아 둔 URL이 만료 전까지 유효해 틈이 남음), 다운로드 때 해시 비교나 앱 검증(감지만 하고 원본은 이미 사라짐)
  - 후속으로 미룸: 약관 전용 버킷 + OCI 보존 규칙(콘솔 권한자까지 막지만 인프라 변경이고 보존 잠금은 되돌릴 수 없음)
- 동시 게시: DB 유니크(생성 컬럼) 채택
  - 기각: `FOR UPDATE` 잠금(두 번째 요청이 기다렸다 성공해 첫 게시를 바로 대체, 재동의 푸시 2번), `NOWAIT`(첫 게시는 갭 잠금 데드락에 기댐), 조회 완화(활성 2건이 가입 화면에 노출)
- 트랜잭션 경계: OCI 호출을 DB 접근보다 앞에 둬서 open-in-view 예외 등록 없이 커넥션 점유를 없앰. 대가로 중복 버전 요청도 OCI 읽기와 저장을 한 뒤 409가 되고 게시 경로에 고아 객체가 남음(관리자 경로라 감수, intent 제외 범위)

## 남은 후속 작업

- 사람 확인: 머지는 운영 배포와 Flyway V54 적용. 전제(타입별 활성 2건 없음)는 2026-12-05 운영 조회로 확인함
- 사람 확인: 실제 OCI에서 `If-None-Match: *` 가 기존 객체를 거절하는지는 단위 테스트(요청 헤더)까지만 확인. 배포 후 첫 게시 때 정상 게시와 로그(`Put object to OCI Object Storage`)로 확인 권장
- 사람 확인(미확인): 이미 게시된 약관 본문(`terms/<타입>/v<버전>.html`)이 저장된 해시와 지금도 같은지. OCI 자격 증명이 필요해 확인 못 함. 확인 방법: 각 약관 행의 `content_object_key` 오브젝트를 받아 SHA-256을 `content_hash` 와 비교
- 배포 전에 받아 둔 업로드 URL은 만료 시각(`OCI_PAR_EXPIRATION_MINUTES`)까지 기존 게시 경로에 쓸 수 있음. 만료 후에는 앱 경로로 바뀌지 않음
- 후속 태스크 `20261205-terms-effective-consent`(등록됨): 미래 시행일 게시 시 시행 전까지 동의 변경이 사용자가 본 적 없는 새 버전에 기록되는 문제
- 인프라 후속(미등록): 약관 전용 버킷과 OCI 보존 규칙
- 검증 2라운드 참고: 수정 diff 대부분은 base 병합이고 이 태스크 변경은 테스트 풀 `minimum-idle: 2` 뿐. `TermsPublishConnectionIntegrationTest` 는 사용 중 커넥션(`activeConnections`)을 보므로 이 설정이 증명 내용을 바꾸지 않고, 풀을 미리 채워야 하는 동시성 docker 테스트는 `minimum-idle` 을 직접 지정함
