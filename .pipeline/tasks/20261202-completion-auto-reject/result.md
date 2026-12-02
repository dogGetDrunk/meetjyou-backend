# 결과

## 결과 요약

- 파티 완료 시 대기 신청을 같은 트랜잭션에서 모두 거절하고 신청자마다 새 알림 `PARTY_JOIN_AUTO_REJECTED`(제목 `[파티 참여 신청 마감]`)를 outbox로 발행
- 거절 dedup 키를 신청 단위(`join_rejected:<party>:<applicant>:<거절 시각 초>`)로 바꿔, 재신청 후 두 번째 거절 푸시가 막히던 기존 결함을 수동, 자동 거절 모두에서 고침
- `requestJoinParty` 가 파티 행 잠금으로 읽어 완료와 직렬화. 완료와 동시에 들어온 신청이 완료된 파티에 `PENDING` 으로 남던 경합을 막음 (MySQL 테스트로 고치기 전 실패, 고친 뒤 통과 확인)
- 일괄 거절은 `PartyService.rejectPendingRequests(party, type)` 하나로, host-auto-delegation이 파티 삭제와 탈퇴 경로에서 다른 알림 종류로 이어 씀

## 변경 내용

- `party/PartyService.kt`: `rejectPendingRequests`, `notifyApplicantRejected`(수동, 자동 공용), `rejectionDedupKey`, `validateJoinable`, `broadcastPartyCompleted` 추출. `completeParty` 26줄
- `userparty/UserPartyRowLock.kt`: `lockAllByPartyUuidAndMemberStatus` (잠금 조회 1회, 사용자 join fetch 없음, 행별 refresh 없음과 그 전제를 KDoc에 기록)
- `notification/`: `NotificationType.PARTY_JOIN_AUTO_REJECTED`, `PartyJoinAutoRejectedTemplate`, 팩토리 매핑. 알림 설정은 별도 카테고리(코드 변경 없음, `NotificationType.entries` 순회)
- 문서: `.claude/rules/party.md`(완료 시 일괄 거절, 신청 진입 잠금, dedup 키 규칙), ADR-0002 타입별 앱 내 보완 목록에 한 줄
- detekt: 템플릿 팩토리 생성자에 `@Suppress("LongParameterList")` 와 근거 주석(저장소 선례 4곳), 시그니처가 바뀌어 더 이상 맞지 않는 baseline 항목 1줄 삭제(추가 없음)
- 테스트 수(base와 비교): 추가 13, 고침 4, 합침 0, 삭제 0
  - 추가: `CompletePartyAutoRejectTest` 5, `CompletionAutoRejectIntegrationTest` 5, `CompletionJoinRaceDockerTest` 2, `RequestJoinPartyTest` 의 잠금 조회 확인 1
  - 고침: `RejectJoinRequestTest` 의 거절 케이스 1(키 형식과 길이 검사 추가), `RequestJoinPartyTest` 기존 3케이스(공통 준비의 파티 조회 스텁을 `lockByUuid` 로 변경)
- 고치기 전 실패 확인: dedup 통합 케이스 2개는 옛 키로 되돌리면 실패, MySQL 경합 (가)는 잠금 없는 읽기로 되돌리면 실패 (둘 다 확인 후 원복)

## 비평 결정

- 1라운드, 6건: 수용 5, 기각-오판 1 (사람 승인이 필요한 항목 없음)
  - C-r1-01 수용: 통합 테스트의 두 거절이 같은 초에 찍히지 않도록 첫 키의 초가 지날 때까지 대기
  - C-r1-02 수용: 요청 전체 SQL 수 대신 잠금 JPQL 실행 1회와 `entityFetchCount` 동일로 측정 대상을 좁힘
  - C-r1-03 기각-오판: outbox 행에 `title`, `body` 칸이 있음
  - C-r1-04 수용: 헬퍼를 private로 둔 근거(에픽 공유 인터페이스, 예상 변경 위치) 추가
  - C-r1-05 수용: 재시도 조항을 기존 재거절 테스트에 연결
  - C-r1-06 수용: `dockerTest` 직접 실행과 기록을 마일스톤에 추가
- 비평 모델이 이 세션과 같은 벤더(Claude Opus 5.5, `same_vendor: true`)로 돌았음

## 구현 후 검증

- 1라운드, 검증 커밋 `762cb94`, 1건
  - V-r1-01 기각-감수(사람 승인 "1번으로"): `rejectionDedupKey` 가 spec 확정 인터페이스보다 `applicantUuid` 인자를 하나 더 받음. 지연 로딩 `membership.user.uuid` 를 읽지 않으려는 의도라 코드를 유지하고 spec을 맞춤. 동작과 키 형식은 그대로
- 머지 직전 base가 움직여(party-first-creation, PR #311) `969369c` 를 병합(`3c2704d`). 충돌은 `.claude/rules/party.md` 한 곳(base 문장 유지 + 이 태스크의 잠금 항목과 두 줄 재추가). base가 `PartyService` 생성자에서 `planRepository` 를 빼서 이 태스크의 새 테스트 2개의 생성자 호출을 맞춤
- 2라운드, 검증 커밋 `3c2704d`: `No defects found.`
- 실행 실패와 재시도 없음

## gate 근거

- 최종 gate: run `20261202T124555Z-7902b1bd`, 2026-12-02T12:45:55Z, 2.7초, HEAD `6640bce`, exit 0. 테스트는 아래 실행의 통과를 재사용
- 원래 실행: run `20261202T124005Z-d4de780a`, 2026-12-02T12:40:05Z, 298.2초, commit `3c2704d`(base 병합 커밋), `./gradlew test build` 통과 (detekt, Konsist 포함). 그 뒤로는 태스크 폴더만 변경
- `./gradlew dockerTest` 직접 실행(HEAD `6640bce`, 병합 후): 187 tests, 0 failed, 0 skipped
- 병합 전 기록: gate run `20261202T121557Z-eaf607d4`(209.0초, `762cb94`) 통과, `dockerTest` 183 tests 0 failed
- 첫 gate는 detekt 7건(줄 길이 5, `LongParameterList`, `ThrowsCount`)으로 실패 → `762cb94` 에서 수정

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1
- G11 "파티가 완료되면 대기 중 신청이 자동 거절되고 신청자에게 알림이 감" / 몫: 전부 / 확인됨
  - 근거: `CompletePartyAutoRejectTest`(상태 전이, 신청자만 1건씩 발행), `CompletionAutoRejectIntegrationTest`(HTTP 완료 → outbox 행의 종류, 수신자, 제목, 본문), `CompletionJoinRaceDockerTest`(MySQL 동시 실행에서 완료된 파티에 `PENDING` 0건). 모두 위 실행에서 통과
  - 단서: 이미 탈퇴한 신청자는 푸시 토큰이 없어 푸시는 가지 않고 알림센터 기록만 남음(에픽에서 감수한 위험)

## 핵심 결정과 기각한 대안

- 일괄 거절 헬퍼 + 신청 진입 잠금(B) 채택. 기각: `completeParty` 안 패치(A, host-auto-delegation이 같은 처리를 다시 작성), 파티 종료 도메인 이벤트(C, 범위와 12/6 일정 대비 과설계)
- 대기 행 잠금 조회에서 사용자 join fetch를 하지 않음: MySQL `FOR UPDATE` 가 join한 `user` 행까지 잠가 사용자 쓰기와 잠금 순서가 얽힘. 대신 신청자를 `findAllById` 로 한 번 더 일괄 조회
- 행별 `refresh` 를 하지 않음: 단건 잠금과 달리 N회 쿼리가 됨. "그 파티의 대기 행을 같은 트랜잭션에서 먼저 읽지 말 것"을 전제로 문서화
- dedup 키는 초 단위: 밀리초면 101자로 `VARCHAR(100)` 을 넘음. 같은 신청자의 두 거절 사이엔 재신청 대기 24시간이 있어 초로 충분
- 새 알림 종류(사람 결정): 파티장이 판단하지 않은 신청이라 "거절"이 아니라 "마감" 문구. 알림 설정은 별도 카테고리(사람 결정 "따로 끄기")

## 남은 후속 작업

- 팀: 새 알림의 이름과 문구 확정(현재 에이전트 제안 문구). 바뀌면 `PartyJoinAutoRejectedTemplate` 만 수정
- 프론트: 푸시 `data.type` 의 새 값 `PARTY_JOIN_AUTO_REJECTED` 처리, 알림 설정 응답 `categories` 의 새 키 표시
- host-auto-delegation: 파티 삭제와 파티장 탈퇴에서 `rejectPendingRequests(party, <알림 종류>)` 를 파티 행 잠금 뒤, 그 파티의 대기 행을 읽기 전에 호출
- `.claude/rules/notification.md` 의 outbox 행 칸 목록에 `title`, `body` 가 빠져 있음(비평 C-r1-03에서 발견, 이 태스크 범위 밖)
