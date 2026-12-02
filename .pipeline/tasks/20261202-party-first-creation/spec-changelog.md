# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-02 | REQ-003 | V51을 ALTER 한 문장으로 | C-r1-01 | claude-opus-5-5 |
| 2026-12-02 | REQ-004, REQ-005 | 현재 파티장 정의 HOST&&JOINED 통일, 기존 헬퍼를 isCurrentHost 위에 재구성 | C-r1-02, C-r1-03 | claude-opus-5-5 |
| 2026-12-02 | REQ-001 | CreatePartyIntegrationTest 추가(행 수, 롤백, 같은 키 동시 요청) | C-r1-04 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | AT-003-8 잠금 아래 정원 검사 이전 테스트 | C-r1-05 | claude-opus-5-5 |
| 2026-12-02 | REQ-005 | 목록 fetch 계획, AT-005-3 데이터에 place | C-r1-06 | claude-opus-5-5 |
| 2026-12-02 | REQ-006 | place.md 개정 추가 | C-r1-07, 사람 결정 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 삭제 칸 사용처 목록과 인덱스 판단 | C-r1-08 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 같은 planUuid 재전송 시 소유 확인 생략, AT-003-4 사례 | C-r1-09 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 과거 시작 검사는 itinStart 변경 시만, AT-003-7 | C-r1-10 | claude-opus-5-5 |
| 2026-12-02 | REQ-002, REQ-003 | 완료 파티 거절 400 유지 명시 | C-r1-11, 사람 결정 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 파티 정보 수정에서 name 제외 | C-r1-12 | claude-opus-5-5 |
| 2026-12-02 | REQ-002 | AT-002-5, party_id NOT NULL 확인 | C-r1-13 | claude-opus-5-5 |
