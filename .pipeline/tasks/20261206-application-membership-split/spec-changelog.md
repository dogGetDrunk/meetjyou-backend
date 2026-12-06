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
