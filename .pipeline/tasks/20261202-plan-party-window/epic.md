<!-- agent-pipeline:epic 20261202-party-first-withdrawal v1 -->

# 에픽: 파티 중심 전환과 탈퇴 규칙 (스프린트 103 + 노션 233)

- 에픽 키: `20261202-party-first-withdrawal`
- 기준 코드: `origin/main` `096b606` (2026-12-02)
- 출처: 팀 노션 "작업" 보드, 스프린트 103의 내 태스크 258, 259, 260, 261, 233

## 문제

- 82주차 회의와 12/2 결정으로 파티, 모집글, 계획서, 탈퇴 규칙이 한꺼번에 바뀜. 서버는 아직 이전 규칙 그대로임
  - 파티는 모집글 생성 안에서만 만들어짐 (파티 생성 API는 주석 처리)
  - 모집글 수정, 삭제, 모집 상태 변경 권한이 작성자 기준 (`PostService.assertIsAuthor`)
  - 파티장이 파티를 나가면 거절 (`HostLeaveNotAllowedException`), 회원 탈퇴는 파티 멤버십을 안 건드림
  - 소유자 아닌 사람이 계획서 전체와 메모를 그대로 봄. 파티 상세의 완료 스냅샷은 파티원이 아닌 로그인 사용자에게도 내려감
  - 탈퇴 표시는 완전 탈퇴(`PURGED`)만 가림, 파티 완료는 대기 신청을 처리하지 않음, 완전 탈퇴 정리는 신청과 계획서를 안 지움
- 다섯 보드 태스크가 같은 모델(파티, 모집글, 계획서, 멤버십)을 고치고 서로 선후가 있어 한 묶음으로 관리가 필요함

## 의도

- 파티를 중심 개념으로 바꾸고(파티가 먼저, 모집글은 선택), 그 위에서 파티장 자동 위임과 회원 탈퇴 규칙을 완성함
- 파티에서 보이는 계획서 범위(기간, 메모)를 12/2 결정대로 좁힘
- 첫 배포 전에 끝냄 (나중에 하면 공사가 커진다는 82주차 합의)

## 기준

| id | 기준 | 담당 태스크 |
|---|---|---|
| G1 | 모집글 없이 파티를 만들 수 있고, 모집글은 이미 있는 파티에 현재 파티장만 붙여 쓸 수 있음(파티장이 아닌 사람의 작성은 거절). 파티 없는 모집글은 만들 수 없음 | party-first-creation |
| G2 | 정원, 일정, 지역의 기준은 파티임. 모집글 수정이 파티의 이 값들을 바꾸지 않음 | party-first-creation |
| G3 | 모집글 수정, 삭제, 모집 상태 변경 권한은 작성자가 아니라 현재 파티장 기준임 | party-first-creation (권한 기준 변경), host-auto-delegation (위임 직후 새 파티장은 가능하고 전 파티장은 거절됨을 테스트로 확인) |
| G4 | 파티장이 진행 중인 파티를 나가면 가장 먼저 수락된 파티원이 자동으로 파티장이 됨. 대기 중 신청은 그대로 남고, 위임 알림은 새 파티장에게만 감. 파티장 혼자인 파티는 삭제되고 대기 신청자에게 푸시가 감. 종료된 파티는 위임 없이 탈퇴만 됨(지금은 종료된 파티의 탈퇴 자체가 거절됨) | host-auto-delegation |
| G5 | 위임 때 파티에 연결된 계획서는 전 파티장의 계획서 메모가 빠진 사본으로 교체되어 새 파티장 소유가 됨. 파티와 모집글의 연결은 사본을 가리키고 원본은 전 파티장에게 남음 | host-auto-delegation |
| G6 | 회원 탈퇴 신청 즉시 가입한 모든 파티(종료된 파티 포함)에서 G4, G5 방식으로 탈퇴하고, 본인이 낸 대기 중 신청은 취소됨. 탈퇴를 철회해도 파티, 파티장 자리, 신청은 돌아오지 않음 | host-auto-delegation |
| G7 | 계획서 소유자가 아닌 사람에게 내려가는 계획과 장소 목록은 파티 일정과 겹치는 날만 담음. 대상 경로: 계획서 조회, 계획서의 장소 목록 조회, 모집글 응답의 계획서(기간은 그 모집글의 파티 기준), 파티 완료 스냅샷(이미 저장된 스냅샷 포함). 예: 계획서 11/1~11/30, 파티 a 10/25~11/3 → 11/1~11/3, 파티 b 11/15~11/17 → 11/15~11/17. 소유자는 전체를 보고, 계획서 UUID로 전체를 읽는 우회 경로가 없음 | plan-party-window |
| G8 | 계획서 메모(`Plan.memo`)는 소유자 외 누구에게도 내려가지 않음. G7과 같은 경로 전부와 이미 저장된 스냅샷 포함 | plan-memo-party-notice |
| G9 | 파티 단위 공지를 저장, 조회, 수정할 수 있고 파티원이 조회함. 계획서 하나를 여러 파티에 연결해도 공지는 파티마다 따로임 | plan-memo-party-notice |
| G10 | 탈퇴 신청(유예 30일 진입) 시점부터 닉네임이 `(탈퇴한 사용자)` 로 표시됨. `UserDisplay` 를 쓰는 모든 응답에 같은 규칙. 반대 내용을 적은 규칙 문서(`.claude/rules/user.md`), `UserDisplay` 주석, 기준을 고정한 테스트도 함께 바뀜 | withdrawal-display |
| G11 | 파티가 완료되면 대기 중 신청이 자동 거절되고 신청자에게 알림이 감 | completion-auto-reject |
| G12 | 완전 탈퇴(유예 종료) 정리 때 그 회원의 남은 파티 가입 신청 기록과 파티에 연결되지 않은 계획서가 삭제됨 | purge-applications-plans |

## 범위 밖

- 스프린트 103의 나머지 내 태스크: 216(완료), 218(남은 것은 실기기 확인), 241과 244(남은 것은 공사 문의 메일과 프론트 형식 합의). 코드 변경이 없어 파이프라인 태스크가 될 수 없음
- 프론트, 디자인 작업 (파티 생성 화면, 탈퇴 팝업 문구, FAQ, 채팅 탭 이름)
- 초대 기능(링크, 닉네임 검색), 개인 메모의 앱 로컬 저장
- 장소 밑 메모(`Marker.memo`)의 공개 범위 변경: 팀 미정이라 결정 전까지 현행 유지
- 파티 상세의 스냅샷이 파티원이 아닌 사용자에게도 내려가는 것 자체를 막을지: 보드에 없는 사안이라 plan-party-window의 intent에서 사람이 정함 (기간 자르기와 메모 제거는 이 경로에도 적용)
- 운영 배포와 운영 DB 작업은 각 태스크의 머지 이후 기존 배포 흐름을 따름

## 사람이 내린 결정 (구현의 전제)

- 12/2: 파티 생성이 먼저, 모집글은 선택. 모집글은 파티 소유
- 12/2: 파티장 위임은 선택지 없이 자동, 대상은 가장 먼저 수락된 파티원. 파티 삭제 알림은 푸시
- 12/2: 계획서는 사본을 만들어 새 파티장에게 주고 연결을 사본으로 교체 ("일단 이 방향으로 구현")
- 12/2: 회원 탈퇴 신청 즉시 모든 파티 탈퇴와 대기 신청 취소, 철회해도 복구 없음 (11/24의 "완전 탈퇴 때 파티 탈퇴"를 대체)
- 12/2: 파티에서 보는 계획서는 파티 일정과 겹치는 기간만. 계획서 메모는 사생활, 공지는 파티 단위
- 11/24: 탈퇴 신청부터 닉네임만 `(탈퇴한 사용자)`, 데이터는 보존(#207의 "유예 중에는 실제 닉네임" 결정을 대체). 완전 탈퇴 때 신청, 프로필, 연결 안 된 계획서 삭제. 파티 완료 시 대기 신청 자동 거절과 알림(확정으로 보고 개발)

## 아직 열려 있는 팀 결정 (각 태스크 intent에 그대로 기록하고 사람이 정함)

- 258: 파티 하나에 모집글 여러 개 허용 여부(현재 1개), 모집글 작성자 표시(위임 뒤에도 `post.author` 는 전 파티장), 디자이너의 파티 생성 화면이 아직 없어 API 형식 미합의
- 259: 사본이 계획서 전체인지 파티 기간만인지(G7과의 관계), 장소 메모를 사본에 넣을지, 알림 문구, 수락 시각이 같은 파티원의 우선순위
- 260: 잘린 계획서의 일차 번호 기준, 겹치는 날이 없을 때 응답, 계획서가 파티 일정 일부만 덮을 때 빈 날, 이미 저장된 스냅샷을 고쳐 쓸지 읽을 때 거를지
- 261: 공지 작성과 수정 권한(파티장만 또는 파티원 모두), 공지 변경 알림, 서버의 `Plan.memo` 칸 유지 여부, 종료된 파티의 공지 수정 가능 여부
- 233 표시: 유예 중 회원의 프로필 사진 표시 여부 (`UserDisplay` 가 닉네임과 사진을 함께 정하므로 withdrawal-display의 intent 승인 전에 필요)
- 233 정리: "남은 신청 기록"에 거절, 탈퇴, 강퇴 기록이 들어가는지(강퇴 기록을 지우면 재가입 차단 근거가 사라짐), 종료된 파티에 연결된 계획서는 "연결됨"으로 보아 남기는지

## 태스크와 관계

| 태스크 키 | 보드 | 크기 | 목표 | 선행 | 보드 마감 |
|---|---|---|---|---|---|
| `20261202-plan-party-window` | 260 | M | G7 | 없음 | 12/6 |
| `20261202-plan-memo-party-notice` | 261 | M | G8, G9 | plan-party-window | 12/6 |
| `20261202-withdrawal-display` | 233 (표시 기준) | S | G10 | 없음 | 12/6 |
| `20261202-completion-auto-reject` | 233 (파티 완료 자동 거절) | M | G11 | plan-party-window | 12/6 |
| `20261202-party-first-creation` | 258 | L | G1, G2, G3(권한 기준) | 없음 | 12/13 |
| `20261202-host-auto-delegation` | 259, GitHub 이슈 #279 | L | G4, G5, G6, G3(위임 후 확인) | party-first-creation, plan-memo-party-notice, completion-auto-reject | 12/13 |
| `20261202-purge-applications-plans` | 233 (완전 탈퇴 정리) | S | G12 | host-auto-delegation | 보드는 12/6이나 선행 때문에 12/13 이후 |

- 선행 이유
  - plan-memo-party-notice ← plan-party-window: 둘 다 소유자 아닌 사람에게 내려가는 계획서 응답과 스냅샷(같은 로직)을 고침
  - completion-auto-reject ← plan-party-window: 둘 다 `completeParty` 본문을 고치는데 이 함수가 이미 30줄 상한에 가까워 나중 태스크가 헬퍼 추출을 함께 해야 함
  - host-auto-delegation ← party-first-creation: 모집글 소유 모델이 정해져야 모집글 권한 이전이 가능 (보드의 선행 관계와 같음)
  - host-auto-delegation ← plan-memo-party-notice: 사본에서 뺄 메모(`Plan.memo` 칸 유지 여부 포함)와 파티에 남길 공지의 모델이 먼저 있어야 함. 261이 먼저 끝나는 일정이라 기다리는 비용이 거의 없음
  - host-auto-delegation ← completion-auto-reject: 대기 신청을 한꺼번에 거절하고 알리는 처리를 completion-auto-reject가 기존 `rejectJoinRequest` 와 같은 규칙으로 만들고, 파티 삭제와 신청 취소가 그것을 이어 씀
  - purge-applications-plans ← host-auto-delegation: 탈퇴 신청 때 신청 취소와 계획서 연결 교체가 먼저 일어나야 "남은 신청", "연결 안 된 계획서"의 뜻이 정해짐 (보드의 233 선행 = 259와 같음)
- 처음에 동시에 시작 가능한 태스크: plan-party-window, withdrawal-display, party-first-creation
- 보드 233을 셋으로 나눈 이유: 표시 기준과 파티 완료 자동 거절은 코드가 겹치지 않고(`UserDisplay` 와 `completeParty`), 표시 기준만 사진 결정을 기다리므로 묶으면 서로를 막음. 완전 탈퇴 정리만 259를 기다림

## 공유 인터페이스

- 소유자 아닌 사람용 계획서 응답과 스냅샷 형태: plan-party-window가 기간 자르기 형태를 정하고, plan-memo-party-notice와 host-auto-delegation이 그 형태를 따름. 스냅샷 JSON 형태를 바꾸면 옛 스냅샷이 조용히 사라지므로(`deserializePlanSnapshot` 가 실패 시 null) 형태 변경은 옛 행 처리와 함께
- 모집글 권한 판정 "현재 파티장": party-first-creation이 만들고 host-auto-delegation이 위임 후 그대로 씀
- 대기 신청 일괄 거절과 알림: completion-auto-reject가 만들고 host-auto-delegation이 이어 씀. 알림은 outbox로만 발행
- 파티 탈퇴 단일 동작(파티원 탈퇴, 파티장 위임, 혼자면 삭제): host-auto-delegation이 만들고 회원 탈퇴가 모든 파티에 같은 동작을 호출. 여러 파티를 도는 처리의 잠금 순서, 반복문 안 쿼리 금지, 충돌 시 409는 그 태스크의 intent에서 정함
- Flyway 버전: 현재 최신 `V50`. 병렬 태스크가 같은 번호를 잡을 수 있으므로 번호는 각 태스크가 머지 직전 `origin/main` 기준으로 다시 맞춤
- 새 알림 종류: 알림 종류 enum과 문구 템플릿 추가가 필요하고 DB 스키마 변경은 없음

## 태스크별 예상 변경 위치

- plan-party-window: `plan/PlanService.kt`, `plan/MarkerService.kt`, `plan/dto/`, `party/PartyService.kt` (`snapshotPlan`, `getPartyByUuid`), `post/PostService.kt` (`resolvePlanResponse`), 저장된 스냅샷 처리
- plan-memo-party-notice: `plan/dto/`, `party/` (공지 엔티티, API), `db/migration`
- withdrawal-display: `user/dto/UserDisplay.kt` 와 그 테스트, `.claude/rules/user.md`
- completion-auto-reject: `party/PartyService.kt` (`completeParty`, `rejectJoinRequest` 주변), `notification/`
- party-first-creation: `party/PartyController.kt`, `party/PartyService.kt`, `post/PostService.kt`, `post/Post.kt`, `db/migration`, `.claude/rules/party.md` 와 `.claude/rules/post-plan.md` (파티는 모집글 생성으로만 만들어진다, 모집글은 작성자 소유 계획서만 연결한다는 규칙 개정)
- host-auto-delegation: `party/PartyService.kt` (`leaveParty`, `validatePartyWritable`), `userparty/`, `user/UserService.kt` (`withdrawUser` 가 트랜잭션 경계), `plan/` (사본), `notification/`
- purge-applications-plans: `user/WithdrawnUserPurgeService.kt`

## 확인한 전제 (실제 실행)

1. 파티는 일정, 정원, 지역을 이미 자체 칸으로 가짐 → plan-party-window는 party-first-creation을 기다리지 않아도 됨
   - `grep -n -E "^\s+(val|var) " src/main/java/com/dogGetDrunk/meetjyou/party/Party.kt` → `itinStart`(30), `itinFinish`(31), `capacity`(34), `regionCode`(61)
2. 탈퇴 표시 판정은 한 곳이고 파티 완료는 대기 신청을 건드리지 않음 → 233의 두 항목은 258, 259의 결과 없이 만들 수 있음
   - `sed -n 18,29p .../user/dto/UserDisplay.kt` → `UserDisplay.of` 24행에서만 `PURGED` 판정
   - `grep -n -A28 "fun completeParty" .../party/PartyService.kt` → 501~529행, 대기 신청을 읽거나 바꾸는 코드 없음
3. 기간 자르기(260)와 메모 비공개(261)는 같은 노출 경로를 고침 → 순차로 둠
   - `grep -rn "GetPlanResponse\|validateReadAccess" src/main/java --include='*.kt'` 와 해당 행 열람 → `PlanService.kt:118-125`, `MarkerService.kt:23-31`, `PostService.kt:329,336`, `PartyService.kt:662-667`(스냅샷 저장), `PartyService.kt:121-125`(스냅샷 반환, 파티원 검사 없음)

## 확인하지 않은 가정

- 첫 배포 전이라 API 계약을 깨는 변경(모집글 생성 요청 형태)을 프론트가 받아들임
- 디자이너의 파티 생성 화면이 12/13 전에 나옴
- `UserParty` 의 `statusChangedAt` 으로 "가장 먼저 수락된 파티원"을 가릴 수 있음 (반박 에이전트가 코드로는 가능하다고 읽음, 직접 실행 검증은 안 함)
- 알림 outbox의 종류 칸이 문자열이라 새 종류에 마이그레이션이 필요 없음 (반박 에이전트가 `V1__initial_schema.sql` 에서 읽음, 직접 실행 검증은 안 함)
- 유예 중 회원의 닉네임을 가려도 탈퇴 철회 때 원래 닉네임 복구에 문제가 없음(데이터는 보존, 표시만 변경)
- 위 열린 팀 결정이 각 태스크의 intent 승인 전에 정해짐

## 반박 결과

- 대화를 모르는 읽기 전용 에이전트 1회 실행 (2026-12-02). 지적 12건, 처리는 아래와 같음
  1. 수용: 노출 경로가 3개가 아니라 5개(장소 목록 조회, 파티 상세의 스냅샷 반환 누락)이고 이미 저장된 스냅샷이 빠져 있었음 → G7, G8, 전제 3, 변경 위치에 반영. 직접 열람으로 확인(`MarkerService.kt:23-31`, `PartyService.kt:121-125`)
  2. 수용: 파티 완료 자동 거절은 `completeParty` 와 `rejectJoinRequest` 를 공유해 독립이 아님 → completion-auto-reject로 분리하고 plan-party-window 뒤, host-auto-delegation 앞에 둠
  3. 수용: G10은 기록된 규칙(`.claude/rules/user.md` 23행, #207)과 반대 → 규칙 문서, 주석, 테스트 갱신을 G10에 넣고 사진 결정을 열린 결정으로 올림
  4. 수용: 모집글 응답의 기간은 모집글이 아니라 그 파티 기준임을 G7에 명시. `PostService` 파일 충돌은 감수 위험에 추가
  5. 일부 수용: host-auto-delegation ← plan-memo-party-notice 선행은 유지하고 이유(메모 칸 결정, 대기 비용 거의 없음)를 적음
  6. 일부 수용: G12 선행은 유지. 강퇴 기록과 종료된 파티 연결 계획서는 팀이 정할 일이라 열린 결정으로 올림
  7. 수용: 종료된 파티 탈퇴가 지금은 거절됨을 G4, G6에 반영. 변경 위치를 `AccountExitService` 에서 `UserService` 로 정정. 잠금과 N+1은 intent에서 정하도록 공유 인터페이스에 적음
  8. 수용: 새 알림 종류는 enum과 템플릿 추가 필요, 스키마 변경 없음. 동률 우선순위는 열린 결정에 추가
  9. 수용: party-first-creation의 변경 위치에 규칙 문서 두 개 개정 추가. G3의 위임 후 확인은 실제 테스트로 명시
  10. 수용: 표시 기준과 자동 거절을 한 태스크로 묶지 않고 나눔
  11. 일부 수용: G1에 거절 확인을 넣고 종료된 파티의 공지를 열린 결정에 추가. 작성자 표시는 이미 열린 결정에 있음
  12. 조치 없음: Flyway 최신 `V50` 과 번호 재조정 메모가 맞다는 확인

## 감수하는 위험

- party-first-creation이 화면 미공유나 열린 결정으로 늦어지면 host-auto-delegation과 purge-applications-plans가 연쇄로 밀림. 조기 신호: 12/6까지 화면 미공유
- 보드의 233 마감(12/6)은 완전 탈퇴 정리 부분에서 못 지킴 (선행 259가 12/13)
- plan-party-window와 party-first-creation이 `PostService.kt` 를 병렬로 고쳐 머지 충돌 가능. 로직은 서로 다름
- 12/6 마감 태스크 넷 중 둘(plan-memo-party-notice, completion-auto-reject)이 plan-party-window를 기다려 남은 나흘 안에 순차로 끝내야 함
- 이미 탈퇴한 신청자는 푸시 토큰이 없어 G11의 알림이 전달되지 않음(알림센터 기록만 남음)
- 태스크 7개 = intent 승인 7회, PR 7개, M과 L 다섯 개는 비평과 검증 각 1회
