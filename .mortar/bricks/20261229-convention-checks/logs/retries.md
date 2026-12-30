# 재시도 기록

<!-- 설계 역할(design-dispatch) 재시도도 이 표에 엔진이 기록: 티켓 칸 = `<역할>:<파트>`, 원인 = 이전 dispatch 상태 -->

| 일시 | 티켓 | 모델 | effort | 원인·로그 경로 | brick ID | dispatch ID |
|---|---|---|---|---|---|---|
| 2026-12-30T03:41:34.793005+00:00 | tester:test-r2 | agy/gemini-helium | xhigh | 이전 dispatch d-20261229-convention-checks-test-r2-1 failed |  | d-20261229-convention-checks-test-r2-2 |
| 2026-12-30T03:45:22.277683+00:00 | tester:test-r2 | agy/gemini-helium | xhigh | 이전 dispatch d-20261229-convention-checks-test-r2-2 failed |  | d-20261229-convention-checks-test-r2-3 |
| 2026-12-30T04:07:15.873407+00:00 | tester:test-r2 | claude-opus-5-6 | xhigh | 이전 dispatch d-20261229-convention-checks-test-r2-3 failed |  | d-20261229-convention-checks-test-r2-4 |
