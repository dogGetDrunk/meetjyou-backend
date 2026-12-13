# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 프론트가 백엔드 레포를 보지 않고 에러를 분기할 수 있게, Swagger 첫 화면에 에러 응답 형식과 에러 코드 68개 표, 종료된 파티 규칙을 넣음. 표는 서버가 뜰 때 `ErrorCode` enum에서 만들어 코드가 바뀌면 문서도 따라 바뀜(#365)
- 종료된 파티에 대한 쓰기는 모두 409 `PARTY_COMPLETED` 로 거절됨을 확인하고 고정함(#366). 어긋나던 세 경로(가입 신청, 신청 취소, 수락)를 409로 통일하고, 파티와 모집글의 쓰기 API 21개 전부를 "막힘"과 "허용(사유)"으로 분류하는 테스트를 둠. 새 쓰기 API는 분류하기 전까지 이 테스트가 실패
- 계획서를 지워도 종료된 파티의 모집글은 공개 설정을 유지해, 외부 사용자가 종료 시점 스냅샷을 계속 봄
- 성공 기준 8개 중 7개 확인, 노션 프론트 공유 문서 갱신(SC7)은 사람 결정으로 채우지 않음(아래 남은 후속 작업)

## 변경 내용

- Swagger 설명(`config/ApiErrorDocs`, `SwaggerReleaseConfig`): 소개 → `## 에러 응답`(형식, JSON 예시, "분기는 `errorCode` 로", Spring 기본 예외 안내) → enum 선언 순서 표(칸 안 `|` 이스케이프) → `## 종료된 파티`(허용 목록과 이유, 채팅 전송 403)
- 세 경로의 응답(`PartyService`), 종료된 파티 기준:
  - 가입 신청: 모집 마감 409 `PARTY_RECRUITMENT_CLOSED` 또는 재신청 규칙 → 409 `PARTY_COMPLETED`(파티 잠금 직후 종료 검사)
  - 신청 취소: 자동 거절된 신청자 409 `PARTY_JOIN_CANCEL_NOT_ALLOWED`, 신청 없음 404 → 409 `PARTY_COMPLETED`. 파티 잠금을 먼저 잡아(수락과 같은 파티 → 신청 순서라 새 교착 없음) 트랜잭션 시작 뒤 커밋된 종료도 봄
  - 수락: 자동 거절된 신청, 신청 없음, 나간 멤버 404 → 409 `PARTY_COMPLETED`. 이미 JOINED 멤버의 수락 재시도는 종료 검사보다 먼저 성공 처리
  - 진행 중 파티의 응답은 그대로(모집 마감은 409 `PARTY_RECRUITMENT_CLOSED`, 없는 파티의 취소는 404)
- 계획서 삭제(`PostRepository.detachPlan`): 모집글 `isPlanPublic` 을 지울지 같은 UPDATE 안의 상관 서브쿼리로 파티 종료 여부를 보고 정함. 미리 읽고 판단하면 그 사이 커밋된 종료를 놓침
- `Party.requireNotCompleted` 주석, `.claude/rules/party.md`, `.claude/rules/post-plan.md` 를 새 동작에 맞춤
- 테스트 수(base와 비교, 없으면 0): 추가 20, 고침 6, 합침 0, 삭제 0
  - 추가: `ApiErrorDocsIntegrationTest` 4, `CompletedPartyWriteIntegrationTest` 11, `PlanDeleteCompletedPartyDockerTest` 2, `CancelJoinRequestTest` 3(파티 잠금이 신청 읽기보다 먼저, 종료된 파티, 없는 파티)
  - 고침: `CancelJoinRequestTest` 기존 4(공유 `beforeEach` 에 파티 잠금 목 추가), `CompletionJoinRaceDockerTest` 1(진 가입 신청의 기대 예외가 모집 마감 → 종료된 파티), `PlanServiceTest` 1(`detachPlan` 인자)
- 회귀 확인: 새 HTTP 테스트를 바꾸기 전 `PartyService` 로 돌리면 5개 실패, 계획서 삭제 테스트를 공개 설정을 지우는 UPDATE로 돌리면 실패(둘 다 확인 뒤 원복)

## 비평 결정

- 1라운드, 같은 벤더(Claude Opus, 다른 벤더 사용 불가), 6개 모두 수용
  - 가입 신청과 완료 경합 dockerTest의 기대 예외를 바꾸고 로컬 실행 목록에 넣음(C-r1-01)
  - 같은 `Idempotency-Key` 모집글 작성 재시도가 종료된 파티에서도 성공함을 테스트로 고정(C-r1-03)
  - `isPlanPublic` 불변식 규칙 문장 수정(C-r1-04), 나간 멤버 수락 404 → 409 사례 추가(C-r1-05), 대상이 있는 API의 호출 대상 명시(C-r1-06), 모집글 작성 검사 순서 근거 기록(C-r1-02)

## 구현 후 검증

- 1라운드(커밋 `fa6788e`): `No defects found.` 후속 2건. 규칙 파일 첫 문장 "나가기만 허용"이 낡음 → 고침. spec 허용 목록에 계획서 삭제 누락 → spec 수정
- 2라운드(커밋 `6316895`, 1라운드 뒤 규칙 문장 수정): `No defects found.` 후속 1건(아래 남은 후속 작업)
- 실행 실패와 재시도 없음

## gate 근거

- 최종: `20261213T154146Z-bf7c066b`, 2026-12-13T15:41:46Z, 3.7초, 커밋 `b5abe59`, exit 0. 마지막 코드 변경이 규칙 문서뿐이라 Gradle `test` 가 up-to-date
- 전체 테스트 실행: `20261213T153536Z-bd09cc65`, 2026-12-13T15:35:36Z, 137.7초, 커밋 `68dd5f7`, 테스트 1301개 실패 0 건너뜀 0(검증 미완료로 exit 2)
- 앞선 실패 3회: detekt 13건(긴 줄, 생성자 인자 수, `cancelJoinRequest` throw 수) → 수정. 그다음 2회는 증분 컴파일이 만든 빈 `META-INF/meetjyou.kotlin_module`(24바이트)이 빌드 캐시에 저장돼 최상위 함수(`toCompanionSpec`, `MAX_BATCH_ACCOUNTS`)를 못 찾은 것 → `--rerun-tasks` 로 다시 컴파일해 캐시 항목을 덮어씀
- 로컬 dockerTest(MySQL, gate 밖): `PlanDeleteCompletedPartyDockerTest` 2, `PartyAggregateDeadlockDockerTest` 3, `CompletionJoinRaceDockerTest` 2, `JoinRequestRaceDockerTest` 3, `PartyApplicationLockFreshReadDockerTest` 2, `WithdrawalApproveRaceDockerTest` 3, 모두 통과

## 핵심 결정과 기각한 대안

- 표는 Swagger에 enum에서 자동 생성, 노션엔 위치 안내만. 기각: 노션 표 직접 관리(코드와 어긋나도 알 수 없음), 노션 API 자동 동기화(토큰 시크릿, 머지마다 외부 쓰기)
- 종료된 파티는 `PARTY_COMPLETED` 하나로 통일, 이미 이뤄진 상태의 재시도는 성공 유지. 기각: 경로마다 다른 코드를 문서로만 설명(프론트가 경우의 수를 다 외워야 함)
- 분류 테스트는 실제 라우트 목록(`RequestMappingHandlerMapping`)을 읽어 막힘과 허용 표와 비교. 기각: 손으로 쓴 목록만 검사(새 API를 놓침)
- 신청 취소에 파티 잠금 추가. 기각: 신청 잠금만으로 종료 확인(REPEATABLE READ에서 트랜잭션 시작 뒤 커밋된 종료를 못 봄)
- 계획서 삭제 시 종료 여부는 UPDATE 안에서 판단. 기각: 삭제 전 파티를 읽어 분기(경합 창)
- 채팅 전송은 지금처럼 403 `CHATROOM_ACCESS_DENIED` 로 두고 문서화만(민석, "추천대로")

## 남은 후속 작업

- **SC7 못 채움(사람 승인)**: 노션 프론트 공유 문서는 갱신하지 않음. 민석 결정 "태스크 276 본문에만" / "276에만, 기준 미충족 감수"(2026-12-14). 대신 머지 뒤 태스크 276 "API 문서 정리" 본문에 에러 코드 표 위치, 종료된 파티 규칙, 세 경로의 바뀐 응답을 적음. 머지 = 운영 배포라 설치된 앱은 세 경로에서 404나 모집 마감 대신 409 `PARTY_COMPLETED` 를 받기 시작함. 프론트에 따로 알릴지는 민석 판단
- 검증 2라운드 후속: `.claude/rules/party.md` 의 종료된 파티 항목 첫 문장이 "exceptions listed below"라고 하지만 예외는 같은 항목 뒤쪽에 있음(문구만, 규칙 변화 없음)
- 노션 보드 태스크 276 상태 변경은 하지 않음(필요하면 따로 확인)
