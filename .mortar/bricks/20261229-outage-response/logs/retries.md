# 재시도 기록

<!-- 설계 역할(design-dispatch) 재시도도 이 표에 엔진이 기록: 티켓 칸 = `<역할>:<파트>`, 원인 = 이전 dispatch 상태 -->

| 일시 | 티켓 | 모델 | effort | 원인·로그 경로 | brick ID | dispatch ID |
|---|---|---|---|---|---|---|
| 2026-12-29T11:13:25.556413+00:00 | tester:test-r5 | agy/gemini-helium | xhigh | 이전 dispatch d-20261229-outage-response-test-r5-1 failed |  | d-20261229-outage-response-test-r5-2 |
| 2026-12-29T11:23:42.328441+00:00 | tester:test-r5 | agy/gemini-helium | xhigh | 이전 dispatch d-20261229-outage-response-test-r5-2 failed |  | d-20261229-outage-response-test-r5-3 |
| 2026-12-29T11:33:43.279761+00:00 | tester:test-r5 | agy/gemini-helium | xhigh | 이전 dispatch d-20261229-outage-response-test-r5-3 failed |  | d-20261229-outage-response-test-r5-4 |
