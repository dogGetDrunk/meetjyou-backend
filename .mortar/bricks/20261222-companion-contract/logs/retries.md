# 재시도 기록

<!-- 설계 역할(design-dispatch) 재시도도 이 표에 엔진이 기록: 티켓 칸 = `<역할>:<파트>`, 원인 = 이전 dispatch 상태 -->

| 일시 | 티켓 | 모델 | effort | 원인·로그 경로 | brick ID | dispatch ID |
|---|---|---|---|---|---|---|
| 2026-12-22T07:45:34.860366+00:00 | tester:test-r1 | claude-opus-5-5 | xhigh | 이전 dispatch d-20261222-companion-contract-test-r1-1 failed |  | d-20261222-companion-contract-test-r1-2 |
| 2026-12-22T07:53:27.292062+00:00 | tester:test-r1 | claude-opus-5-5 | xhigh | 이전 dispatch d-20261222-companion-contract-test-r1-2 failed |  | d-20261222-companion-contract-test-r1-3 |
| 2026-12-22T07:58:57.815723+00:00 | tester:test-r1 | claude-opus-5-6 | xhigh | 이전 dispatch d-20261222-companion-contract-test-r1-3 failed |  | d-20261222-companion-contract-test-r1-4 |
