# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 계획서 메모(`Plan.memo`)는 소유자에게만 내려감. 소유자가 아닌 사람이 받는 계획서(파티 경로, 모집글 단건과 목록, 완료 스냅샷, 관리자 파티 상세)는 `memo = null`, 이미 저장된 스냅샷도 읽을 때 비움(행은 그대로)
- 파티 단위 공지 신설: `party.notice` 칸과 `GET`, `PUT /parties/{partyUuid}/notice`. 파티장만 저장, JOINED 파티원 조회, 종료된 파티 읽기 전용, 알림 없음

## 변경 내용

- `plan/PlanPartyWindow.cut`: 결과의 `memo` 를 `null` 로(소유자가 아닌 사람에게 계획서가 나가는 유일한 관문이라 이 한 곳만 고침)
- `party/Party`: `notice` (TEXT, nullable), `NOTICE_MAX_LENGTH = 1000`
- Flyway `V52__add_party_notice.sql`: `ALTER TABLE party ADD COLUMN notice TEXT NULL` (party-first-creation이 먼저 머지되어 `V51` 을 가져가 규칙대로 다시 맞춤)
- `PartyService.getPartyNotice`(읽기 전용, 404 → 멤버십 403), `PartyService.updatePartyNotice`(`lockByUuid` → `requireActiveHostMembership` 403 → `validatePartyWritable` 400, 빈 값이나 공백만이면 비움, 로그에 내용은 남기지 않음)
- `PartyController` 엔드포인트 2개, DTO `PartyNoticeResponse`(`.of`), `UpdatePartyNoticeRequest`(`@Size(max = 1000)`)
- 규칙 문서: `.claude/rules/post-plan.md` (메모 비공개, 관리자 목록 예외), `.claude/rules/party.md` (공지 규칙)
- 테스트 수(base와 비교, 없으면 0): 추가 23, 고침 18, 합침 0, 삭제 0
  - 추가: `GetPartyNoticeTest` 10, `UpdatePartyNoticeTest` 9, `PartyNoticeIntegrationTest` 3, `PartyNoticeColumnDockerTest`(dockerTest) 1
  - 고침(픽스처에 메모를 넣고 메모 확인 추가): `PlanPartyWindowTest` 5, `PartyPlanViewTest` 6, `GetAllPostsPlanResolutionTest` 5, `PlanPartyWindowIntegrationTest` 2

## 비평 결정

- 1라운드(같은 벤더 `claude-opus-5-5`, 다른 벤더 사용 불가), 항목 4개 전부 `수용`
  - C-r1-01 Flyway 번호 규칙 하나로(머지 직전 `origin/main` 최신 + 1, 나중에 머지하는 쪽이 다시 맞춤)
  - C-r1-02 H2는 엔티티로 스키마를 만들어 마이그레이션을 못 봄 → `PartyNoticeColumnDockerTest` 추가, 로컬 dockerTest 실행
  - C-r1-03 겹치는 날 없음은 `cut` 이 `null` 이라 응답 자체가 없음을 명시, 메모 있는 픽스처로 기존 케이스 확인
  - C-r1-04 작성자 목록의 메모 유지 확인 추가
- 2라운드 없음

## 구현 후 검증

- 1라운드: 검증 커밋 `17e65e7`, `No defects found.` Follow-up 2건(`result.md` 의 dockerTest 기록, 머지 직전 Flyway 번호 재확인) → 번호를 규칙대로 `V52` 에서 `V51` 로 바꿈(`0be5703`), dockerTest 기록은 아래 gate 근거
- 2라운드(종결 확인): 검증 커밋 `0be5703`, `No defects found.` Follow-up은 1라운드와 같은 두 건(머지 직전 번호 재확인, dockerTest 기록)
- PR #312 CI 실패(`ChatAccessRevocationIntegrationTest` 셋업의 H2 제약 위반, 이 태스크가 건드리지 않은 테스트이고 로컬 통과) 확인 중 party-first-creation(#311)이 먼저 머지된 것을 발견 → base `969369c` 병합(충돌 없음), 마이그레이션 `V52` 로 재조정, `PartyNoticeIntegrationTest` 파티 생성을 `POST /parties` 로, 공지 단위 테스트 두 개의 `PartyService` 생성자에서 `PlanRepository` 제거(base 변경)
- 3라운드(상한, 종결 확인): 검증 커밋 `b528f23`, `No defects found.` Follow-up은 `result.md` 의 `V52` 반영과 dockerTest 재실행 기록(이 문서에 반영)
- 3라운드 뒤 completion-auto-reject(#313)가 먼저 머지되어 base `7a78ead` 병합(충돌 없음, 이 태스크 코드 변경 없음, 새 마이그레이션 없어 `V52` 유지). 병합 뒤 `./gradlew test` 1031개 통과(실패 0, 스킵 0). 검증 상한 사람 승인(커밋 `8b52ec9`, 이민석 "승인, dockertest는 돌리지 마"), 이 병합 뒤 dockerTest는 사람 결정으로 로컬에서 다시 돌리지 않고 PR CI에 맡김
- 검증 실행 실패와 재시도 없음

## gate 근거

- 최종 gate: 실행 `20261202T142950Z-ea3f6d0d`(2026-12-02T14:29:50Z, 1.9초, 커밋 `59447db`, exit 0, 상한 승인 경고 포함). 테스트는 실행 `20261202T142120Z-ae574057`(2026-12-02T14:21:25Z 시작, 392.6초, 커밋 `8b52ec9`, 1031개 통과)의 통과를 재사용(그 뒤 변경은 태스크 폴더뿐). detekt, Konsist 포함 `./gradlew test build`, base `origin/main` `7a78ead` 포함 확인
- 구현 커밋 `17e65e7` 의 `./gradlew test`: 테스트 968개, 실패 0, 오류 0, 스킵 0 (base 946). base `969369c` 병합 뒤 커밋 `b528f23`: 1020개, 실패 0, 오류 0, 스킵 0
- gate 실행 `20261202T121828Z-b071ff75`(커밋 `17e65e7`, 테스트 통과, 검증 전이라 exit 2), `20261202T122029Z-39375fb6`(커밋 `0be5703`, 테스트 통과, 검증 1라운드 뒤 코드 변경으로 exit 2)
- dockerTest(gate 밖, 로컬 MySQL Testcontainers)
  - `V52` 파일명 시점 커밋 `17e65e7`: `./gradlew dockerTest` 182개 통과, 실패 0, 스킵 0, `PartyNoticeColumnDockerTest` 1개 포함(12분 17초)
  - dockerTest 재실행, `V51` 파일명 커밋 `0be5703`: 182개 통과, 실패 0, 스킵 0, `PartyNoticeColumnDockerTest` 포함(7분 53초)
  - base `969369c` 병합 뒤 `V52`(`V51__drop_post_party_duplicates.sql` 다음 순서) 커밋 `b528f23`: 186개 통과, 실패 0, 스킵 0, `PartyNoticeColumnDockerTest` 포함(12m 59s)
- PR #312 CI `build-and-test`: base 병합 뒤 커밋에서 통과(8분 56초). 첫 실행의 `ChatAccessRevocationIntegrationTest` 실패는 재현되지 않음

## 핵심 결정과 기각한 대안

- 메모 제거 위치 A: `PlanPartyWindow.cut` 한 곳(사람 결정 "A + N1")
  - 기각 B(소유자가 아닌 사람용 응답 타입 분리): 타입으로 보장되는 것이 가장 강한 장점. 하지만 관문이 이미 하나이고, 서비스 3곳과 스냅샷 역직렬화 타입, 응답 형태(키 자체가 사라짐)가 바뀜
  - 기각 C(스냅샷 저장 시 제거 + 기존 행 마이그레이션): 저장된 JSON을 되돌릴 수 없게 고치고 소유자도 스냅샷 메모를 잃음
- 공지 저장 N1: `party.notice` 칸 하나(사람 결정)
  - 기각 N2(별도 `party_notice` 테이블): 파티 목록 조회와 분리되고 수정자 기록이 가능하지만, FK CASCADE가 없어 파티 삭제 순서를 바꿔야 함. 지금 필요한 기능 아님
- 공지 저장은 파티 행 잠금 아래에서 판정: `completeParty` 와 같은 잠금이라 완료와 겹쳐도 완료된 파티에 써지지 않음. 테스트는 잠금으로 읽은 행이 판정 기준임을 단위로, 잠금 신선도는 기존 `PartyLockFreshReadDockerTest` 가 확인
- 종료된 파티의 공지 저장 거절은 기존 `validatePartyWritable`(400 `INVALID_INPUT_VALUE`)을 재사용. 프로젝트 규칙의 "현재 상태 때문에 거절 → 409"와 다르지만, 다른 종료된 파티 쓰기 경로와 같게 둠(intent 포함 범위)
- 사람 결정(2026-12-02, 이민석): 공지는 파티장만 수정, 알림 없음, `Plan.memo` 칸은 소유자 전용으로 유지, 종료된 파티 공지 수정 불가, 관리자 `GET /plans/user/{userUuid}` 는 메모 유지("지금은 개발 중이니 일단 넣어놔")
- 공지 단위 테스트는 조회와 저장 두 파일(파티 규칙 "유스케이스당 BehaviorSpec 하나")

## 남은 후속 작업

- 채팅 통합 테스트 flaky(이 태스크와 무관, 추정 원인): PR #312 CI에서 두 번, `afterEach` 의 `ChatTestDataHelper.cleanup()` 이 채팅방을 지우는 동안 서버 쪽 WebSocket 처리가 참가자를 넣어 FK 위반(`CHAT_PARTICIPANT.ROOM_ID` → `CHAT_ROOM`). `ChatAccessRevocationIntegrationTest`(첫 실행), `ChatStompFrameGuardIntegrationTest`(base `7a78ead` 병합 뒤). 로컬 전체 실행에서는 재현 안 됨, CI 재실행으로 통과. 정리 전에 서버 쪽 연결 처리 완료를 기다리게 할지 별도 이슈로 판단 필요
- 프론트: 메모 탭을 공지 탭으로(`GET`, `PUT /parties/{partyUuid}/notice`), 소유자가 아닌 사람이 받는 계획서의 `memo` 는 이제 항상 `null`
- 노션 기능 정의서의 메모 탭 문구를 12/2 결정(메모는 사생활, 공지는 파티 단위)에 맞게 수정(사람 작업, plan-party-window에서 넘어온 후속)
- 관리자 `GET /plans/user/{userUuid}` 의 메모 노출: 개발 중이라 유지. 운영 전에 다시 정할지 확인 필요
- 장소 메모(`Marker.memo`)는 팀 미정으로 그대로 노출됨(에픽 범위 밖)
- host-auto-delegation: 위임 때 계획서 사본에서 메모를 뺄 때 `party.notice` 는 파티에 그대로 남음(이 태스크의 모델)

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1
- G8, 몫: 전부(단독, 관리자 전용 `GET /plans/user/{userUuid}` 는 사람 결정으로 제외), 결과: 확인됨
  - 근거: `PlanPartyWindowTest`(cut, forViewer), `PartyPlanViewTest`(파티 경로 진행 중과 완료, 관리자 파티 상세 스냅샷, 옛 형태 스냅샷), `GetAllPostsPlanResolutionTest`(모집글 목록, 단건, 완료 스냅샷, 작성자 유지), `PlanPartyWindowIntegrationTest`(HTTP로 모집글과 파티 경로 `null`, 소유자와 관리자 목록 유지, 저장된 스냅샷 행 불변). 위 `./gradlew test` 968개 통과에 포함
- G9, 몫: 전부(단독), 결과: 확인됨
  - 근거: `PartyNoticeIntegrationTest`(HTTP로 파티장 저장, 파티원 조회, 계획서 하나를 붙인 두 파티의 공지 독립, 파티원 저장 403, 비멤버 403, 1000자와 1001자, 빈 값, 종료된 파티), `GetPartyNoticeTest`, `UpdatePartyNoticeTest`, MySQL `PartyNoticeColumnDockerTest`
