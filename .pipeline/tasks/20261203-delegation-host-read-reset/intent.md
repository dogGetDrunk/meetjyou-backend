# Intent

> 메인 설계 에이전트가 사람과 대화로 작성.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 받은 신청의 읽음 표시 `user_party.host_read` 는 신청 행마다 하나라 파티장이 바뀌어도 그대로 남음
- 전 파티장이 알림센터에서 열어 본(`markReceivedApplicationsRead`) 대기 중 신청은 위임 뒤 새 파티장 알림센터에서 `read = true` 로 보이고 안 읽음 배지(`countUnreadPendingRequestsForHost`)에 안 잡힘
- 12/2 자동 위임(`PartyExitProcessor`)이 대기 신청을 손대지 않아서 생긴 누락. 현재 규칙(`.claude/rules/party.md`)도 "Pending requests stay as they are, read flags included" 로 이 동작을 명시

## 근본 원인과 구조적 선택지

- 근본 원인: 읽음 표시가 "어느 파티장이 읽었나"가 아니라 신청 행 하나에 붙어 있는데, 파티장이 바뀌는 유일한 경로(`UserParty.leave(successor)`, `PartyExitProcessor`)가 위임 때 이 표시를 초기화하지 않음

## 의도

- 파티장이 위임되면 그 파티의 대기 중(PENDING) 신청을 모두 안 읽음(`hostRead = false`)으로 되돌려, 새 파티장에게 처음 받은 신청처럼 보이게 함
- 탈퇴 API와 회원 탈퇴가 함께 쓰는 `PartyExitProcessor` 한 곳에서 처리해 두 경로가 같은 결과를 냄

## 포함 범위

- `PartyExitProcessor`: 위임되는 파티의 PENDING 신청을 기존 배치 잠금 쿼리(`lockAllByPartyUuidInAndMemberStatus`, 지금은 삭제 파티만 대상)로 함께 잠그고 `hostRead = false` 로 설정. 잠금 순서 party → membership → post 유지, 파티 수와 무관한 쿼리 수 유지
- `UserParty`: 안 읽음으로 되돌리는 메서드 하나 추가
- 위임 통합 테스트(탈퇴 API, 회원 탈퇴)에 읽음 초기화 검증 추가
- `.claude/rules/party.md` 의 위임 규칙 문장 갱신

## 제외 범위

- 파티장별 읽음 기록 테이블 등 읽음 모델 변경(파티장이 바뀌는 경로가 위임 하나뿐이라 불필요)
- 위임 알림(`PARTY_HOST_DELEGATED`) 내용 변경, 앱 수정
- 위임 외 경로(파티원 탈퇴, 종료 파티 탈퇴, 파티 삭제)의 신청 처리 변경

## 성공 기준

1. 탈퇴 API로 파티장이 위임되면, 전 파티장이 읽음 처리한 그 파티의 PENDING 신청이 새 파티장 기준 안 읽음: `countUnreadPendingRequestsForHost(새 파티장)` 에 잡히고 `host_read = false`
2. 회원 탈퇴로 위임될 때도 1과 같음
3. 위임 경로의 쿼리 수가 파티 수와 무관함을 고정한 기존 테스트(`WithdrawalPartyExitIntegrationTest`)가 그대로 통과
4. `./gradlew` 전체 테스트와 `agent-pipeline gate` 통과

## 요청 원문과 다른 점

없음

## 작업 크기

S — 한 클래스의 위임 분기에 기존 배치 쿼리 대상 확대와 플래그 설정 추가, 테스트는 기존 위임 테스트 보강

## 출처

- 노션 태스크: https://app.notion.com/p/42b56d9a97d981339bcacb405cc3f300 (작업 263)
- GitHub 이슈: 없음
