# 결과

## 결과 요약

- 앱이 푸시 없이 "새 공지" 점 배지를 판단할 수 있게, 공지 내용이 마지막으로 바뀐 시각(`noticeUpdatedAt`)을 새 경로 공지 응답과 채팅 메시지 내역 응답에 내려줌
- 채팅방을 열 때마다 갱신됨. 채팅방을 열어 둔 동안 바뀐 공지는 다시 열 때 반영됨

## 변경 내용

- `companion_plan.notice_updated_at TIMESTAMP(6)` 칸 추가(V63)
- `CompanionPlan.changeNotice` 가 공지와 시각을 함께 바꾸는 유일한 자리: 같은 내용이면 그대로, 비우면 둘 다 null
- `GET`, `PUT /posts/{postUuid}/plan/notice` 와 `GET /chat/rooms/{roomUuid}/messages` 응답에 `noticeUpdatedAt`
- 옛 `/parties/{partyUuid}/plan/notice` 응답 키, 채팅방 목록, 계획서, 모집글 응답은 그대로
- `.claude/rules/party.md` 의 공지 설명 갱신(세션에서 잠긴 파일이라 사람이 적용)
- 테스트 수(base와 비교): 추가 55, 고침 7, 합침 0, 삭제 0
- 잠긴 수용 테스트: 새로 54개(H2 51, MySQL 3). 기존 `PlanRouteAcceptanceTest` 의 공지 키 확인 2개를 테스터가 고침
- 구현 시작 뒤 바뀐 수용 테스트: 없음

## 비평 결정

- S 크기라 생략

## 구현 후 검증

- S 크기라 생략

## gate 근거

- 구현 전: `20261222T111940Z-ec009e57`, 실패(1725개 중 50개, 의도한 실패)
- 구현 후: `20261222T112700Z-74d130ad`, 2026-12-22 11:27 UTC, 173.6초, 커밋 `a43f614`, 통과(1726개, 실패 0, 건너뜀 0)
- 최종(규칙 문서 반영 뒤): `20261222T113124Z-9cd011c0`, 2026-12-22T11:31 UTC, 4.4초, 커밋 `1c864fd`, 통과
- MySQL 테스트(`dockerTest`): 이 세션에서 Docker에 접근할 수 없어 로컬에서 돌리지 못함. PR #394의 CI(`./gradlew build dockerTest`, 실행 51046377752, 커밋 `891ab39`)에서 통과. 그 뒤 바뀐 것은 문서뿐

## 핵심 결정과 기각한 대안

- 채팅방 쪽 자리는 메시지 내역 응답(사람 답: 채팅방을 열 때 갱신). 기각: 채팅방 목록(목록으로 나가야 갱신됨), 계획서 응답(멤버가 아닌 열람자도 봄)
- 공지를 비우면 시각도 null(사람 답). 배지를 눌렀는데 볼 내용이 없는 상황을 막음
- 마이크로초 저장. 기각: 기본 `TIMESTAMP`(초 단위로 반올림되어 저장 직후 응답과 달라지고, 호스트 앱이 자기 공지를 새 공지로 오해할 수 있음)
- 에이전트 결정: 응답 키 이름은 두 응답 모두 `noticeUpdatedAt`
- 에이전트 결정: 이전 메시지 페이지에도 같은 값을 넣음. 그 페이지에서만 null이면 공지가 없다고 읽힘
- 에이전트 결정: V63 전에 쓴 공지의 시각은 채우지 않음. V62가 빈 테이블을 만들고 함께 배포되어 그런 공지가 없음
- 에이전트 결정: 메시지 내역의 시각은 `ChatRoomRepository` 의 한 칸 조회로 읽음

## 미션 기준 결과

- 미션 `20261222-dongheng` v3
- G9(이 브릭의 몫: 전부): `확인됨`. 근거: 수용 테스트 `NoticeTimeAcceptanceTest`, `ChatNoticeTimeAcceptanceTest`(두 응답의 시각), `NoticeSilenceAcceptanceTest`(푸시와 `NotificationEvent` 없음), 게이트 `20261222T112700Z-74d130ad`

## 남은 후속 작업

- 게이트 경고, 수용 테스트 폴더 밖에서 고친 기존 테스트
  - `PartyNoticeColumnDockerTest`(modified): 공지를 바꾸는 방법이 `changeNotice` 로 바뀜, 시각 정밀도 확인 추가
  - `GetPartyNoticeTest`(modified): 준비 코드만 `changeNotice` 로 바뀜
  - `CompanionPlanServiceTest`(modified): 준비 코드 변경, 시각 확인과 같은 내용 재저장 테스트 추가
- 안드로이드 앱이 채팅방을 열 때 메시지 내역을 부르는지 확인
- 라운지 브릭(`20261222-lounge-filter-search`)도 V63을 쓸 수 있음. 늦게 머지하는 쪽이 번호를 올림
