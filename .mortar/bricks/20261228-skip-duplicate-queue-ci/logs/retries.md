# 재시도 기록

<!-- 설계 역할(design-dispatch) 재시도도 이 표에 엔진이 기록: 티켓 칸 = `<역할>:<파트>`, 원인 = 이전 dispatch 상태 -->

| 일시 | 티켓 | 모델 | effort | 원인·로그 경로 | brick ID | dispatch ID |
|---|---|---|---|---|---|---|
| 2026-12-27T17:34:20.080177+00:00 | tester:test-r3 | agy/gemini-4-neon | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r3-1 failed |  | d-20261228-skip-duplicate-queue-ci-test-r3-2 |
| 2026-12-28T00:59:11.358276+00:00 | tester:test-r3 | agy/gemini-4-neon | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r3-2 failed |  | d-20261228-skip-duplicate-queue-ci-test-r3-3 |
| 2026-12-28T01:21:56.912058+00:00 | tester:test-r3 | agy/gemini-4-neon | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r3-3 failed |  | d-20261228-skip-duplicate-queue-ci-test-r3-4 |
| 2026-12-28T05:22:07.266147+00:00 | tester:test-r3 | agy/gemini-4-neon | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r3-4 failed |  | d-20261228-skip-duplicate-queue-ci-test-r3-5 |
| 2026-12-28T06:08:23.688874+00:00 | tester:test-r4 | agy/gemini-helium | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r4-1 failed |  | d-20261228-skip-duplicate-queue-ci-test-r4-2 |
| 2026-12-28T06:12:43.258415+00:00 | tester:test-r4 | agy/gemini-helium | xhigh | 이전 dispatch d-20261228-skip-duplicate-queue-ci-test-r4-2 failed |  | d-20261228-skip-duplicate-queue-ci-test-r4-3 |
