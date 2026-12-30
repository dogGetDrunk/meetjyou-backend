# 재시도 기록

<!-- 설계 역할(design-dispatch) 재시도도 이 표에 엔진이 기록: 티켓 칸 = `<역할>:<파트>`, 원인 = 이전 dispatch 상태 -->

| 일시 | 티켓 | 모델 | effort | 원인·로그 경로 | brick ID | dispatch ID |
|---|---|---|---|---|---|---|
| 2026-12-30T08:30:25.036205+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-1 failed |  | d-20261230-reapply-limit-test-r3-2 |
| 2026-12-30T08:48:23.268873+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-2 failed |  | d-20261230-reapply-limit-test-r3-3 |
| 2026-12-30T08:56:13.226070+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-3 failed |  | d-20261230-reapply-limit-test-r3-4 |
| 2026-12-30T09:11:49.377490+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-4 failed |  | d-20261230-reapply-limit-test-r3-5 |
| 2026-12-30T09:21:44.265740+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-5 failed |  | d-20261230-reapply-limit-test-r3-6 |
| 2026-12-30T09:28:10.569540+00:00 | tester:test-r3 | agy/gemini-helium | xhigh | 이전 dispatch d-20261230-reapply-limit-test-r3-6 failed |  | d-20261230-reapply-limit-test-r3-7 |
