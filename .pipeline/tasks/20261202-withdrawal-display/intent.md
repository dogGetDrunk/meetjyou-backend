# Intent

> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 탈퇴 신청(유예 30일, `DELETED`) 중인 회원이 공유 콘텐츠 옆(모집글 작성자, 채팅 발신자, 파티 멤버, 가입 신청자, 받은 신청)에 실제 닉네임과 사진으로 계속 보임
- 11/24 팀 결정은 "탈퇴 신청부터 닉네임을 `(탈퇴한 사용자)` 로, 데이터는 보존"이고, 이 결정이 #207의 "유예 중에는 실제 닉네임"을 대체함
- 지금 코드와 문서는 이전 결정 그대로: `UserDisplay.of` 가 `PURGED` 만 가림(`user/dto/UserDisplay.kt:25`), `.claude/rules/user.md` 의 Display 줄과 `UserDisplay` 주석이 "DELETED는 실제 닉네임"을 규칙으로 적음, 여러 테스트가 "유예 중엔 가리지 않음"을 고정함

## 근본 원인과 구조적 선택지

- 근본 원인: 표시 판정이 "복구 가능하면 실명"이라는 #207 전제에 묶여 `PURGED` 만 검사함. 판정 위치는 `UserDisplay.of` 한 곳이라 그 판정 하나를 바꾸면 이를 쓰는 모든 응답이 함께 바뀜

## 의도

- 가림 기준을 "완전 탈퇴부터"에서 "탈퇴 신청부터"(`NORMAL` 이 아닌 모든 상태)로 옮김
- 표시만 바꾸고 데이터는 보존: 닉네임, 사진 원본, `hasProfileImage` 칸은 그대로라 탈퇴 철회 시 바로 원래 표시로 돌아옴

## 포함 범위

- `UserDisplay.of` 판정 변경: `DELETED` 와 `PURGED` 모두 `nickname = (탈퇴한 사용자)`, `hasProfileImage = false`, `isWithdrawn = true`
- `UserDisplay` 주석과 `.claude/rules/user.md` 의 Display 줄을 새 규칙(11/24 결정, #207 대체)으로 개정
- "유예 중엔 가리지 않음"을 고정한 테스트를 새 기준으로 변경

## 제외 범위

- 프로필 사진 다운로드 PAR API(`/users/{userUuid}/img/profile/original/par/download`, `/users/img/profile/thumbnail/par/download`)의 상태 검사. 지금도 회원 상태를 보지 않아 UUID만 알면 완전 탈퇴 전까지 사진 PAR을 받을 수 있음. 이번 변경 전에도 같은 상태라 후속으로 남김
- 공개 프로필(`getPublicUserProfile`, 이미 `DELETED` 부터 404), 관리자 목록, 본인 조회 응답
- 파티 완료 자동 거절(completion-auto-reject), 탈퇴 신청 때 파티 탈퇴(host-auto-delegation), 완전 탈퇴 정리(purge-applications-plans)
- 닉네임 중복 검사 규칙(유예 중 닉네임은 계속 점유, 완전 탈퇴 익명화 때 풀림)

## 성공 기준

1. `DELETED` 회원을 `UserDisplay.of` 에 넣으면 `(탈퇴한 사용자)`, `hasProfileImage = false`, `isWithdrawn = true` 가 나옴. `NORMAL` 은 그대로, `PURGED` 는 지금과 같음
2. `UserDisplay` 를 쓰는 HTTP 응답(채팅 메시지 이력, 파티 멤버 목록, 대기 가입 신청 목록, 받은 신청, 모집글 작성자)에서 유예 중 회원이 위와 같이 가려지는 것을 통합 테스트로 확인
3. 탈퇴 철회(`restore`) 후 같은 회원이 원래 닉네임과 사진 유무로 다시 표시됨(데이터 보존 확인)
4. `.claude/rules/user.md` 와 `UserDisplay` 주석에 "DELETED는 실제 닉네임" 내용이 남지 않고, 새 규칙과 근거(11/24 결정, #207 대체)가 적힘
5. `./gradlew` gate(테스트, detekt, Konsist) 통과

## 맡은 에픽 기준

- 에픽 `20261202-party-first-withdrawal` v1
- G10: "탈퇴 신청(유예 30일 진입) 시점부터 닉네임이 `(탈퇴한 사용자)` 로 표시됨. `UserDisplay` 를 쓰는 모든 응답에 같은 규칙. 반대 내용을 적은 규칙 문서(`.claude/rules/user.md`), `UserDisplay` 주석, 기준을 고정한 테스트도 함께 바뀜"
  - 이 태스크의 몫: 전부(단독 담당). 성공 기준 1~4가 G10에 대응

## 사람이 정한 열린 결정

- 유예 중 회원의 프로필 사진 표시 여부 → 숨김(`hasProfileImage = false`). 2026-12-02 사용자 선택 "사진도 숨김 (Recommended)"

## 요청 원문과 다른 점

- 없음. 요청의 열린 결정(사진 표시 여부)은 위와 같이 사람이 정함
- 덧붙인 것: 사진 PAR API의 상태 미검사를 제외 범위로 명시하고 후속 작업으로 남김

## 작업 크기

S — 판정 한 줄과 주석, 규칙 문서, 기존 테스트 기대값 변경

## 출처

- 노션 태스크: 팀 노션 "작업" 보드 스프린트 103, 태스크 233(표시 기준)
- GitHub 이슈: 없음 (이전 결정 #207)
