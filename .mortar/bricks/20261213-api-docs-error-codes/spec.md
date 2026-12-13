# Spec

## 요구사항

### REQ-001 Swagger 첫 화면에 에러 응답 안내와 에러 코드 표 자동 생성 (SC1, SC2)

- 요구사항: `SwaggerReleaseConfig.openAPI` 의 `info.description` 을 새 `config/ApiErrorDocs` 가 만든 마크다운으로 채움. 순서: 기존 소개 한 줄 → `## 에러 응답` (응답 형식 `status`, `errorCode`, `message`, `values` 와 JSON 예시, "분기는 `errorCode` 로", Spring 기본 예외는 `status` 와 `message` 가 Spring 값으로 온다는 안내) → `ErrorCode.entries` 선언 순서 표(`errorCode`, `HTTP`, `message` 세 칸) → REQ-002의 종료된 파티 절
- 표 행은 실행 시 enum에서 만듦. 칸 안 `|` 는 `\|` 로 이스케이프(지금 메시지엔 없지만 표가 깨지지 않게)
- 수용 기준: `GET /v3/api-docs` 의 `info.description` 에 모든 `ErrorCode` 값마다 ``| `NAME` | <status 숫자> | <message> |`` 행이 있고, 응답 형식 네 필드 이름, "`errorCode`" 분기 안내, Spring 기본 예외 안내 문장이 있음
- 수용 테스트 ID: AT-001
- 테스트: 새 `config/ApiErrorDocsIntegrationTest`(Kotest `BehaviorSpec`, `PartyNoticeIntegrationTest` 와 같은 컨텍스트 설정으로 캐시 공유). `/v3/api-docs` 를 읽는 기존 테스트가 없어 새로 만듦. `ErrorCode.entries` 를 돌며 행을 확인하므로 코드 추가 시 테스트도 문서도 손대지 않음. 이스케이프는 같은 클래스에서 행 생성 함수를 `|` 가 든 값으로 직접 호출해 확인

### REQ-002 Swagger 설명의 종료된 파티 절 (SC3)

- 요구사항: `ApiErrorDocs` 안의 손으로 쓴 상수 절 `## 종료된 파티`. 내용: 종료된 파티에 대한 쓰기는 409 `PARTY_COMPLETED`(파티장 전용 API를 파티장 아닌 사람이 부르면 403이 먼저). 허용되는 것과 이유: 나가기, 이름을 든 재시도(거절 재시도, 완료 재호출, JOINED 멤버 수락 재시도, 같은 `Idempotency-Key` 의 모집글 작성 재시도), 읽기인 이미지 다운로드 PAR, 자기 상태만 바꾸는 쓰기(채팅 읽음 표시, 알림 센터 읽음 표시, 모집글 조회수), 계획서 수정과 마커 교체, 계획서 삭제(종료된 파티는 종료 시점 스냅샷을 보여 줌, 삭제 뒤에도 모집글의 공개 설정 유지). 채팅 전송(STOMP)은 403 `CHATROOM_ACCESS_DENIED`
- 수용 기준: 설명에 위 항목들의 핵심 문자열(`PARTY_COMPLETED`, "나가기", "거절 재시도", "완료 재호출", "수락 재시도", "Idempotency-Key", "이미지 다운로드", "채팅 읽음", "알림 센터", "조회수", "계획서 수정", `CHATROOM_ACCESS_DENIED`)이 있음
- 수용 테스트 ID: AT-002
- 테스트: AT-001과 같은 새 클래스의 별도 `Then`(같은 응답을 읽지만 기준이 달라 나눔)

### REQ-003 종료된 파티에서 가입 신청, 신청 취소, 수락을 409 `PARTY_COMPLETED` 로 (SC4)

- 요구사항(`PartyService`):
  - `requestJoinParty`: 파티 잠금(지금처럼 트랜잭션 첫 읽기) 직후 `party.requireNotCompleted()`, 그다음 지금의 `validateJoinable`(모집 마감, 정원), `validateNotMember`
  - `cancelJoinRequest`: 맨 앞에 `partyRepository.lockByUuid(partyUuid)` 를 잡음. 없으면 지금처럼 404 `PARTY_JOIN_REQUEST_NOT_FOUND`(파티가 지워지면 신청도 지워지므로 지금 응답과 같음). 있으면 `requireNotCompleted()` → 지금의 신청 잠금과 상태 검사. 잠금 순서는 파티 → 신청으로 수락, 완료, 탈퇴와 같아 새 순환이 없음. 파티 잠금을 잡아야 REPEATABLE READ에서도 이 트랜잭션 시작 뒤 커밋된 종료를 봄(반박 4)
  - `approveJoinRequest`: 지금 순서(파티장 확인 403 → 파티 잠금 → 신청 잠금) 뒤, 최신 신청이 ACCEPTED이고 그 멤버가 JOINED면 지금처럼 성공(재시도). 그 밖에는 `requireNotCompleted()` 를 먼저 하고 지금의 404, 정원 검사. 본문 30줄 상한을 넘으면 `resolveXxx` 헬퍼로 뺌
  - `rejectJoinRequest`, `completeParty` 는 바꾸지 않음(종료 때 대기 신청이 모두 자동 거절되어 거절할 대상이 없고, 재시도는 성공)
- 수용 기준(모두 HTTP 응답): 종료된 파티에서
  - 가입 신청: 신청 이력 없는 사용자, 자동 거절된 신청자 → 409 `PARTY_COMPLETED`
  - 신청 취소: 자동 거절된 신청자, JOINED 멤버, 신청 없는 사용자 → 409 `PARTY_COMPLETED`
  - 수락(파티장): 자동 거절된 신청자, 신청 없는 사용자 → 409 `PARTY_COMPLETED`. JOINED 멤버 수락 재시도 → 204
  - 거절 재시도(자동 거절된 신청자) → 204, 완료 재호출 → 204
  - 파티장 아닌 사용자의 수락 → 403
  - 수락(파티장): 수락된 뒤 종료된 파티를 나간 멤버(최신 신청 ACCEPTED, 멤버십 LEFT) → 409 `PARTY_COMPLETED`(지금은 404)
  - 모집글 작성 재시도: 파티장이 종료 전에 보낸 모집글 작성 요청을 같은 `Idempotency-Key` 와 같은 본문으로 다시 보냄 → 처음과 같은 성공 응답(`createPost` 가 파티 잠금 → 키 조회(`resolveExisting`) → `validatePostCreatable` 순서라 키 재사용이 종료 검사보다 먼저)
  - 진행 중이고 모집 마감된 파티(모집글 상태를 마감으로 바꾼 파티)의 가입 신청 → 409 `PARTY_RECRUITMENT_CLOSED`
  - 없는 파티의 취소 → 404 `PARTY_JOIN_REQUEST_NOT_FOUND`(그대로)
- 경합: 가입 신청이 종료와 겹쳐 파티 잠금을 늦게 얻으면 409 `PARTY_COMPLETED`, PENDING 행 없음(지금은 `PARTY_RECRUITMENT_CLOSED`). 이 경합을 고정하는 기존 `CompletionJoinRaceDockerTest` 의 기대 예외를 `PartyCompletedException` 으로 바꾸는 것은 의도한 변경
- 수용 테스트 ID: AT-003
- 테스트: 새 `party/CompletedPartyWriteIntegrationTest`(HTTP, `PartyNoticeIntegrationTest` 컨텍스트 공유). 종료된 파티를 HTTP 흐름(파티 생성, 모집글 작성, 가입 신청, 수락, 종료)으로 만들어 상태를 손으로 맞추지 않음. 종료된 파티의 이 세 경로를 HTTP로 부르는 기존 테스트가 없어 새로 만듦
  - 기존 dockerTest `CompletionJoinRaceDockerTest` 는 고침: 진 가입 신청의 기대 예외를 `PartyCompletedException` 으로(경합 결과의 새 응답을 MySQL에서 고정)
  - 기존 단위 테스트 `CancelJoinRequestTest` 는 고침: 파티 잠금 목을 더하고, 파티 잠금이 신청 읽기보다 먼저 일어나는지(`verifyOrder`)를 같은 클래스에 더함(잠금 순서를 단위 수준에서 고정). `RequestJoinPartyTest`, `ApproveJoinRequestTest` 는 깨지면 그만큼만 고침

### REQ-004 파티 쓰기 API 분류 테스트 (SC5)

- 요구사항: `RequestMappingHandlerMapping` 에서 GET이 아니고 경로에 `{partyUuid}` 나 `{postUuid}` 가 있는 API 전부와 `POST /api/v1/posts` 를 "막힘"(부르는 사람 역할과 요청 본문) 또는 "허용(사유)"으로 분류한 표를 테스트에 둠
  - 막힘 16개: 경로 기준 15개(파티 이미지 삭제, 신청 취소(신청자), 모집글 삭제, 모집글 이미지 삭제, 파티 이름 수정, 모집글 상태 변경, 파티 이미지 업로드 PAR, 가입 신청(신청자), 수락, 강퇴, 모집글 이미지 업로드 PAR, 파티 정보 수정, 파티 이미지 확인, 공지 수정, 모집글 수정) + 모집글 작성(새 키). 근거: `PostService.validatePostCreatable` 이 파티장 확인 → `requireNotCompleted()` → 한 파티 한 모집글 검사 순서라, 이미 모집글이 있는 종료된 파티에서도 409 `PARTY_COMPLETED` 가 먼저(코드 변경 없음)
  - 대상이 있는 API의 대상: 수락은 자동 거절된 신청자, 강퇴는 JOINED인 일반 멤버, 신청 취소와 가입 신청은 자동 거절된 신청자 본인이 호출, 모집글 작성은 종료된 파티 uuid와 유효한 본문
  - 허용 5개: 완료(재호출 성공), 파티 원본 이미지 다운로드 PAR(읽기), 거절(대상 없음, 재시도 성공), 나가기, 모집글 원본 이미지 다운로드 PAR(읽기)
- 수용 기준: 뽑은 목록 = 막힘 ∪ 허용, 둘은 겹치지 않음(새 쓰기 API가 분류 없이 생기거나 사라진 API가 표에 남으면 실패). 막힘 API는 원래 부를 수 있는 사람(파티장용은 파티장, 신청자용은 자동 거절된 신청자)이 종료된 파티에 부르면 409 `PARTY_COMPLETED`
- 수용 테스트 ID: AT-004
- 테스트: AT-003과 같은 새 클래스의 별도 `Given`. 목록 추출은 `OpenInViewExclusionTest.routes` 와 같은 방식(그 테스트는 다른 것을 확인하므로 고치지 않음)

### REQ-005 계획서 삭제 뒤에도 종료된 파티의 스냅샷 공개 유지 (SC6)

- 요구사항: `PostRepository.detachPlan` 을 한 문장 bulk UPDATE로 유지하되, 모집글의 파티가 종료됐으면 `isPlanPublic` 을 그대로 두고 아니면 지금처럼 null: `UPDATE Post p SET p.plan = null, p.isPlanPublic = CASE WHEN EXISTS (SELECT pa.id FROM Party pa WHERE pa.id = p.party.id AND pa.progressStatus = :completed) THEN p.isPlanPublic ELSE null END WHERE p.plan = :plan`
  - 한 문장으로 두는 이유: UPDATE 안의 읽기는 최신 커밋을 보므로, 삭제 트랜잭션이 시작된 뒤 커밋된 종료도 반영됨(따로 SELECT하면 REPEATABLE READ 스냅샷이라 놓침). 파티 행은 기본키로 한 줄씩만 읽힘
  - `PlanService.deletePlan` 의 순서(파티 → 모집글)와 호출은 그대로, 인자만 추가
  - 읽기 경로는 바꾸지 않음. 근거: 세 경로 모두 종료된 파티면 `post.plan` 이나 `party.plan` 을 보지 않고 스냅샷과 공개 여부만 봄. 파티 상세는 `PartyService.readPlanSnapshot` → `resolveSnapshotView`(주인 또는 `canViewPartyPlan`), 파티 계획서 조회는 `resolvePartyPlan`(종료면 스냅샷) → `validatePartyPlanAccess`, 모집글 응답은 `PostService.resolvePlanView`(`isPlanPublic` 확인 → `resolvePlanBase` 가 종료면 스냅샷)
- 수용 기준: 종료된 파티(모집글 계획서 공개)에 연결된 계획서를 주인이 지운 뒤, 파티원이 아닌 사용자가 파티 상세의 스냅샷, 파티 계획서 조회, 모집글 응답의 계획서를 삭제 전과 같게 받음. 진행 중 파티의 모집글은 삭제 뒤 `isPlanPublic` 이 null이고 계획서가 안 보임
- 수용 테스트 ID: AT-005
- 테스트: 새 dockerTest `plan/PlanDeleteCompletedPartyDockerTest`(MySQL, 서비스 수준, `SharedMySql`). 바뀌는 것이 MySQL에서 도는 JPQL bulk UPDATE라 H2 통과는 근거가 안 됨. 계획서 삭제를 실제 DB에 돌리고 세 조회를 확인하는 기존 테스트가 없음. `PlanServiceTest` 의 deletePlan 목 검증은 인자가 바뀐 만큼 고침
  - `PartyAggregateDeadlockDockerTest` 는 deletePlan을 쓰므로 함께 돌려 깨지지 않는지 확인(고치지 않음)

### REQ-006 규칙 파일 갱신

- 요구사항: `.claude/rules/party.md` 의 "reject/cancel: application lock only" 문장을 "reject는 신청 잠금만, cancel은 파티 → 신청(종료를 보려고, 수락과 같은 순서)"으로, "COMPLETED parties are read-only except leaving" 문장을 허용 목록과 세 경로 동작에 맞게, `requestJoinParty` 문장에 종료 검사 순서를 반영. `.claude/rules/post-plan.md` 의 detach 문장에 "종료된 파티의 모집글은 `isPlanPublic` 유지"를 더하고, "`isPlanPublic` 은 파티에 계획서가 없으면 null" 불변식 문장에 "계획서가 지워진 종료된 파티의 모집글은 예외"를 더함. `Party.requireNotCompleted` 의 주석("leaving is the only write allowed")을 사실에 맞게 고침
- 수용 기준: 위 문장들이 새 동작과 일치(리뷰로 확인), `LineReferenceConventionTest` 통과
- 수용 테스트 ID: AT-006
- 테스트: 기존 `LineReferenceConventionTest` 그대로(문서 내용은 테스트 대상 아님)

### REQ-007 노션 프론트 공유 문서 갱신 (SC7)

- 요구사항: 노션 태스크 276 "API 문서 정리" 본문에 에러 코드 표 위치(Swagger 첫 화면), 종료된 파티 규칙 요약, 세 경로의 바뀐 응답(이전 → 이후)을 적음(머지 뒤). 프론트 공유 문서는 손대지 않음(사람 결정, SC7 못 채움으로 result.md 에 남김)
- 수용 기준: 페이지를 다시 읽어 세 항목이 있음
- 수용 테스트 ID: AT-007
- 테스트: 코드 테스트 없음(외부 문서). 쓰기 뒤 `notion-fetch` 로 확인한 결과를 `result.md` 에 남김

### REQ-008 전체 검증 (SC8)

- 수용 기준: `./gradlew test build` 통과(`mortar gate`). 바뀐 경로를 고정하는 dockerTest는 로컬에서 `./gradlew dockerTest --tests` 로 실행: AT-005, `PartyAggregateDeadlockDockerTest`(계획서 삭제), `CompletionJoinRaceDockerTest`, `JoinRequestRaceDockerTest`(가입 신청), `PartyApplicationLockFreshReadDockerTest`, `WithdrawalApproveRaceDockerTest`(취소의 새 파티 잠금과 같은 신청 잠금 경로). 취소를 쓰는 `UserPartyLostUpdateIntegrationTest` 는 `src/test` 라 gate에서 돎. 전체 dockerTest는 CI merge_group에서
- 수용 테스트 ID: AT-008
- 테스트: gate

## 확정 인터페이스

### API 시그니처·DTO

- API 경로, 요청, 응답 DTO 변경 없음. 바뀌는 것은 종료된 파티에서 세 경로의 에러 코드(REQ-003)와 `/v3/api-docs` 의 `info.description` 내용
- 새 `com.dogGetDrunk.meetjyou.config.ApiErrorDocs`(object): `fun description(): String`(전체 마크다운), 행 생성 `internal fun row(name: String, status: Int, message: String): String`
- `PostRepository.detachPlan(plan: Plan, completed: PartyProgressStatus): Int`(종료 상태를 파라미터로 받아 JPQL에 enum 리터럴을 쓰지 않음)

### DB 스키마

- 변경 없음(migration 없음)

## 마일스톤

1. REQ-003 서비스 변경 + 단위 테스트 수정
2. REQ-005 쿼리 변경 + dockerTest
3. REQ-001, REQ-002 문서 생성 + AT-001, AT-002
4. REQ-004 분류 테스트 + AT-003
5. REQ-006 규칙 문서, gate, 검증
6. REQ-007 노션(사람 확인 뒤)
