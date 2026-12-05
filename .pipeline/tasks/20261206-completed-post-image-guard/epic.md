<!-- agent-pipeline:epic 20261206-sprint103-fe-feedback v1 -->

# 에픽: 스프린트 103 프론트 공유 문서 피드백 반영

- 에픽 키: `20261206-sprint103-fe-feedback`
- 기준 코드: `origin/main` `f7ed2b8` (2026-12-06, PR #339까지)
- 출처: 백엔드→프론트 공유 문서 "스프린트 103 API 변경 공유"(로컬 `/Users/serendipity/Downloads/sprint103-backend-to-frontend.md`, 노션 같은 제목 페이지)를 항목별로 사람과 검토(2026-12-06)하며 나온 피드백 중 코드 수정이 필요한 것

## 문제

- 문서 검토 중 서버 동작이 팀 결정, 기능정의서, 프로젝트 오류 규칙과 어긋나는 곳이 확인됨
  - 완료된 파티의 쓰기는 모두 409 `PARTY_COMPLETED` 로 막는다는 규칙인데, 모집글 이미지 업로드 주소 발급과 삭제만 파티장 여부만 보고 통과함 (`PostService.assertCurrentUserIsPostHost`)
  - 파티장이 파티원이 있는 파티를 직접 지우는 API(`DELETE /parties/{partyUuid}`)가 관리자 전용도 아니고 알림도 없음. 현행 채팅 기능정의서에는 파티 삭제 기능 자체가 없고, 팀 논의도 혼자 남은 파티장의 자동 삭제만 다룸
  - 목록의 없는 정렬 필드(클라이언트 입력 오류, 400)마다 서버 장애용 디스코드 알림이 나감 (`GlobalExceptionHandler.handleSortFailure`)
  - 밀려난 옛 약관 본문 요청이 400 `INACTIVE_TERMS_ACCESS`. 형식은 맞고 "지금 상태에서 불가"한 요청이라 프로젝트 규칙(상태 거부 = 409)과 어긋남
  - 모집글 조회 응답에는 `partyName` 이 있는데 생성, 수정 응답에는 없음
  - 파티원에게 보이는 잘린 계획서의 일차 번호가 "계획서와 파티가 겹치는 첫날"을 1로 매김. 사람 결정은 "파티 첫날 = Day1" (예: 파티 12/20~12/24, 계획서 12/22~12/26 → Day3~5여야 하는데 Day1~3) (`PlanPartyWindow.cut`)
  - 같은 신청 시각 값이 응답마다 `requestedAt`, `appliedAt`, `joinedAt` 으로 다르게 나가고, 파티 멤버 목록과 내 파티 목록의 `joinedAt` 은 이름과 달리 신청 시각. 파티별 대기 목록은 정렬이 없음 (`UserPartyRepository.findAllWithUserByPartyUuidAndMemberStatus`)
  - 사람 결정 "모집글 대표자는 따로 없고 현재 파티장은 수정, 삭제 권한만 가짐"과 달리, 현재 파티장이 없는 모집글은 조회 응답의 `author` 에 처음 쓴 사람을 대신 넣고 경고 로그를 남김 (`PostService.fallbackToAuthor`). 이 상태는 실제로 생김: 완료된 파티의 파티장이 나가면 역할은 HOST로 남고 상태만 LEFT가 되어 "현재 파티장(HOST + JOINED)"이 없어짐(`.claude/rules/party.md` 나가기 규칙). 그 함수의 주석 "지금 데이터로는 도달 불가"는 틀림

## 의도

- 위 어긋남을 각각 독립된 작은 변경으로 고치고, 모든 변경이 머지된 뒤 프론트 공유 문서와 노션 페이지의 `수정 예정` 표시를 지워 서버 동작과 일치시킴

## 기준

| id | 기준 | 담당 태스크 |
|---|---|---|
| G1 | 완료된 파티의 모집글 이미지 업로드 주소 발급과 이미지 삭제가 파티장 확인 뒤 409 `PARTY_COMPLETED` 로 거부됨. 파티장이 아니면 여전히 403이 먼저 | completed-post-image-guard |
| G2 | `DELETE /parties/{partyUuid}` 가 더 이상 파티를 지우지 않음(엔드포인트 제거). 혼자 남은 파티장의 나가기와 회원 탈퇴의 자동 삭제는 그대로 동작함 | disable-party-delete-api |
| G3 | 요청에 `sort` 가 있어 400으로 답하는 정렬 오류는 디스코드 알림을 보내지 않음. 요청에 `sort` 가 없는 같은 오류(서버 결함, 500)는 알림을 유지함. 두 경우 모두 테스트로 확인 | error-response-cleanup |
| G4 | 밀려난 옛 약관 버전의 본문 요청이 400이 아니라 상태 거부 코드(409, 착수 때 404와 비교해 확정)로 답함. 현재와 시행 예정 버전의 본문 발급은 그대로 | error-response-cleanup |
| G5 | 모집글 생성, 수정 응답에 조회 응답과 같은 `partyName` 이 들어감 | post-write-party-name |
| G6 | 소유자가 아닌 사람에게 보이는 잘린 계획서의 `dayNum` 은 파티 첫날(KST)을 1로 매기고, 응답의 시작일과 일차 번호가 같은 기준을 따름(시작일 + `dayNum` - 1 = 그 마커의 날짜). 대상 경로: 파티 계획서 조회, 모집글 응답의 계획서, 파티 상세 스냅샷. 위임 사본은 새 파티장 소유의 계획서라 자기 시작일 기준 번호를 유지함. 계획서가 파티보다 먼저 시작하는 경우는 지금과 결과가 같음 | plan-day-from-party-start |
| G7 | 신청 시각을 내보내는 응답 필드(대기 목록, 받은 신청, 보낸 신청, 파티 멤버 목록, 내 파티 목록, 가입 요청 알림 데이터)의 이름이 하나로 통일되고, 그 이름이 합류 시각으로 읽히지 않음. 이름은 intent에서 확정하고 JSON 키를 테스트로 고정. 엔티티 필드, DB 칼럼, 기존 정렬 키(`sort=joinedAt`)는 바꾸지 않음. 파티별 대기 목록은 정렬 순서가 정해져 있고 다른 호출자의 순서는 그대로 | application-time-naming |
| G8 | 현재 파티장이 없는 모집글(완료 후 파티장이 나간 경우)의 조회 응답(`GET /posts`, `GET /posts/{postUuid}`, 작성자별 목록)이 처음 쓴 사람을 대표자처럼 보여주지 않고 정해진 형태로 답하며, 경고 로그를 남기지 않음. 목록과 단건 두 조회 방식 모두 테스트로 확인. 생성, 수정 응답은 현재 파티장이 요청자라 그대로. 그 모집글은 누구의 "내 모집글" 목록에도 나오지 않음(현행 유지) | hostless-post-author |

## 범위 밖

- 서버 계획서 메모(`Plan.memo`) 제거: 프론트의 기기 로컬 메모 구현 일정에 묶여 있어 에픽 밖 별도 태스크(`20261206-remove-plan-memo`, plan-day-from-party-start 뒤)로 진행. 프론트 준비 시점에 등록
- 실제 합류 시각 저장: 지금 따로 저장하지 않아 새 칼럼(마이그레이션)이 필요함. G7은 이름만 바로잡음. 필요하면 팀 결정 뒤 별도 태스크
- 팀 회의 안건으로 넘긴 것: 모집글 파티장 병기 표시(FE-31), 계획서 연결 시 사본 제안(FE-32), 장소 메모 읽기 권한(FE-36), 파티원 있는 파티의 직접 삭제 기능 필요 여부(FE-37), 계획서 없는 파티의 공지 진입(FE-38)
- 프론트, 디자인 작업과 기능정의서 갱신
- 문서 전용 피드백(미기재 사실 추가, 팀 확인 항목 추가)은 로컬 문서에 이미 반영함

## 사람이 내린 결정 (구현의 전제)

- 2026-12-06: 완료된 파티의 모집글 이미지도 409로 막음
- 2026-12-06: 파티 직접 삭제 API는 현행 정의서에 없고 관리자 전용도 아니므로 비활성화. 파티원 있는 파티 삭제 여부는 팀 결정(FE-37)
- 2026-12-06: 잘못된 `sort` 400의 디스코드 알림 제거
- 2026-12-06: 밀려난 약관 오류 코드 수정
- 2026-12-06: 모집글 생성, 수정 응답에도 `partyName`
- 2026-12-06: 잘린 계획서는 파티 첫날을 Day1로. 응답 시작일도 파티 첫날(시작일 + `dayNum` - 1 = 마커 날짜). 위임 사본은 자기 시작일 기준 번호 유지
- 2026-12-06: 신청 시각 필드명을 의미에 맞게 통일하고 대기 목록에 정렬
- 2026-12-06: 모집글 대표자는 따로 없음. 완료 후 파티장이 나간 파티의 모집글이 누구의 목록에도 없는 것은 정상
- 2026-12-06: 에픽으로 진행, 계획서 메모 제거만 에픽 밖. 프론트 공유 문서(로컬, 노션)는 코드 수정 뒤 최종본 반영

## 착수 때 각 태스크 intent에서 사람이 정할 것

- disable-party-delete-api: 서비스 메서드까지 지울지(그 메서드로 교착을 재현하던 테스트 시나리오도 삭제) 엔드포인트만 지울지. 앱이 이 API를 쓰지 않는다는 프론트 확인을 머지 조건으로 둘지
- error-response-cleanup: 밀려난 약관을 409와 404 중 무엇으로
- application-time-naming: 통일할 이름, 앱 호환 방식(새 필드 병행 후 옛 필드 제거 / 한 번에 교체), 대기 목록 정렬 기준과 방향
- hostless-post-author: 현재 파티장이 없을 때 `author`, `authorUuid` 의 응답 형태(`null` 허용 등)와 앱 계약 변경 처리

## 태스크와 관계

| 태스크 키 | 피드백 | 크기 | 목표 | 선행 |
|---|---|---|---|---|
| `20261206-completed-post-image-guard` | FE-13 | S | G1 | 없음 |
| `20261206-disable-party-delete-api` | FE-03 | M | G2 | 없음 |
| `20261206-error-response-cleanup` | FE-17, FE-22 | S | G3, G4 | 없음 |
| `20261206-post-write-party-name` | FE-20 | S | G5 | 없음 |
| `20261206-plan-day-from-party-start` | FE-34 | M | G6 | 없음 |
| `20261206-application-time-naming` | FE-15 | M | G7 | 없음 |
| `20261206-hostless-post-author` | FE-19 | S | G8 | 없음 |

- 선행 없음: 일곱 모두 서로의 결과를 기다리지 않음. 저장소당 자동 시작 상한 4라 등록 순서대로 시작
- disable-party-delete-api가 M인 이유: 엔드포인트만이 아니라 그 서비스 메서드를 쓰는 단위 테스트, 교착 재현 테스트 두 개, 규칙 문서 네 곳을 함께 정리해야 함
- error-response-cleanup은 두 피드백을 묶음: 둘 다 오류 응답 처리이고 각각 한두 줄이라 PR을 나눌 이득이 없음

## 공유 인터페이스

- `ErrorCodeStatusTest` 표: error-response-cleanup이 약관 코드 상태를 바꾸면 그 표를 함께 고침. 다른 태스크는 새 오류 코드를 만들지 않음(G1은 기존 `PARTY_COMPLETED` 재사용)
- 같은 파일을 여러 태스크가 다른 곳에서 고침(로직은 겹치지 않음, 머지 충돌만 가능)
  - `post/PostService.kt`: completed-post-image-guard(이미지 권한 검사), post-write-party-name(생성, 수정 응답 생성), hostless-post-author(대표자 대체)
  - `party/PartyService.kt`: disable-party-delete-api(`deleteParty`), plan-day-from-party-start(파티 계획서, 스냅샷), application-time-naming(대기 목록, 보낸 신청, 가입 요청 알림 데이터)
  - `.claude/rules/party.md`: disable-party-delete-api(네 곳)
  - `.claude/rules/post-plan.md`: completed-post-image-guard(완료된 파티 쓰기), plan-day-from-party-start(일차 번호 규칙), hostless-post-author(대표자 대체 규칙)
- Flyway: 이 에픽의 태스크는 마이그레이션이 필요 없음(최신 `V54`). 필요해지면 그 태스크 intent에서 사람에게 알리고, 머지 전 확인(머지 = 운영 배포 + Flyway)

## 태스크별 예상 변경 위치

- completed-post-image-guard: `post/PostService.kt` (`assertCurrentUserIsPostHost`: 파티장 확인 뒤 `requireNotCompleted`, 잠금 없음. 파티 이미지 확정과 같은 수준), 이미지 컨트롤러 테스트, `.claude/rules/post-plan.md`
- disable-party-delete-api: `party/PartyController.kt` (`deleteParty`), `party/PartyService.kt` (`deleteParty`), `src/test/.../party/DeletePartyTest.kt`, `src/dockerTest/.../party/PartyAggregateDeadlockDockerTest.kt` (삭제를 상대로 둔 시나리오), `src/dockerTest/.../party/PostUpdatePartyCompleteDeadlockDockerTest.kt` (`PARTY_DELETE` 작성자), `party/PartyBulkDeleter.kt` (주석), `.claude/rules/party.md` (잠금 목록, 교착 메모, 이미지 정리 이벤트, "삭제 순서를 두 곳에서 맞춤"), `src/gatling/.../FullApiScenarioSimulation.java` (주석)
- error-response-cleanup: `common/exception/GlobalExceptionHandler.kt` (`handleSortFailure`), `GlobalExceptionHandlerTest`, `SortParameterIntegrationTest`, `common/exception/ErrorCode.kt` (`INACTIVE_TERMS_ACCESS`), 예외 클래스의 부모(지금 입력 오류 계열), `ErrorCodeStatusTest`, `TermsServiceTest`, `.claude/rules/terms.md`
- post-write-party-name: `post/dto/CreatePostResponse.kt`, `post/dto/UpdatePostResponse.kt`, 그 생성 코드
- plan-day-from-party-start: `plan/PlanPartyWindow.kt` (`cut`, `renumber`), 위임 사본(`plan/PlanCopy.kt`, `party/PartyPlanHandover.kt`)이 자기 번호를 유지하도록, `.claude/rules/post-plan.md` (일차 번호 규칙)
- application-time-naming: `party/dto/` (대기 목록, 보낸 신청, 파티 멤버 목록, 내 파티 목록 응답), `notificationcenter/NotificationCenterService.kt` 와 그 응답, `party/PartyService.kt` (가입 요청 알림 데이터), 대기 목록 정렬(공용 조회 쿼리는 채팅, 멤버 목록도 써서 건드리지 않음)
- hostless-post-author: `post/PostService.kt` (`fallbackToAuthor` 와 그 호출부, 틀린 주석), `post/dto/GetPostResponse.kt`, `.claude/rules/post-plan.md`

## 확인한 전제 (실제 실행, `origin/main` `f7ed2b8`)

1. 파티 직접 삭제 서비스(`PartyService.deleteParty`)를 부르는 운영 코드는 컨트롤러 하나뿐이고, 테스트는 단위 테스트 1개와 교착 재현 테스트 2개가 부름 → 자동 삭제는 `PartyBulkDeleter` 경로라 영향 없음. 메서드를 지우면 그 테스트들을 함께 정리해야 함
   - `git grep -n "deleteParty(" origin/main -- 'src/main/**'` → `PartyController.kt:186-187`, `PartyService.kt:559` 만
   - `git grep -n "\.deleteParty(" origin/main -- 'src/test/**' 'src/dockerTest/**'` → `DeletePartyTest.kt` 5곳, `PartyAggregateDeadlockDockerTest.kt:341`, `PostUpdatePartyCompleteDeadlockDockerTest.kt:169`
2. 모집글 이미지 업로드와 삭제는 모두 같은 검사 하나(`assertCurrentUserIsPostHost`)를 거침 → 그 한 곳에 완료 검사를 넣으면 G1이 두 경로에 함께 적용
   - `git grep -n "assertCurrentUserIsPostHost" origin/main -- 'src/main/**'` → `OracleObjectStorageController.kt:86`, `:121`, 정의 `PostService.kt:186`
3. 소유자 아닌 사람의 일차 번호는 `PlanPartyWindow.cut` 한 곳에서 정해지고 네 경로가 모두 그것을 씀 → G6은 한 함수 변경으로 세 조회 경로에 적용되고, 위임 사본은 따로 다뤄야 함
   - `git grep -n "PlanPartyWindow\.\(cut\|forViewer\)" origin/main -- 'src/main/**'` → `PartyService.kt:102`(파티 계획서), `:124`(스냅샷), `PostService.kt:359`(모집글), `PartyPlanHandover.kt:40`(위임 사본)

## 확인하지 않은 가정

- 앱이 `DELETE /parties/{partyUuid}` 를 지금 호출하지 않음(호출 중이면 제거 즉시 앱 기능이 깨짐). 서버 저장소로는 확인 불가. 프론트 문서에 "쓰고 있으면 알려 달라"고 적어 둠
- G7, G8의 응답 필드 변경을 앱이 같은 시기에 따라올 수 있음
- 밀려난 약관 오류 코드(`INACTIVE_TERMS_ACCESS`)에 앱이 특별히 분기하지 않음
- 이미 저장된 완료 스냅샷은 전체 계획서를 담고 읽을 때 자르므로, G6 변경이 저장 데이터 보정 없이 적용됨
- 이미 만들어진 위임 사본은 자기 시작일 기준 번호라 G6과 충돌하지 않음

## 반박 결과

- 대화를 모르는 읽기 전용 에이전트 1회 실행 (2026-12-06). 지적 11건, 처리는 아래와 같음
  1. 수용: 파티 직접 삭제 서비스를 테스트 파일 세 개(단위 1개, 교착 재현 2개)가 부르고, 규칙 문서 네 곳과 주석 두 곳이 그것을 가리킴 → 전제 1, 변경 위치, 크기(S→M), intent 결정(메서드까지 지울지)에 반영. 직접 확인(`git grep` 결과 위와 같음)
  2. 수용: 생성, 수정 응답은 현재 파티장 본인이 요청자라 대표자 대체에 닿지 않고, 대체는 조회 응답에만 있음 → hostless-post-author의 선행 제거, 변경 위치를 조회 응답으로 정정, 크기 M→S
  3. 수용: 파티장 없는 상태가 실제로 생기는지 근거가 필요함 → 완료된 파티의 파티장 나가기 규칙(역할 HOST 유지, 상태 LEFT)으로 문제에 근거 추가, 틀린 주석을 변경 위치에 추가, G8에 대상 경로와 두 조회 방식 테스트 명시. 주석은 직접 확인(`PostService.kt:322-323`)
  4. 수용: 위임 사본은 저장되는 새 계획서라 번호를 파티 기준으로 바꾸면 자기 시작일과 어긋남. 응답 시작일과 일차 번호의 기준이 다르면 날짜 계산이 틀림 → G6에서 사본 제외, 시작일과 번호의 일치를 기준에 넣음. 이에 따라 "응답 시작일" 결정은 intent 질문에서 빠지고 에픽 승인 때 사람에게 확인
  5. 조치 없음: 다른 일차 번호 계산 경로 없음 확인
  6. 수용: 엔티티 필드명을 바꾸면 정렬 키와 칼럼까지 바뀜, 가입 요청 알림 데이터와 알림센터 서비스 누락, 대기 목록 조회 쿼리는 채팅과 멤버 목록도 씀, 실제 합류 시각은 칼럼이 없음 → G7을 응답 이름만으로 한정, 대상 응답 명시, 공용 쿼리 비변경, 합류 시각 저장은 범위 밖
  7. 수용: `TermsServiceTest` 와 `.claude/rules/terms.md` 도 400을 고정함, 정렬 알림 테스트 대상 → 변경 위치에 추가. 예외 부모 클래스는 상태를 고정하지 않음 직접 확인(`InvalidInputException` 은 `ErrorCode` 를 그대로 넘김)
  8. 수용: 이미지 검사는 잠금 없이 파티장 확인 뒤 완료 검사 → 변경 위치에 명시
  9. 수용: 같은 파일 충돌 범위 → 공유 인터페이스에 파일별로 적음
  10. 조치 없음: 마이그레이션 불필요 확인(G7을 응답 이름으로 한정한 뒤)
  11. 일부 수용: 앱의 삭제 API 사용 여부를 머지 조건으로 둘지는 disable-party-delete-api intent에서 사람이 정함

## 감수하는 위험

- 병렬 태스크가 같은 파일(`PostService.kt`, `PartyService.kt`, 규칙 문서)의 다른 곳을 동시에 고쳐 머지 충돌 가능. 로직은 서로 다름
- 파티 직접 삭제 메서드를 지우면 그 메서드를 상대로 한 교착 재현 시나리오도 사라짐. 남은 삭제 경로(`PartyBulkDeleter`, 모집글 삭제)의 교착 보장은 기존 테스트가 계속 지킴
- 앱의 필드명 변경 대응이 늦으면 application-time-naming, hostless-post-author의 머지가 앱 배포를 기다려야 할 수 있음. 조기 신호: 각 intent에서 정한 호환 방식에 프론트가 답하지 않음
- 태스크 7개 = intent 승인 7회, PR 7개, M 세 개는 비평과 검증 각 1회

## 종료 조건 (메인 세션)

- 모든 태스크가 반영된 뒤 프론트 공유 문서(로컬)와 노션 페이지에서 이 에픽이 고친 `수정 예정` 표시를 지우고 최종 동작으로 고쳐 쓴 다음 종료 보고
