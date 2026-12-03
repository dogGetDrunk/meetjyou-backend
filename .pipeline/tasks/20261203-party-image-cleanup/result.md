# 결과

## 결과 요약

- 파티나 모집글 삭제가 커밋되면 그 원본과 썸네일 이미지를 전용 스레드에서 곧바로 지움(요청 스레드와 DB 커넥션을 OCI 호출에 묶지 않음)
- 매일 04:30 KST 고아 정리가 즉시 삭제 실패분, 기존 잔존 파일, 늦은 업로드를 버킷 대조로 지움(첫 실행에서 기존 잔존 파일 정리)
- 스키마 변경 없음, HTTP API 변경 없음

## 변경 내용

- 이벤트 발행: `PartyService.deleteParty`, `PostService.deletePost`(setter 주입 발행기), `PartyBulkDeleter.deleteAll`(나가기, 탈퇴)이 `DeletedImageOwnersEvent` 발행
- `DeletedImageCleanupListener`: `AFTER_COMMIT` 리스너, Spring 빈이 아닌 단일 스레드 실행기(대기열 1000, 넘치면 로그 후 일일 정리에 맡김), 실패는 로그만
- `OrphanImageSweepScheduler`: `image/party/`, `image/post/` 를 페이지 단위로 읽고 페이지당 존재 확인 1회(`ImageOwnerRepository`), `ImageTarget` 으로 이름을 다시 만들어 같을 때만 대상, 실패나 중단 시 실행당 알림 1건
- `OracleObjectStorageService.listObjectNames` 추가(`ObjectNamePage`)
- 문서: `.claude/rules/party.md` 의 이미지 잔존 후속 항목을 새 동작 설명으로 교체, `PartyBulkDeleter` KDoc 갱신
- 테스트 수(base와 비교): 추가 17, 고침 7, 합침 0, 삭제 0
  - 추가: `OrphanImageSweepSchedulerTest` 6, `DeletedImageCleanupIntegrationTest` 8, `OracleObjectStorageServiceTest` 2(목록 조회), `DeletePartyTest` 1(403)
  - 고침: `DeletePartyTest` 4(이벤트 발행과 미발행 검증), `PostHostAuthorizationTest` 3(삭제 성공, 403, 409의 발행 검증)
- 회귀 확인: `PartyBulkDeleter` 의 발행을 지우면 나가기와 탈퇴 통합 케이스 2개 실패(확인 후 원복)

## 비평 결정

- 1라운드 6건(같은 벤더 `claude-opus-5-5`, 다른 벤더를 쓸 수 없어 엔진 배정대로 진행): 수용 3, 기각-오판 3
  - 수용: C-r1-03(403 케이스, 탈퇴 통합 케이스 2개), C-r1-04(존재 확인 쿼리 예외 케이스), C-r1-05(`awaitIdle` 테스트 훅, latch `finally` 해제)
  - 기각-오판: C-r1-01(삭제 메서드는 OCI 호출만 함), C-r1-02(`INHERITED` 는 모집글 행을 조회해 해석하므로 지워진 모집글 파일을 가리키지 않음), C-r1-06(스케줄러 스레드 2개, 전제 틀림)

## 구현 후 검증

- 1라운드, 검증 커밋 `12df9b5b6d201b126495cd3e951e7d237924ba86`(이후 커밋은 태스크 폴더만 바뀜): `No defects found.`
- 실행 실패와 재시도 없음

## gate 근거

- 최종 gate `20261203T152209Z-bf2e718f`: 2026-12-03T15:22:09Z 시작, 4.7초, HEAD `7c048ce856ef7360e97bf3a768fd448942d7a2d8`, 시작과 끝 모두 clean, `./gradlew test build` exit 0
  - 재사용 아님(`reused_from: null`). Gradle 작업이 up-to-date로 끝난 이유: 바로 앞 gate `20261203T151839Z-a994aaf1`(129.5초, 같은 코드 내용을 커밋 전에 실행)가 같은 입력으로 전체 테스트와 detekt를 이미 통과
- base 포함 확인: `origin/main` `4cd6a61adc83cf945a36a3a4b85a91a3ad4a9bb4` 가 HEAD의 조상

## 핵심 결정과 기각한 대안

- 방향: 커밋 후 비동기 즉시 삭제 + 일일 고아 정리(사람 결정, 2026-12-04)
  - 기각 A(즉시 삭제만): 재시도, 기존 잔존 파일, 늦은 업로드를 못 잡음
  - 기각 B(outbox 테이블 + 재시도): 즉시 삭제는 되지만 테이블과 migration이 늘고 기존 잔존 파일과 늦은 업로드는 여전히 별도 장치 필요
  - 기각 C 단독: 삭제가 최대 약 1일 늦고 그동안 uuid로 다운로드 가능
- 즉시 삭제를 비동기로: `AFTER_COMMIT` 리스너와 open-in-view는 커넥션 반납 전에 돌아서 동기 OCI 호출은 풀 커넥션을 쥔 채 기다림. 통합 테스트로 OCI가 막힌 동안 활성 커넥션 0 확인
- 실행기를 Spring 빈으로 두지 않음: Executor 빈이 생기면 Boot 기본 `applicationTaskExecutor` 가 꺼짐
- 존재 확인 쿼리 위치: `PartyRepository`, `PostRepository` 에 넣었다가 detekt `TooManyFunctions` 로 정리 전용 `ImageOwnerRepository` 로 이동(억제 기각: 집합 저장소를 키우지 않음)
- 이름 판정: 접두사와 마지막 `-` 사이를 UUID로 읽은 뒤 `ImageTarget` 으로 다시 만들어 같을 때만 인정(`UUID.fromString` 의 느슨한 파싱과 다른 형식 파일 보호)
- 버킷 목록 조회 권한: OCI 콘솔에서 앱이 쓸 수 있는 두 그룹 모두 `OBJECT_INSPECT` 포함 확인(2026-12-03)

## 남은 후속 작업

- 배포 후 첫 04:30 정리 실행 로그 확인(사람): `Orphan image sweep finished` 의 scanned, orphans, deleted 수와 403 같은 권한 오류가 없는지. 첫 실행이 기존 잔존 파일을 지움
- 다운로드 PAR 발급 경로의 행 존재 확인(제외 범위): 즉시 삭제 전 짧은 틈이나 즉시 삭제 실패 시 다음 정리까지 uuid로 받을 수 있음
- H2 테스트 스키마에 MySQL `V14`, `V16` 의 모집글 자식 테이블 `ON DELETE CASCADE` 가 없음: 자식 행 있는 모집글의 파티를 `deleteParty` 로 지우는 테스트는 H2에서 FK 위반(운영 MySQL은 정상). 이번 테스트는 자식 행 없는 모집글로 작성
- 검증 Follow-ups
  - `DeletedImageOwnersEvent.postUuids` 기본값 `emptySet()` 이 spec 확정 인터페이스에 없음(호환되는 추가)
  - `OrphanImageSweepScheduler.sweepAll` 은 `deleteObject` 의 예상 밖 예외도 실행 중단으로 처리(현재 `deleteObject` 는 예외를 삼키고 false 반환이라 실제로는 일어나지 않음)
