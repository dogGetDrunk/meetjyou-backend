# 결과

## 결과 요약

- 탈퇴 신청(유예 30일, `DELETED`)부터 공유 콘텐츠 옆 회원 표시가 `(탈퇴한 사용자)`, 사진 숨김, `isWithdrawn=true` 로 바뀜
- 판정 위치 `UserDisplay.of` 한 곳만 바꿔 채팅 이력, 파티 멤버, 대기 신청, 받은 신청, 모집글 작성자(목록, 작성자별, 상세) 응답이 함께 바뀜
- 데이터는 보존: 철회(`restore`)하면 원래 닉네임과 사진 유무로 다시 보임

## 변경 내용

- `user/dto/UserDisplay.kt`: 판정을 `status == PURGED` 에서 `status != NORMAL` 로. KDoc을 11/24 결정(#207 대체)으로 개정
- `.claude/rules/user.md`: Display 줄 개정(탈퇴 신청부터 가림, 표시만 변경, 사진 PAR 미검사 후속 표시)
- 테스트: 유예 중 회원을 "가리지 않음"으로 고정하던 기대값을 "가림"으로 변경, 철회 케이스 추가
- 테스트 수(base와 비교): 추가 1, 고침 12, 합침 0, 삭제 0
  - 추가: `UserDisplayTest` 철회 케이스
  - 고침: `UserDisplayTest` DELETED, `ChatMessageResponseTest` DELETED, `PostAuthorSummaryTest` DELETED, `GetPartyMembersTest`, `GetPendingJoinRequestsTest`, `NotificationCenterServiceTest` 의 유예 중 케이스 각 1, `WithdrawnUserDisplayIntegrationTest` 4(공용 `assertTrio` 변경), `PostAuthorSummaryIntegrationTest` 2

## 비평 결정

- S 태스크라 생략(선택)

## 구현 후 검증

- S 태스크라 생략(선택)

## gate 근거

- 실행 ID `20261202T015738Z-cf77094e`, 2026-12-02T01:57:38Z 시작, 96.4초, 커밋 `70337b9443ca32bf14d096b276c66f89bc9e07a6`, exit 0 (재사용 아님)
- `./gradlew test build`: 테스트 915개, 실패 0, 오류 0, 스킵 0. detekt, Konsist 포함 `BUILD SUCCESSFUL`
- base `origin/main` `096b606` 포함 확인

## 핵심 결정과 기각한 대안

- 유예 중 사진도 숨김(사람 결정, 2026-12-02 "사진도 숨김 (Recommended)")
  - 기각: 사진 유지. 11/24 문구 "닉네임만"에 가장 가깝지만 `(탈퇴한 사용자)` 옆에 실제 얼굴이 보이고, `isWithdrawn=true` + `hasProfileImage=true` 조합을 프론트가 새로 처리해야 함
- 판정식 `status != NORMAL` 직접 사용
  - 기각: `User.isActive()`. 값은 지금 같지만 인증 진입 판정이라, 나중에 인증 규칙이 바뀌면 표시 규칙이 의도 없이 함께 바뀜
- 철회 확인은 단위 테스트로. 표시는 읽을 때 엔티티 상태로 계산하고 저장값을 바꾸지 않으므로 HTTP 왕복 없이 확인 가능

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1
- G10, 몫: 전부(단독), 결과: 확인됨
  - 근거: `UserDisplayTest` (DELETED 가림, 철회 복귀), `WithdrawnUserDisplayIntegrationTest` 와 `PostAuthorSummaryIntegrationTest` (UserDisplay를 쓰는 HTTP 응답 전부에서 유예 중 회원 가림)가 gate `20261202T015738Z-cf77094e` 에서 통과. 규칙 문서와 주석 개정은 diff로 확인, 반대 문구("only once purged", "DELETED still shows", "복구할 수 있으므로") grep 0건

## 남은 후속 작업

- 프로필 사진 다운로드 PAR API(`/users/{userUuid}/img/profile/original/par/download`, `/users/img/profile/thumbnail/par/download`)가 회원 상태를 보지 않음. UUID만 알면 완전 탈퇴 전까지 유예 중 회원의 사진 PAR을 받을 수 있음. 이번 변경 전에도 같았던 문제라 범위 밖, 별도 태스크 필요
- 프론트: 유예 중 회원도 `isWithdrawn=true` 로 내려가므로 탈퇴 회원 UI가 유예 중에도 나타남. API 형태는 그대로
