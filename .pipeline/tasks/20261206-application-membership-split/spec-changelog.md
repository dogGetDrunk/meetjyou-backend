# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-06 | 전체 | 최초 작성 | intent 승인 뒤 계획 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 관리자용 `GET /parties/user/{userUuid}` 는 분리 뒤 멤버십만 반환 | 관리자 전용이고 설명이 "참여 중인 파티", 기능정의서(마이페이지)에 타인 파티 목록 화면 없음(노션 확인), 앱 화면 아님 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 게시글 응답 `myApplicationStatus` 를 별도 enum으로 같은 값 유지 | MemberStatus에서 PENDING, REJECTED가 빠져도 앱 값 불변 | claude-opus-5-5 |
| 2026-12-06 | REQ-004, REQ-006 | 신청 경로 잠금 읽기를 일반 읽기로, 단일 행 잠금을 기본 키로 | 비평 C-r1-01 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-006 | 탈퇴의 user 행 쓰기를 신청과 멤버십 잠금 뒤로 | 비평 C-r1-02 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-005 | ACCEPTED 분기를 멤버십 상태로 나눔 | 비평 C-r1-03 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-011 | 기존 멤버를 ACCEPTED 신청으로 복사 | 비평 C-r1-04 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 합류 순서 예외와 테스트 | 비평 C-r1-05 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-010 | 위임 미읽음 전환과 PARTY_DELETED 수용 기준 | 비평 C-r1-06 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 관리자 목록 근거 정정과 테스트 | 비평 C-r1-07 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-011 | 재실행 가능한 migration과 복구 절차 | 비평 C-r1-08 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-003, REQ-005, REQ-007 | 테스트 파일명 확정 | 비평 C-r1-09 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-011 | V1의 미사용 party_application 테이블과 이름 충돌: V55 = 옛 테이블 DROP, 분리는 V56으로 이동, 마이그레이션 테스트에 DROP 확인 추가 | 구현 중 dockerTest에서 발견, 사람 결정 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | "수락 뒤 나간 신청 숨김"과 "재신청 한 번만 표시"는 쿼리 성질이라 NotificationCenterServiceTest(목) 대신 ReapplicationTimeIntegrationTest(H2 실쿼리)에 둠 | 목 단위 테스트로는 쿼리를 검증할 수 없음 | claude-opus-5-5 |
| 2026-12-06 | REQ-005 | 대기나 거절 신청만 있는 사용자의 파티 나가기는 이전처럼 409(InactiveMemberLeave), 관계없는 사용자는 403 | 분리 후 멤버 행이 없어 403으로 바뀌던 회귀를 PartyExitIntegrationTest가 잡음 | claude-opus-5-5 |
| 2026-12-06 | REQ-006 | 승인과 탈퇴 경합 테스트를 WithdrawalPartyExitFreshReadDockerTest 대신 새 파일 WithdrawalApproveRaceDockerTest로, 두 순서와 "탈퇴가 신청 잠금 직전에 멈춘 사이 승인" 순서 3개. 멤버십 먼저 잠그는 순서로 바꾸면 세 번째가 실패함을 확인 | 기존 파일은 스냅샷 신선도 주제라 분리, 앞의 두 순서만으로는 잠금 순서 회귀를 못 잡음 | claude-opus-5-5 |
| 2026-12-06 | REQ-003 | JoinRequestRaceDockerTest는 sleep 대신 latch로 첫 트랜잭션을 연 채 유지, 다른 사람 두 명의 다른 파티 첫 신청 케이스 추가. 신청 경로에 평문 선읽기와 FOR UPDATE를 넣으면 세 케이스 모두 실패함을 확인 | 타이밍 의존 제거, 갭 잠금 회귀 검출 | claude-opus-5-5 |
| 2026-12-06 | REQ-005 | 쓰지 않게 된 멤버십 단건 잠금(lockByPartyUuidAndUserUuid, lockAllByPartyUuidAndMemberStatus) 삭제 | 신청 결정이 신청 행 잠금으로 옮겨 호출처 없음 | claude-opus-5-5 |
| 2026-12-06 | REQ-006 | 탈퇴 순서 선택: UserService.withdrawUser가 exitAllParties를 user.withdraw와 세션 철회(revokeAll)보다 먼저 호출. 이유: user 행 쓰기가 신청과 멤버십 잠금보다 먼저 flush되면 승인의 멤버십 INSERT가 FK 검사로 user 행을 기다리는 동안 탈퇴가 신청 행을 기다려 순환. 세션 철회는 커밋 후 이벤트로 소켓을 닫으므로 순서를 바꿔도 결과 같음 | 검증 V-r1-04 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 내 파티 목록 순서 수용 기준을 기본 정렬(합류 시각 최신순) 기준으로 확인: A 먼저 신청, B 먼저 합류 → A, B 순(최신 합류 위). 멤버 목록은 오름차순이라 먼저 합류한 사람이 위. 두 목록 모두 신청 시각이 아니라 합류 시각을 따른다는 기준 그대로 | 검증 V-r1-02 수용, 목록마다 기본 정렬 방향이 다름 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 관리자 목록 고정 테스트와 내 파티 순서 테스트를 ReapplicationTimeIntegrationTest의 새 장면으로 | 검증 V-r1-01, V-r1-02 수용 | claude-opus-5-5 |
| 2026-12-06 | REQ-008 | 순서 수용 기준 문장을 목록별 정렬 방향 기준으로 고쳐 씀(멤버 목록 오름차순 B, A / 내 파티 기본 내림차순 A, B) | 검증 r2 후속 항목, 기준의 뜻(합류 시각 정렬)은 그대로 | claude-opus-5-5 |
