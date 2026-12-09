# 숫자 대조

> `number_check.py` 가 만든 표. 보고서, 아티팩트 페이지, 이 태스크 `result.md` 의 개선 3 절에서 숫자를 모두 뽑아 출처에서 같은 값을 찾음.
> 개선 3 숫자의 출처는 이 태스크 `measurement/` 원자료(결과 JSON에서 이 스크립트가 직접 계산한 값 포함). 앞 시점은 그 회차 `result.md` 나 `measurement/analysis.md`.
> 13 이하 정수는 단계 이름, 반복 수, 절 번호라 출처 검색이 의미 없어 읽어서 확인함. 출처 없음: 0건.

| 문서 | 숫자 | 쓰인 곳 | 출처 | 결과 |
|---|---|---|---|---|
| 보고서 | 0 | 2. 한눈에 보기, 3. 측정 방법 요약, 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 0.7 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 1 | 1. 결론, 2. 한눈에 보기, 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 1.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 1.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 1.7 | 개선 3 뒤 (마무리 측정, 2026-12-08~09), 6. 같은 부하에서의 변화, 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 1.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 1.9 | 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 2 | 1. 결론, 2. 한눈에 보기, 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 2.0 | 6. 같은 부하에서의 변화 | 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 2.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 2.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 2.5 | 2. 한눈에 보기, 3. 측정 방법 요약, 6. 같은 부하에서의 변화 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 2.9 | 1. 결론, 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md; 계산: (29.84 - 28.99) / 29.07 = 2.9% (also the stage-3 steal maximum of round 3) | 일치 |
| 보고서 | 3 | 부하 개선 루프 보고서: 기준선부터 개선 3까지, 2. 한눈에 보기, 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 3.0 | 6. 같은 부하에서의 변화, 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 계산: max of improvement-3 stage-3 steal (1.7, 2.1, 2.1, 2.2, 3.0), analysis.md | 일치 |
| 보고서 | 3.1 | 개선 2 뒤 (3회차, 2026-12-08), 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 3.28 | 2. 한눈에 보기 | 개선 3 원자료: raw JSON (derived by this script); 계산: 29.07 / 8.86 = 3.28 | 일치 |
| 보고서 | 3.3 | 1. 결론 | 계산: 29.07 / 8.86 = 3.28, rounded | 일치 |
| 보고서 | 3.42 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 3.5 | 2. 한눈에 보기, 3. 측정 방법 요약, 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 3.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 3.88 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R5.app.dockerstats.txt | 일치 |
| 보고서 | 4 | 2. 한눈에 보기, 3. 측정 방법 요약, 4. 회차별 이야기 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 4.0 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 4.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 4.8 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 5 | 1. 결론, 2. 한눈에 보기, 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 5.5 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 6 | 2. 한눈에 보기, 3. 측정 방법 요약, 기준선 (1회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 7 | 3. 측정 방법 요약, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 7. 규약 변경 이력 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 7.11 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 7.20 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 7.2 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 7.28 | 7. 규약 변경 이력 | 20261207-loadtest-round-1 result.md; 규약: epic.md | 일치 |
| 보고서 | 7.31 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 7.44 | 7. 규약 변경 이력 | 20261207-loadtest-round-1 result.md; 규약: epic.md | 일치 |
| 보고서 | 7.53 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 7.6 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 7.61 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 8 | 1. 결론, 2. 한눈에 보기, 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 8.0 | 3. 측정 방법 요약 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: measurement-protocol.md | 일치 |
| 보고서 | 8.5 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 8.86 | 1. 결론, 2. 한눈에 보기, 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 09 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 9 | 8. 측정의 한계, 9. 남은 병목과 후속 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 9.06 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 9.25 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 9.48 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.app.dockerstats.txt | 일치 |
| 보고서 | 9.7 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 10 | 부하 개선 루프 보고서: 기준선부터 개선 3까지, 1. 결론, 2. 한눈에 보기 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 10.65 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 10.74 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 10.86 | 2. 한눈에 보기, 개선 1 뒤 (2회차, 2026-12-07), 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 10.9 | 개선 1 뒤 (2회차, 2026-12-07) | 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 10.97 | 2. 한눈에 보기, 시점별 반복 5회의 한계, 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 11 | 6. 같은 부하에서의 변화, 11. 부록 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 11.11 | 7. 규약 변경 이력 | 20261207-loadtest-round-1 result.md; 규약: epic.md | 일치 |
| 보고서 | 11.18 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 11.26 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 11.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 12 | 기준선 (1회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 12.0 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 12.6 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 12.62 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 13 | 3. 측정 방법 요약, 기준선 (1회차, 2026-12-07), 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 13.33 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 13.91 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 14.0 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 14.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 14.5 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 14.76 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 15 | 2. 한눈에 보기, 기준선 (1회차, 2026-12-07), 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: measurement-protocol.md | 일치 |
| 보고서 | 15.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 16.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 16.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 17 | 1. 결론, 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 17.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 17.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 18.14 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 18.5 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 18.68 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 19 | 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 5. 병목이 옮겨 간 길 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| 보고서 | 19.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 20 | 개선 3 뒤 (마무리 측정, 2026-12-08~09), 9. 남은 병목과 후속 | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 20.3 | 개선 1 뒤 (2회차, 2026-12-07) | 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 21.42 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 21.52 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 21.76 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 22 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 22.03 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08), 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 22.28 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 22.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 22.38 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 22.48 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 22.6 | 2. 한눈에 보기, 개선 1 뒤 (2회차, 2026-12-07) | 20261207-loadtest-round-2 result.md; 계산: 10.86 / 8.86 = 1.226 (+22.6%), round-2 result | 일치 |
| 보고서 | 22.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 23.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 24 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 24.12 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 24.15 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 24.78 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 25.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 26 | 기준선 (1회차, 2026-12-07) | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 26.5 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 28 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 28.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 28.99 | 2. 한눈에 보기, 시점별 반복 5회의 한계, 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 29.07 | 1. 결론, 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 29.42 | 2. 한눈에 보기, 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 29.84 | 2. 한눈에 보기, 시점별 반복 5회의 한계, 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 30 | 1. 결론, 2. 한눈에 보기 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md; 계산: baseline rps about 30 (30.31 at the median repetition), round-1 result | 일치 |
| 보고서 | 30.31 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 30.69 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 32 | 2. 한눈에 보기, 8. 측정의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 32.0 | 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 계산: 29.07 / 22.03 - 1 = 32.0% | 일치 |
| 보고서 | 32.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 32.9 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 33 | 8. 측정의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md; 계산: stage gap 6 -> 8 = 33% | 일치 |
| 보고서 | 33.07 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 33.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 34 | 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 5. 병목이 옮겨 간 길 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 34.06 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 35.7 | 6. 같은 부하에서의 변화 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 35.76 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 35.97 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 36.06 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 36.4 | 2. 한눈에 보기 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 36.42 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 36.53 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 39.4 | 6. 같은 부하에서의 변화 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 39.7 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 40 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 41 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 41.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 45.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 45.8 | 1. 결론, 2. 한눈에 보기 | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 46 | 8. 측정의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 49.6 | 6. 같은 부하에서의 변화 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 50 | 2. 한눈에 보기, 3. 측정 방법 요약, 기준선 (1회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 50.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 50.2 | 6. 같은 부하에서의 변화 | 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 51 | 7. 규약 변경 이력 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 52 | 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 9. 남은 병목과 후속 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 52.2 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 54 | 2. 한눈에 보기, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 9. 남은 병목과 후속 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md | 일치 |
| 보고서 | 54.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 55.6 | 개선 1 뒤 (2회차, 2026-12-07) | 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 60 | 6. 같은 부하에서의 변화 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md; 규약: epic.md | 일치 |
| 보고서 | 60.4 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 64.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 70.93 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 71.14 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 72.17 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 72.2 | 2. 한눈에 보기 | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 72.22 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 72.43 | 시점별 반복 5회의 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 73.2 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 74 | 2. 한눈에 보기, 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 74.0 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 74.3 | 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 76 | 2. 한눈에 보기, 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 76.1 | 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 80.7 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 82.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 82.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 84.9 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 85.2 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 85.3 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 87.0 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 89.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 89.2 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 90.8 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 92.1 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 93.89 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 94.2 | 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 94.61 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 95 | 1. 결론, 2. 한눈에 보기 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 analysis.md; 계산: improvement-3 rps about 95 (95.17 and 94.61 at the two median repetitions) | 일치 |
| 보고서 | 95.17 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 95.81 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 95.89 | 시점별 반복 5회의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 보고서 | 102.9 | 2. 한눈에 보기, 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-3 result.md; 계산: 22.03 / 10.86 = 2.029 (+102.9%), round-3 result | 일치 |
| 보고서 | 120 | 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| 보고서 | 180 | 3. 측정 방법 요약 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 360 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 386 | 개선 3 뒤 (마무리 측정, 2026-12-08~09) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| 보고서 | 412 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R1.db.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 보고서 | 500 | 1. 결론, 개선 3 뒤 (마무리 측정, 2026-12-08~09), 9. 남은 병목과 후속 | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: cleanup-before-R2.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 503 | 9. 남은 병목과 후속 | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R4.db.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 691 | 개선 2 뒤 (3회차, 2026-12-08) | 개선 3 원자료: R3.app.vmstat.txt; 개선 3 원자료: R4.db.vmstat.txt; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 715 | 개선 3 뒤 (마무리 측정, 2026-12-08~09), 9. 남은 병목과 후속 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.db.vmstat.txt | 일치 |
| 보고서 | 939 | 7. 규약 변경 이력 | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: R5.app.vmstat.txt; 규약: epic.md | 일치 |
| 보고서 | 992 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R3.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 1100 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R2.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 1329 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-2 result.md | 일치 |
| 보고서 | 1529 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.db.vmstat.txt; 개선 3 원자료: R5.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 보고서 | 1872 | 3. 측정 방법 요약 | 개선 3 원자료: R2.db.vmstat.txt; 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| 보고서 | 2026 | 부하 개선 루프 보고서: 기준선부터 개선 3까지, 기준선 (1회차, 2026-12-07), 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R1.app-log-counts.txt; 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 보고서 | 2168 | 개선 2 뒤 (3회차, 2026-12-08) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 보고서 | 2258 | 7. 규약 변경 이력 | 개선 3 원자료: R1.db.vmstat.txt; 개선 3 원자료: R2.app.vmstat.txt; 규약: epic.md | 일치 |
| 보고서 | 5000 | 개선 1 뒤 (2회차, 2026-12-07) | 개선 3 원자료: R3.db.vmstat.txt; 개선 3 원자료: R4.db.vmstat.txt; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 0 | 이렇게 쟀음, 이 숫자의 한계, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 0.5 | 스크립트 데이터 drawHero | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md; 규약: epic.md | 일치 |
| 아티팩트 | 0.7 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 1 | #hero, 병목은 DB와 앱 사이를 오가며 옮겨 감, 이렇게 쟀음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 1.1 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 1.3 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 1.7 | 스크립트 데이터 SAME, 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 1.8 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 2 | 병목은 DB와 앱 사이를 오가며 옮겨 감, 이렇게 쟀음, 남은 일 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 2.0 | 스크립트 데이터 SAME | 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 2.1 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 2.4 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 2.5 | 이렇게 쟀음, 스크립트 데이터 P, 스크립트 데이터 ST | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 2.9 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P, 스크립트 데이터 SAME | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md; 계산: (29.84 - 28.99) / 29.07 = 2.9% (also the stage-3 steal maximum of round 3) | 일치 |
| 아티팩트 | 3 | 병목은 DB와 앱 사이를 오가며 옮겨 감, 같은 부하에서 DB VM의 압박이 사라짐, 개선 3 뒤: 8단계부터 DB steal이 치솟음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 3.0 | 스크립트 데이터 SAME, 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 계산: max of improvement-3 stage-3 steal (1.7, 2.1, 2.1, 2.2, 3.0), analysis.md | 일치 |
| 아티팩트 | 3.1 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 3.3 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨 | 계산: 29.07 / 8.86 = 3.28, rounded | 일치 |
| 아티팩트 | 3.42 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 3.5 | 이렇게 쟀음, 스크립트 데이터 P, 스크립트 데이터 ST | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 3.8 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 3.88 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R5.app.dockerstats.txt | 일치 |
| 아티팩트 | 4 | 이렇게 쟀음, 스크립트 데이터 P, 스크립트 데이터 SAME | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 4.0 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 4.4 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 4.8 | 스크립트 데이터 P | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 5 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, #hero, 개선 3 뒤: 8단계부터 DB steal이 치솟음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 5.5 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 6 | 개선 3 뒤: 8단계부터 DB steal이 치솟음, 이렇게 쟀음, 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 7 | 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 7.11 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 7.20 | 스크립트 데이터 P | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 7.31 | 스크립트 데이터 P | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 7.53 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 7.6 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 7.61 | 스크립트 데이터 P | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 8 | 개선 3 뒤: 8단계부터 DB steal이 치솟음, 이렇게 쟀음, 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 8.5 | 스크립트 데이터 STEAL, 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 8.86 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 9 | 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 9.06 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 9.25 | 스크립트 데이터 P | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 9.48 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.app.dockerstats.txt | 일치 |
| 아티팩트 | 9.7 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 10 | #route, 개선 3 뒤: 8단계부터 DB steal이 치솟음, 이렇게 쟀음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 10.65 | 스크립트 데이터 P | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 10.74 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 10.86 | 스크립트 데이터 P | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 10.97 | 스크립트 데이터 P, 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 11 | 같은 부하에서 DB VM의 압박이 사라짐 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 11.18 | 스크립트 데이터 P | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 11.26 | 스크립트 데이터 P | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 11.8 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 12.0 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 12.6 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 12.62 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 13 | 이렇게 쟀음, 스크립트 데이터 FIX | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 13.33 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 13.91 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 14.0 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 14.4 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 14.5 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 14.76 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 15 | 스크립트 데이터 P | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: measurement-protocol.md | 일치 |
| 아티팩트 | 15.9 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 16.8 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 17 | 개선 3 뒤: 8단계부터 DB steal이 치솟음, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 17.4 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 17.9 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 18.14 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 18.5 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 18.68 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 19 | 남은 일, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 21.42 | 스크립트 데이터 P | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 21.52 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 21.76 | 스크립트 데이터 P | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 22.03 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 22.28 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 22.3 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 22.38 | 스크립트 데이터 P | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 22.48 | 스크립트 데이터 P | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 22.9 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 24 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 25.8 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 26.5 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 28 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 28.99 | 스크립트 데이터 P, 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 29.07 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 29.42 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 29.84 | 스크립트 데이터 P, 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 30 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md; 계산: baseline rps about 30 (30.31 at the median repetition), round-1 result | 일치 |
| 아티팩트 | 32 | 이 숫자의 한계, 스크립트 데이터 drawHero | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 32.8 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 32.9 | 스크립트 데이터 P | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 33 | 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md; 계산: stage gap 6 -> 8 = 33% | 일치 |
| 아티팩트 | 33.07 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 33.4 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| 아티팩트 | 34 | 남은 일, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 34.06 | 스크립트 데이터 FLOW | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 35.7 | 스크립트 데이터 SAME | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 36.4 | 스크립트 데이터 P | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 39.4 | 스크립트 데이터 SAME | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 39.7 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 41.4 | 스크립트 데이터 APP | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 45.3 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 45.8 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 46 | 이 숫자의 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 49.6 | 스크립트 데이터 SAME | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 50 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 50.1 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 50.2 | 스크립트 데이터 SAME | 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 51 | 이렇게 쟀음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 52 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| 아티팩트 | 52.2 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 54 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md | 일치 |
| 아티팩트 | 54.3 | 스크립트 데이터 STEAL | 개선 3 원자료: analysis.md | 일치 |
| 아티팩트 | 60 | 스크립트 데이터 drawProf | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md; 규약: epic.md | 일치 |
| 아티팩트 | 72.2 | 스크립트 데이터 P | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 74 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md | 일치 |
| 아티팩트 | 76 | 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 95 | 병목 세 개를 고쳐 버티는 부하가 3.3배가 됨, 스크립트 데이터 P | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 analysis.md; 계산: improvement-3 rps about 95 (95.17 and 94.61 at the two median repetitions) | 일치 |
| 아티팩트 | 120 | 이렇게 쟀음, 스크립트 데이터 drawHero | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 180 | 이렇게 쟀음 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| 아티팩트 | 500 | 남은 일 | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: cleanup-before-R2.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 503 | 남은 일 | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R4.db.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| 아티팩트 | 520 | 스크립트 데이터 drawProf | 개선 3 원자료: R1.app.vmstat.txt; 개선 3 원자료: R2.app.vmstat.txt | 일치 |
| 아티팩트 | 715 | 남은 일 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.db.vmstat.txt | 일치 |
| result.md G3 | 0 | 한계 단계(8)의 p95 (기준 1,000ms), 서버 자원 (단계별 유지 구간 평균, 5회 범위), 정리와 잔여 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 1 | 조건, 한계 단계(8)의 p95 (기준 1,000ms), 정리와 잔여 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 1.320 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 계산: 29.07 / 22.03 = 1.320 | 일치 |
| result.md G3 | 2 | 조건, 반복별 한계, PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 2.5 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 2.9 | 반복별 한계, 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md; 계산: (29.84 - 28.99) / 29.07 = 2.9% (also the stage-3 steal maximum of round 3) | 일치 |
| result.md G3 | 3 | 개선 3 효과 측정 (G3), 조건, 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 3.5 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 4 | 조건, PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 4.8 | 반복별 한계 | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 5 | 조건, 반복별 한계, 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 6 | 조건, 반복별 한계, 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 7 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 7.23 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script) | 일치 |
| result.md G3 | 8.0 | 조건 | 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: measurement-protocol.md | 일치 |
| result.md G3 | 8 | 조건, 반복별 한계, 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 8.36 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script) | 일치 |
| result.md G3 | 9 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 10 | 조건, 반복별 한계, 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 10.18 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script) | 일치 |
| result.md G3 | 11 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 11.08 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 11.1 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 11.4 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| result.md G3 | 12.70 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.dockerstats.txt | 일치 |
| result.md G3 | 12.7 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 13 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 14.3 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 14.5 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 15.1 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 15.9 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 16 | 조건 | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 16.9 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 17 | 반복별 한계, 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 17.9 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 18 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 19 | 반복별 한계, PAR 호출과 서버 로그, 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| result.md G3 | 19.8 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 20 | 서버 자원 (단계별 유지 구간 평균, 5회 범위), PAR 호출과 서버 로그 | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 21 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 22 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 22.03 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 23.1 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 24 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 24.1 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 25 | 반복별 한계, 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md; 계산: stage gap 8 -> 10 = 25% | 일치 |
| result.md G3 | 25.8 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-1 result.md | 일치 |
| result.md G3 | 26.5 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 28.2 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 28.3 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 28.99 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 29.07 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 result.md | 일치 |
| result.md G3 | 29.42 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 29.84 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 30 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md; 계산: baseline rps about 30 (30.31 at the median repetition), round-1 result | 일치 |
| result.md G3 | 32.0 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 계산: 29.07 / 22.03 - 1 = 32.0% | 일치 |
| result.md G3 | 32.8 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 33.07 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 33.4 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 34 | PAR 호출과 서버 로그, 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app-log-counts.txt; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 34.06 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 39.7 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 40 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 41.4 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 44 | 정리와 잔여 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 45.3 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 45.9 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 49.2 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 50 | 조건, 반복별 한계, 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 50.1 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 52 | 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-3 analysis.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 52.2 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 54 | 중단 규칙 판정 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md | 일치 |
| result.md G3 | 54.3 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 60.4 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 64.9 | 서버 자원 (단계별 유지 구간 평균, 5회 범위) | 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 72 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md; 계산: smallest stage-8 join p95 715 / 1000 = 71.5%, rounded to 72% | 일치 |
| result.md G3 | 87 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-3 result.md; 계산: 870 / 1000 = 87% | 일치 |
| result.md G3 | 93.89 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 94.61 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 95 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 analysis.md; 계산: improvement-3 rps about 95 (95.17 and 94.61 at the two median repetitions) | 일치 |
| result.md G3 | 95.17 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 95.81 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 95.89 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 113.86 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 114.34 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: analysis.md | 일치 |
| result.md G3 | 120 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| result.md G3 | 180 | 조건 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 360 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 368 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-3 result.md | 일치 |
| result.md G3 | 381 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 386 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 392 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R3.db.vmstat.txt | 일치 |
| result.md G3 | 401 | 정리와 잔여 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 402 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 405 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt | 일치 |
| result.md G3 | 422 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt | 일치 |
| result.md G3 | 428 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md; 규약: measurement-protocol.md | 일치 |
| result.md G3 | 430 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 437 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 450 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.db.vmstat.txt | 일치 |
| result.md G3 | 463 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt; 20261207-loadtest-round-3 result.md | 일치 |
| result.md G3 | 491 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.db.vmstat.txt | 일치 |
| result.md G3 | 500 | 정리와 잔여, PAR 호출과 서버 로그 | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: cleanup-before-R2.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 511 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R3.app.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-2 analysis.md | 일치 |
| result.md G3 | 609 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 620 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 624 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 638 | PAR 호출과 서버 로그 | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-2 result.md | 일치 |
| result.md G3 | 641 | PAR 호출과 서버 로그 | 개선 3 원자료: R1.app.dockerstats.txt; 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 673 | PAR 호출과 서버 로그 | 개선 3 원자료: R2.app-log-counts.txt; 개선 3 원자료: R3.app.vmstat.txt | 일치 |
| result.md G3 | 683 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R3.app.vmstat.txt | 일치 |
| result.md G3 | 692 | PAR 호출과 서버 로그 | 개선 3 원자료: R1.app-log-counts.txt; 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 693 | PAR 호출과 서버 로그 | 개선 3 원자료: R2.db.vmstat.txt; 개선 3 원자료: R4.app-log-counts.txt | 일치 |
| result.md G3 | 715 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.db.vmstat.txt | 일치 |
| result.md G3 | 735 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 747 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.dockerstats.txt | 일치 |
| result.md G3 | 760 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 860 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 870 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 1746 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 1872 | 조건 | 개선 3 원자료: R2.db.vmstat.txt; 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-2 result.md; 20261207-loadtest-round-3 result.md; 규약: epic.md | 일치 |
| result.md G3 | 1926 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 2026 | 조건 | 개선 3 원자료: R1.app-log-counts.txt; 개선 3 원자료: R1.app.dockerstats.txt; 20261207-loadtest-round-1 result.md; 20261207-loadtest-round-2 result.md; 규약: epic.md | 일치 |
| result.md G3 | 2168 | 한계 단계(8)의 p95 (기준 1,000ms) | 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 2208 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.db.vmstat.txt | 일치 |
| result.md G3 | 2385 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 2480 | 한계 단계(8)의 p95 (기준 1,000ms) | 개선 3 원자료: R2.app.vmstat.txt; 개선 3 원자료: R3.db.vmstat.txt; 20261207-loadtest-round-3 result.md; 20261207-loadtest-round-3 analysis.md | 일치 |
| result.md G3 | 2657 | 반복별 한계 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 3337 | PAR 호출과 서버 로그 | 개선 3 원자료: R4.app.vmstat.txt; 개선 3 원자료: R5.db.vmstat.txt; 계산: 692 + 673 + 641 + 693 + 638 | 일치 |
| result.md G3 | 4920 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R1.app.vmstat.txt | 일치 |
| result.md G3 | 5254 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R4.db.vmstat.txt | 일치 |
| result.md G3 | 5354 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R3.app.vmstat.txt | 일치 |
| result.md G3 | 5429 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R5.app.vmstat.txt | 일치 |
| result.md G3 | 5458 | PAR 호출과 서버 로그 | 개선 3 원자료: raw JSON (derived by this script); 개선 3 원자료: R2.app.vmstat.txt | 일치 |
| result.md G3 | 26415 | PAR 호출과 서버 로그 | 계산: 5,429 + 5,254 + 4,920 + 5,354 + 5,458 | 일치 |

## 결과 JSON에서 계산한 값

```
R1-1 flows 3.42 rps 12.12 verdict PASS
R1-1 fail_count 0
R1-1 GET /posts p95 185 185 fail% 0.00
R1-1 GET /posts/{uuid} p95 176 176 fail% 0.00
R1-1 GET /posts/author/{uuid} p95 131 131 fail% 0.00
R1-1 GET /users/me/parties p95 122 122 fail% 0.00
R1-1 GET /users/{uuid}/basic-info p95 113 113 fail% 0.00
R1-1 POST /posts/img/thumbnail/par/download p95 291 291 fail% 0.00
R1-1 POST /posts/{uuid}/img/original/par/download p95 100 100 fail% 0.00
R1-1 GET /notification-center/notices p95 134 134 fail% 0.00
R1-1 GET /notification-center/received-applications p95 99 99 fail% 0.00
R1-1 GET /notification-center/sent-applications p95 99 99 fail% 0.00
R1-1 POST /notification-center/notices/read p95 126 126 fail% 0.00
R1-1 POST /notification-center/received-applications/read p95 123 123 fail% 0.00
R1-1 POST /notification-center/sent-applications/read p95 132 132 fail% 0.00
R1-1 POST /parties/{uuid}/join-requests p95 225 225 fail% 0.00
R1-1 POST /parties p95 145 145 fail% 0.00
R1-1 POST /posts p95 70 70 fail% 0.00
R1-1 GET /chat/rooms/{uuid}/messages p95 77 77 fail% 0.00
R1-1 POST /chat/rooms/{uuid}/read p95 126 126 fail% 0.00
R1-1 WS open /ws-chat p95 48 48 fail% 0.00
R1-1 STOMP CONNECT p95 151 151 fail% 0.00
R1-1 STOMP SEND echo p95 154 154 fail% 0.00
R1-10 flows 33.69 rps 113.89 verdict FAIL
R1-10 fail_count 17
R1-10 GET /posts p95 4903 4,903 fail% 0.02
R1-10 GET /posts/{uuid} p95 5124 5,124 fail% 0.00
R1-10 GET /posts/author/{uuid} p95 4199 4,199 fail% 0.00
R1-10 GET /users/me/parties p95 4417 4,417 fail% 0.00
R1-10 GET /users/{uuid}/basic-info p95 4135 4,135 fail% 0.00
R1-10 POST /posts/img/thumbnail/par/download p95 563 563 fail% 0.00
R1-10 POST /posts/{uuid}/img/original/par/download p95 1093 1,093 fail% 0.00
R1-10 GET /notification-center/notices p95 4824 4,824 fail% 0.00
R1-10 GET /notification-center/received-applications p95 4135 4,135 fail% 0.17
R1-10 GET /notification-center/sent-applications p95 4416 4,416 fail% 0.00
R1-10 POST /notification-center/notices/read p95 4222 4,222 fail% 0.17
R1-10 POST /notification-center/received-applications/read p95 4953 4,953 fail% 0.00
R1-10 POST /notification-center/sent-applications/read p95 4400 4,400 fail% 0.00
R1-10 POST /parties/{uuid}/join-requests p95 6071 6,071 fail% 0.00
R1-10 POST /parties/{uuid}/join-requests/{applicant}/approve p95 7493 7,493 fail% 0.00
R1-10 POST /parties p95 5004 5,004 fail% 0.00
R1-10 POST /posts p95 4780 4,780 fail% 0.00
R1-10 GET /chat/rooms/{uuid}/messages p95 4199 4,199 fail% 0.00
R1-10 POST /chat/rooms/{uuid}/read p95 4694 4,694 fail% 0.00
R1-10 WS open /ws-chat p95 2208 2,208 fail% 0.00
R1-10 STOMP CONNECT p95 4302 4,302 fail% 10.18
R1-10 STOMP SEND echo p95 3382 3,382 fail% 0.36
R1-2.5 flows 9.08 rps 30.06 verdict PASS
R1-2.5 fail_count 0
R1-2.5 GET /posts p95 177 177 fail% 0.00
R1-2.5 GET /posts/{uuid} p95 178 178 fail% 0.00
R1-2.5 GET /posts/author/{uuid} p95 137 137 fail% 0.00
R1-2.5 GET /users/me/parties p95 113 113 fail% 0.00
R1-2.5 GET /users/{uuid}/basic-info p95 118 118 fail% 0.00
R1-2.5 POST /posts/img/thumbnail/par/download p95 102 102 fail% 0.00
R1-2.5 POST /posts/{uuid}/img/original/par/download p95 72 72 fail% 0.00
R1-2.5 GET /notification-center/notices p95 132 132 fail% 0.00
R1-2.5 GET /notification-center/received-applications p95 110 110 fail% 0.00
R1-2.5 GET /notification-center/sent-applications p95 122 122 fail% 0.00
R1-2.5 POST /notification-center/notices/read p95 80 80 fail% 0.00
R1-2.5 POST /notification-center/received-applications/read p95 114 114 fail% 0.00
R1-2.5 POST /notification-center/sent-applications/read p95 124 124 fail% 0.00
R1-2.5 POST /parties/{uuid}/join-requests p95 194 194 fail% 0.00
R1-2.5 POST /parties p95 153 153 fail% 0.00
R1-2.5 POST /posts p95 128 128 fail% 0.00
R1-2.5 GET /chat/rooms/{uuid}/messages p95 116 116 fail% 0.00
R1-2.5 POST /chat/rooms/{uuid}/read p95 109 109 fail% 0.00
R1-2.5 WS open /ws-chat p95 131 131 fail% 0.00
R1-2.5 STOMP CONNECT p95 139 139 fail% 0.00
R1-2.5 STOMP SEND echo p95 145 145 fail% 0.00
R1-2 flows 7.53 rps 24.70 verdict PASS
R1-2 fail_count 0
R1-2 GET /posts p95 179 179 fail% 0.00
R1-2 GET /posts/{uuid} p95 175 175 fail% 0.00
R1-2 GET /posts/author/{uuid} p95 119 119 fail% 0.00
R1-2 GET /users/me/parties p95 115 115 fail% 0.00
R1-2 GET /users/{uuid}/basic-info p95 121 121 fail% 0.00
R1-2 POST /posts/img/thumbnail/par/download p95 104 104 fail% 0.00
R1-2 POST /posts/{uuid}/img/original/par/download p95 106 106 fail% 0.00
R1-2 GET /notification-center/notices p95 128 128 fail% 0.00
R1-2 GET /notification-center/received-applications p95 111 111 fail% 0.00
R1-2 GET /notification-center/sent-applications p95 123 123 fail% 0.00
R1-2 POST /notification-center/notices/read p95 106 106 fail% 0.00
R1-2 POST /notification-center/received-applications/read p95 120 120 fail% 0.00
R1-2 POST /notification-center/sent-applications/read p95 123 123 fail% 0.00
R1-2 POST /parties/{uuid}/join-requests p95 180 180 fail% 0.00
R1-2 POST /parties p95 54 54 fail% 0.00
R1-2 POST /posts p95 63 63 fail% 0.00
R1-2 GET /chat/rooms/{uuid}/messages p95 110 110 fail% 0.00
R1-2 POST /chat/rooms/{uuid}/read p95 120 120 fail% 0.00
R1-2 WS open /ws-chat p95 51 51 fail% 0.00
R1-2 STOMP CONNECT p95 137 137 fail% 0.00
R1-2 STOMP SEND echo p95 140 140 fail% 0.00
R1-3.5 flows 13.33 rps 42.93 verdict PASS
R1-3.5 fail_count 0
R1-3.5 GET /posts p95 111 111 fail% 0.00
R1-3.5 GET /posts/{uuid} p95 126 126 fail% 0.00
R1-3.5 GET /posts/author/{uuid} p95 82 82 fail% 0.00
R1-3.5 GET /users/me/parties p95 55 55 fail% 0.00
R1-3.5 GET /users/{uuid}/basic-info p95 58 58 fail% 0.00
R1-3.5 POST /posts/img/thumbnail/par/download p95 152 152 fail% 0.00
R1-3.5 POST /posts/{uuid}/img/original/par/download p95 51 51 fail% 0.00
R1-3.5 GET /notification-center/notices p95 54 54 fail% 0.00
R1-3.5 GET /notification-center/received-applications p95 50 50 fail% 0.00
R1-3.5 GET /notification-center/sent-applications p95 61 61 fail% 0.00
R1-3.5 POST /notification-center/notices/read p95 61 61 fail% 0.00
R1-3.5 POST /notification-center/received-applications/read p95 66 66 fail% 0.00
R1-3.5 POST /notification-center/sent-applications/read p95 53 53 fail% 0.00
R1-3.5 POST /parties/{uuid}/join-requests p95 152 152 fail% 0.00
R1-3.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 177 177 fail% 0.00
R1-3.5 POST /parties p95 71 71 fail% 0.00
R1-3.5 POST /posts p95 81 81 fail% 0.00
R1-3.5 GET /chat/rooms/{uuid}/messages p95 76 76 fail% 0.00
R1-3.5 POST /chat/rooms/{uuid}/read p95 66 66 fail% 0.00
R1-3.5 WS open /ws-chat p95 47 47 fail% 0.00
R1-3.5 STOMP CONNECT p95 87 87 fail% 0.00
R1-3.5 STOMP SEND echo p95 85 85 fail% 0.00
R1-3 flows 10.97 rps 35.94 verdict PASS
R1-3 fail_count 0
R1-3 GET /posts p95 183 183 fail% 0.00
R1-3 GET /posts/{uuid} p95 186 186 fail% 0.00
R1-3 GET /posts/author/{uuid} p95 148 148 fail% 0.00
R1-3 GET /users/me/parties p95 127 127 fail% 0.00
R1-3 GET /users/{uuid}/basic-info p95 123 123 fail% 0.00
R1-3 POST /posts/img/thumbnail/par/download p95 109 109 fail% 0.00
R1-3 POST /posts/{uuid}/img/original/par/download p95 78 78 fail% 0.00
R1-3 GET /notification-center/notices p95 120 120 fail% 0.00
R1-3 GET /notification-center/received-applications p95 113 113 fail% 0.00
R1-3 GET /notification-center/sent-applications p95 109 109 fail% 0.00
R1-3 POST /notification-center/notices/read p95 109 109 fail% 0.00
R1-3 POST /notification-center/received-applications/read p95 117 117 fail% 0.00
R1-3 POST /notification-center/sent-applications/read p95 132 132 fail% 0.00
R1-3 POST /parties/{uuid}/join-requests p95 220 220 fail% 0.00
R1-3 POST /parties p95 284 284 fail% 0.00
R1-3 POST /posts p95 175 175 fail% 0.00
R1-3 GET /chat/rooms/{uuid}/messages p95 126 126 fail% 0.00
R1-3 POST /chat/rooms/{uuid}/read p95 128 128 fail% 0.00
R1-3 WS open /ws-chat p95 127 127 fail% 0.00
R1-3 STOMP CONNECT p95 97 97 fail% 0.00
R1-3 STOMP SEND echo p95 149 149 fail% 0.00
R1-4 flows 14.51 rps 47.34 verdict PASS
R1-4 fail_count 0
R1-4 GET /posts p95 112 112 fail% 0.00
R1-4 GET /posts/{uuid} p95 135 135 fail% 0.00
R1-4 GET /posts/author/{uuid} p95 82 82 fail% 0.00
R1-4 GET /users/me/parties p95 57 57 fail% 0.00
R1-4 GET /users/{uuid}/basic-info p95 65 65 fail% 0.00
R1-4 POST /posts/img/thumbnail/par/download p95 108 108 fail% 0.00
R1-4 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R1-4 GET /notification-center/notices p95 61 61 fail% 0.00
R1-4 GET /notification-center/received-applications p95 68 68 fail% 0.00
R1-4 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R1-4 POST /notification-center/notices/read p95 64 64 fail% 0.00
R1-4 POST /notification-center/received-applications/read p95 53 53 fail% 0.00
R1-4 POST /notification-center/sent-applications/read p95 50 50 fail% 0.00
R1-4 POST /parties/{uuid}/join-requests p95 138 138 fail% 0.00
R1-4 POST /parties p95 73 73 fail% 0.00
R1-4 POST /posts p95 94 94 fail% 0.00
R1-4 GET /chat/rooms/{uuid}/messages p95 88 88 fail% 0.00
R1-4 POST /chat/rooms/{uuid}/read p95 74 74 fail% 0.00
R1-4 WS open /ws-chat p95 46 46 fail% 0.00
R1-4 STOMP CONNECT p95 89 89 fail% 0.00
R1-4 STOMP SEND echo p95 97 97 fail% 0.00
R1-5 flows 18.57 rps 60.92 verdict PASS
R1-5 fail_count 0
R1-5 GET /posts p95 135 135 fail% 0.00
R1-5 GET /posts/{uuid} p95 181 181 fail% 0.00
R1-5 GET /posts/author/{uuid} p95 111 111 fail% 0.00
R1-5 GET /users/me/parties p95 80 80 fail% 0.00
R1-5 GET /users/{uuid}/basic-info p95 86 86 fail% 0.00
R1-5 POST /posts/img/thumbnail/par/download p95 237 237 fail% 0.00
R1-5 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R1-5 GET /notification-center/notices p95 78 78 fail% 0.00
R1-5 GET /notification-center/received-applications p95 82 82 fail% 0.00
R1-5 GET /notification-center/sent-applications p95 94 94 fail% 0.00
R1-5 POST /notification-center/notices/read p95 88 88 fail% 0.00
R1-5 POST /notification-center/received-applications/read p95 78 78 fail% 0.00
R1-5 POST /notification-center/sent-applications/read p95 77 77 fail% 0.00
R1-5 POST /parties/{uuid}/join-requests p95 199 199 fail% 0.00
R1-5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 312 312 fail% 0.00
R1-5 POST /parties p95 69 69 fail% 0.00
R1-5 POST /posts p95 83 83 fail% 0.00
R1-5 GET /chat/rooms/{uuid}/messages p95 89 89 fail% 0.00
R1-5 POST /chat/rooms/{uuid}/read p95 85 85 fail% 0.00
R1-5 WS open /ws-chat p95 46 46 fail% 0.00
R1-5 STOMP CONNECT p95 120 120 fail% 0.00
R1-5 STOMP SEND echo p95 116 116 fail% 0.00
R1-6 flows 21.52 rps 70.77 verdict PASS
R1-6 fail_count 0
R1-6 GET /posts p95 181 181 fail% 0.00
R1-6 GET /posts/{uuid} p95 233 233 fail% 0.00
R1-6 GET /posts/author/{uuid} p95 161 161 fail% 0.00
R1-6 GET /users/me/parties p95 99 99 fail% 0.00
R1-6 GET /users/{uuid}/basic-info p95 100 100 fail% 0.00
R1-6 POST /posts/img/thumbnail/par/download p95 198 198 fail% 0.00
R1-6 POST /posts/{uuid}/img/original/par/download p95 52 52 fail% 0.00
R1-6 GET /notification-center/notices p95 101 101 fail% 0.00
R1-6 GET /notification-center/received-applications p95 101 101 fail% 0.00
R1-6 GET /notification-center/sent-applications p95 110 110 fail% 0.00
R1-6 POST /notification-center/notices/read p95 101 101 fail% 0.00
R1-6 POST /notification-center/received-applications/read p95 114 114 fail% 0.00
R1-6 POST /notification-center/sent-applications/read p95 93 93 fail% 0.00
R1-6 POST /parties/{uuid}/join-requests p95 271 271 fail% 0.00
R1-6 POST /parties p95 119 119 fail% 0.00
R1-6 POST /posts p95 195 195 fail% 0.00
R1-6 GET /chat/rooms/{uuid}/messages p95 126 126 fail% 0.00
R1-6 POST /chat/rooms/{uuid}/read p95 104 104 fail% 0.00
R1-6 WS open /ws-chat p95 48 48 fail% 0.00
R1-6 STOMP CONNECT p95 158 158 fail% 0.00
R1-6 STOMP SEND echo p95 176 176 fail% 0.00
R1-8 flows 29.42 rps 95.81 verdict PASS
R1-8 fail_count 0
R1-8 GET /posts p95 430 430 fail% 0.00
R1-8 GET /posts/{uuid} p95 609 609 fail% 0.00
R1-8 GET /posts/author/{uuid} p95 399 399 fail% 0.00
R1-8 GET /users/me/parties p95 218 218 fail% 0.00
R1-8 GET /users/{uuid}/basic-info p95 219 219 fail% 0.00
R1-8 POST /posts/img/thumbnail/par/download p95 293 293 fail% 0.00
R1-8 POST /posts/{uuid}/img/original/par/download p95 137 137 fail% 0.00
R1-8 GET /notification-center/notices p95 259 259 fail% 0.00
R1-8 GET /notification-center/received-applications p95 217 217 fail% 0.00
R1-8 GET /notification-center/sent-applications p95 295 295 fail% 0.00
R1-8 POST /notification-center/notices/read p95 274 274 fail% 0.00
R1-8 POST /notification-center/received-applications/read p95 296 296 fail% 0.00
R1-8 POST /notification-center/sent-applications/read p95 225 225 fail% 0.00
R1-8 POST /parties/{uuid}/join-requests p95 735 735 fail% 0.00
R1-8 POST /parties/{uuid}/join-requests/{applicant}/approve p95 1200 1,200 fail% 0.00
R1-8 POST /parties p95 304 304 fail% 0.00
R1-8 POST /posts p95 384 384 fail% 0.00
R1-8 GET /chat/rooms/{uuid}/messages p95 401 401 fail% 0.00
R1-8 POST /chat/rooms/{uuid}/read p95 317 317 fail% 0.00
R1-8 WS open /ws-chat p95 47 47 fail% 0.00
R1-8 STOMP CONNECT p95 360 360 fail% 0.00
R1-8 STOMP SEND echo p95 402 402 fail% 0.00
R2-1 flows 3.71 rps 12.16 verdict PASS
R2-1 fail_count 0
R2-1 GET /posts p95 116 116 fail% 0.00
R2-1 GET /posts/{uuid} p95 121 121 fail% 0.00
R2-1 GET /posts/author/{uuid} p95 77 77 fail% 0.00
R2-1 GET /users/me/parties p95 54 54 fail% 0.00
R2-1 GET /users/{uuid}/basic-info p95 56 56 fail% 0.00
R2-1 POST /posts/img/thumbnail/par/download p95 50 50 fail% 0.00
R2-1 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R2-1 GET /notification-center/notices p95 52 52 fail% 0.00
R2-1 GET /notification-center/received-applications p95 48 48 fail% 0.00
R2-1 GET /notification-center/sent-applications p95 55 55 fail% 0.00
R2-1 POST /notification-center/notices/read p95 49 49 fail% 0.00
R2-1 POST /notification-center/received-applications/read p95 46 46 fail% 0.00
R2-1 POST /notification-center/sent-applications/read p95 60 60 fail% 0.00
R2-1 POST /parties/{uuid}/join-requests p95 140 140 fail% 0.00
R2-1 POST /parties p95 57 57 fail% 0.00
R2-1 POST /posts p95 75 75 fail% 0.00
R2-1 GET /chat/rooms/{uuid}/messages p95 54 54 fail% 0.00
R2-1 POST /chat/rooms/{uuid}/read p95 52 52 fail% 0.00
R2-1 WS open /ws-chat p95 48 48 fail% 0.00
R2-1 STOMP CONNECT p95 94 94 fail% 0.00
R2-1 STOMP SEND echo p95 81 81 fail% 0.00
R2-10 flows 33.61 rps 114.31 verdict FAIL
R2-10 fail_count 17
R2-10 GET /posts p95 5405 5,405 fail% 0.02
R2-10 GET /posts/{uuid} p95 5570 5,570 fail% 0.04
R2-10 GET /posts/author/{uuid} p95 4981 4,981 fail% 0.00
R2-10 GET /users/me/parties p95 4998 4,998 fail% 0.07
R2-10 GET /users/{uuid}/basic-info p95 4809 4,809 fail% 0.00
R2-10 POST /posts/img/thumbnail/par/download p95 436 436 fail% 0.00
R2-10 POST /posts/{uuid}/img/original/par/download p95 107 107 fail% 0.00
R2-10 GET /notification-center/notices p95 4802 4,802 fail% 0.00
R2-10 GET /notification-center/received-applications p95 4446 4,446 fail% 0.00
R2-10 GET /notification-center/sent-applications p95 5194 5,194 fail% 0.00
R2-10 POST /notification-center/notices/read p95 4802 4,802 fail% 0.00
R2-10 POST /notification-center/received-applications/read p95 4779 4,779 fail% 0.00
R2-10 POST /notification-center/sent-applications/read p95 4900 4,900 fail% 0.22
R2-10 POST /parties/{uuid}/join-requests p95 7248 7,248 fail% 0.00
R2-10 POST /parties/{uuid}/join-requests/{applicant}/approve p95 4900 4,900 fail% 0.00
R2-10 POST /parties p95 4960 4,960 fail% 0.00
R2-10 POST /posts p95 4982 4,982 fail% 0.00
R2-10 GET /chat/rooms/{uuid}/messages p95 4991 4,991 fail% 0.00
R2-10 POST /chat/rooms/{uuid}/read p95 5312 5,312 fail% 0.00
R2-10 WS open /ws-chat p95 2657 2,657 fail% 0.00
R2-10 STOMP CONNECT p95 4571 4,571 fail% 12.70
R2-10 STOMP SEND echo p95 3640 3,640 fail% 1.15
R2-2.5 flows 9.28 rps 30.27 verdict PASS
R2-2.5 fail_count 0
R2-2.5 GET /posts p95 113 113 fail% 0.00
R2-2.5 GET /posts/{uuid} p95 123 123 fail% 0.00
R2-2.5 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R2-2.5 GET /users/me/parties p95 55 55 fail% 0.00
R2-2.5 GET /users/{uuid}/basic-info p95 55 55 fail% 0.00
R2-2.5 POST /posts/img/thumbnail/par/download p95 48 48 fail% 0.00
R2-2.5 POST /posts/{uuid}/img/original/par/download p95 53 53 fail% 0.00
R2-2.5 GET /notification-center/notices p95 60 60 fail% 0.00
R2-2.5 GET /notification-center/received-applications p95 53 53 fail% 0.00
R2-2.5 GET /notification-center/sent-applications p95 59 59 fail% 0.00
R2-2.5 POST /notification-center/notices/read p95 55 55 fail% 0.00
R2-2.5 POST /notification-center/received-applications/read p95 43 43 fail% 0.00
R2-2.5 POST /notification-center/sent-applications/read p95 61 61 fail% 0.00
R2-2.5 POST /parties/{uuid}/join-requests p95 152 152 fail% 0.00
R2-2.5 POST /parties p95 82 82 fail% 0.00
R2-2.5 POST /posts p95 90 90 fail% 0.00
R2-2.5 GET /chat/rooms/{uuid}/messages p95 80 80 fail% 0.00
R2-2.5 POST /chat/rooms/{uuid}/read p95 63 63 fail% 0.00
R2-2.5 WS open /ws-chat p95 50 50 fail% 0.00
R2-2.5 STOMP CONNECT p95 93 93 fail% 0.00
R2-2.5 STOMP SEND echo p95 83 83 fail% 0.00
R2-2 flows 7.39 rps 25.09 verdict PASS
R2-2 fail_count 0
R2-2 GET /posts p95 113 113 fail% 0.00
R2-2 GET /posts/{uuid} p95 123 123 fail% 0.00
R2-2 GET /posts/author/{uuid} p95 76 76 fail% 0.00
R2-2 GET /users/me/parties p95 55 55 fail% 0.00
R2-2 GET /users/{uuid}/basic-info p95 56 56 fail% 0.00
R2-2 POST /posts/img/thumbnail/par/download p95 49 49 fail% 0.00
R2-2 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R2-2 GET /notification-center/notices p95 57 57 fail% 0.00
R2-2 GET /notification-center/received-applications p95 50 50 fail% 0.00
R2-2 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R2-2 POST /notification-center/notices/read p95 56 56 fail% 0.00
R2-2 POST /notification-center/received-applications/read p95 41 41 fail% 0.00
R2-2 POST /notification-center/sent-applications/read p95 57 57 fail% 0.00
R2-2 POST /parties/{uuid}/join-requests p95 137 137 fail% 0.00
R2-2 POST /parties p95 73 73 fail% 0.00
R2-2 POST /posts p95 78 78 fail% 0.00
R2-2 GET /chat/rooms/{uuid}/messages p95 59 59 fail% 0.00
R2-2 POST /chat/rooms/{uuid}/read p95 54 54 fail% 0.00
R2-2 WS open /ws-chat p95 46 46 fail% 0.00
R2-2 STOMP CONNECT p95 91 91 fail% 0.00
R2-2 STOMP SEND echo p95 82 82 fail% 0.00
R2-3.5 flows 12.62 rps 41.08 verdict PASS
R2-3.5 fail_count 0
R2-3.5 GET /posts p95 113 113 fail% 0.00
R2-3.5 GET /posts/{uuid} p95 128 128 fail% 0.00
R2-3.5 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R2-3.5 GET /users/me/parties p95 57 57 fail% 0.00
R2-3.5 GET /users/{uuid}/basic-info p95 58 58 fail% 0.00
R2-3.5 POST /posts/img/thumbnail/par/download p95 89 89 fail% 0.00
R2-3.5 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R2-3.5 GET /notification-center/notices p95 61 61 fail% 0.00
R2-3.5 GET /notification-center/received-applications p95 59 59 fail% 0.00
R2-3.5 GET /notification-center/sent-applications p95 61 61 fail% 0.00
R2-3.5 POST /notification-center/notices/read p95 56 56 fail% 0.00
R2-3.5 POST /notification-center/received-applications/read p95 55 55 fail% 0.00
R2-3.5 POST /notification-center/sent-applications/read p95 56 56 fail% 0.00
R2-3.5 POST /parties/{uuid}/join-requests p95 149 149 fail% 0.00
R2-3.5 POST /parties p95 68 68 fail% 0.00
R2-3.5 POST /posts p95 78 78 fail% 0.00
R2-3.5 GET /chat/rooms/{uuid}/messages p95 76 76 fail% 0.00
R2-3.5 POST /chat/rooms/{uuid}/read p95 67 67 fail% 0.00
R2-3.5 WS open /ws-chat p95 47 47 fail% 0.00
R2-3.5 STOMP CONNECT p95 92 92 fail% 0.00
R2-3.5 STOMP SEND echo p95 84 84 fail% 0.00
R2-3 flows 10.97 rps 35.78 verdict PASS
R2-3 fail_count 0
R2-3 GET /posts p95 112 112 fail% 0.00
R2-3 GET /posts/{uuid} p95 130 130 fail% 0.00
R2-3 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R2-3 GET /users/me/parties p95 57 57 fail% 0.00
R2-3 GET /users/{uuid}/basic-info p95 58 58 fail% 0.00
R2-3 POST /posts/img/thumbnail/par/download p95 48 48 fail% 0.00
R2-3 POST /posts/{uuid}/img/original/par/download p95 49 49 fail% 0.00
R2-3 GET /notification-center/notices p95 57 57 fail% 0.00
R2-3 GET /notification-center/received-applications p95 58 58 fail% 0.00
R2-3 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R2-3 POST /notification-center/notices/read p95 65 65 fail% 0.00
R2-3 POST /notification-center/received-applications/read p95 59 59 fail% 0.00
R2-3 POST /notification-center/sent-applications/read p95 54 54 fail% 0.00
R2-3 POST /parties/{uuid}/join-requests p95 158 158 fail% 0.00
R2-3 POST /parties/{uuid}/join-requests/{applicant}/approve p95 227 227 fail% 0.00
R2-3 POST /parties p95 73 73 fail% 0.00
R2-3 POST /posts p95 79 79 fail% 0.00
R2-3 GET /chat/rooms/{uuid}/messages p95 81 81 fail% 0.00
R2-3 POST /chat/rooms/{uuid}/read p95 64 64 fail% 0.00
R2-3 WS open /ws-chat p95 48 48 fail% 0.00
R2-3 STOMP CONNECT p95 93 93 fail% 0.00
R2-3 STOMP SEND echo p95 93 93 fail% 0.00
R2-4 flows 14.76 rps 47.45 verdict PASS
R2-4 fail_count 0
R2-4 GET /posts p95 120 120 fail% 0.00
R2-4 GET /posts/{uuid} p95 144 144 fail% 0.00
R2-4 GET /posts/author/{uuid} p95 95 95 fail% 0.00
R2-4 GET /users/me/parties p95 60 60 fail% 0.00
R2-4 GET /users/{uuid}/basic-info p95 67 67 fail% 0.00
R2-4 POST /posts/img/thumbnail/par/download p95 143 143 fail% 0.00
R2-4 POST /posts/{uuid}/img/original/par/download p95 47 47 fail% 0.00
R2-4 GET /notification-center/notices p95 64 64 fail% 0.00
R2-4 GET /notification-center/received-applications p95 70 70 fail% 0.00
R2-4 GET /notification-center/sent-applications p95 78 78 fail% 0.00
R2-4 POST /notification-center/notices/read p95 68 68 fail% 0.00
R2-4 POST /notification-center/received-applications/read p95 68 68 fail% 0.00
R2-4 POST /notification-center/sent-applications/read p95 58 58 fail% 0.00
R2-4 POST /parties/{uuid}/join-requests p95 177 177 fail% 0.00
R2-4 POST /parties/{uuid}/join-requests/{applicant}/approve p95 166 166 fail% 0.00
R2-4 POST /parties p95 131 131 fail% 0.00
R2-4 POST /posts p95 97 97 fail% 0.00
R2-4 GET /chat/rooms/{uuid}/messages p95 82 82 fail% 0.00
R2-4 POST /chat/rooms/{uuid}/read p95 70 70 fail% 0.00
R2-4 WS open /ws-chat p95 48 48 fail% 0.00
R2-4 STOMP CONNECT p95 113 113 fail% 0.00
R2-4 STOMP SEND echo p95 94 94 fail% 0.00
R2-5 flows 18.14 rps 60.11 verdict PASS
R2-5 fail_count 0
R2-5 GET /posts p95 132 132 fail% 0.00
R2-5 GET /posts/{uuid} p95 179 179 fail% 0.00
R2-5 GET /posts/author/{uuid} p95 110 110 fail% 0.00
R2-5 GET /users/me/parties p95 79 79 fail% 0.00
R2-5 GET /users/{uuid}/basic-info p95 85 85 fail% 0.00
R2-5 POST /posts/img/thumbnail/par/download p95 195 195 fail% 0.00
R2-5 POST /posts/{uuid}/img/original/par/download p95 51 51 fail% 0.00
R2-5 GET /notification-center/notices p95 74 74 fail% 0.00
R2-5 GET /notification-center/received-applications p95 84 84 fail% 0.00
R2-5 GET /notification-center/sent-applications p95 93 93 fail% 0.00
R2-5 POST /notification-center/notices/read p95 88 88 fail% 0.00
R2-5 POST /notification-center/received-applications/read p95 60 60 fail% 0.00
R2-5 POST /notification-center/sent-applications/read p95 77 77 fail% 0.00
R2-5 POST /parties/{uuid}/join-requests p95 219 219 fail% 0.00
R2-5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 248 248 fail% 0.00
R2-5 POST /parties p95 95 95 fail% 0.00
R2-5 POST /posts p95 157 157 fail% 0.00
R2-5 GET /chat/rooms/{uuid}/messages p95 94 94 fail% 0.00
R2-5 POST /chat/rooms/{uuid}/read p95 88 88 fail% 0.00
R2-5 WS open /ws-chat p95 47 47 fail% 0.00
R2-5 STOMP CONNECT p95 113 113 fail% 0.00
R2-5 STOMP SEND echo p95 121 121 fail% 0.00
R2-6 flows 21.68 rps 70.58 verdict PASS
R2-6 fail_count 0
R2-6 GET /posts p95 182 182 fail% 0.00
R2-6 GET /posts/{uuid} p95 237 237 fail% 0.00
R2-6 GET /posts/author/{uuid} p95 177 177 fail% 0.00
R2-6 GET /users/me/parties p95 102 102 fail% 0.00
R2-6 GET /users/{uuid}/basic-info p95 104 104 fail% 0.00
R2-6 POST /posts/img/thumbnail/par/download p95 156 156 fail% 0.00
R2-6 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R2-6 GET /notification-center/notices p95 98 98 fail% 0.00
R2-6 GET /notification-center/received-applications p95 101 101 fail% 0.00
R2-6 GET /notification-center/sent-applications p95 108 108 fail% 0.00
R2-6 POST /notification-center/notices/read p95 100 100 fail% 0.00
R2-6 POST /notification-center/received-applications/read p95 92 92 fail% 0.00
R2-6 POST /notification-center/sent-applications/read p95 90 90 fail% 0.00
R2-6 POST /parties/{uuid}/join-requests p95 299 299 fail% 0.00
R2-6 POST /parties/{uuid}/join-requests/{applicant}/approve p95 229 229 fail% 0.00
R2-6 POST /parties p95 146 146 fail% 0.00
R2-6 POST /posts p95 167 167 fail% 0.00
R2-6 GET /chat/rooms/{uuid}/messages p95 119 119 fail% 0.00
R2-6 POST /chat/rooms/{uuid}/read p95 108 108 fail% 0.00
R2-6 WS open /ws-chat p95 47 47 fail% 0.00
R2-6 STOMP CONNECT p95 160 160 fail% 0.00
R2-6 STOMP SEND echo p95 168 168 fail% 0.00
R2-8 flows 29.07 rps 95.17 verdict PASS
R2-8 fail_count 0
R2-8 GET /posts p95 491 491 fail% 0.00
R2-8 GET /posts/{uuid} p95 683 683 fail% 0.00
R2-8 GET /posts/author/{uuid} p95 409 409 fail% 0.00
R2-8 GET /users/me/parties p95 278 278 fail% 0.00
R2-8 GET /users/{uuid}/basic-info p95 274 274 fail% 0.00
R2-8 POST /posts/img/thumbnail/par/download p95 243 243 fail% 0.00
R2-8 POST /posts/{uuid}/img/original/par/download p95 88 88 fail% 0.00
R2-8 GET /notification-center/notices p95 282 282 fail% 0.00
R2-8 GET /notification-center/received-applications p95 285 285 fail% 0.00
R2-8 GET /notification-center/sent-applications p95 301 301 fail% 0.00
R2-8 POST /notification-center/notices/read p95 291 291 fail% 0.00
R2-8 POST /notification-center/received-applications/read p95 262 262 fail% 0.00
R2-8 POST /notification-center/sent-applications/read p95 238 238 fail% 0.00
R2-8 POST /parties/{uuid}/join-requests p95 870 870 fail% 0.00
R2-8 POST /parties/{uuid}/join-requests/{applicant}/approve p95 1007 1,007 fail% 0.00
R2-8 POST /parties p95 319 319 fail% 0.00
R2-8 POST /posts p95 409 409 fail% 0.00
R2-8 GET /chat/rooms/{uuid}/messages p95 482 482 fail% 0.00
R2-8 POST /chat/rooms/{uuid}/read p95 311 311 fail% 0.00
R2-8 WS open /ws-chat p95 48 48 fail% 0.00
R2-8 STOMP CONNECT p95 392 392 fail% 0.00
R2-8 STOMP SEND echo p95 437 437 fail% 0.00
R3-1 flows 3.55 rps 11.67 verdict PASS
R3-1 fail_count 0
R3-1 GET /posts p95 119 119 fail% 0.00
R3-1 GET /posts/{uuid} p95 124 124 fail% 0.00
R3-1 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R3-1 GET /users/me/parties p95 58 58 fail% 0.00
R3-1 GET /users/{uuid}/basic-info p95 55 55 fail% 0.00
R3-1 POST /posts/img/thumbnail/par/download p95 259 259 fail% 0.00
R3-1 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R3-1 GET /notification-center/notices p95 61 61 fail% 0.00
R3-1 GET /notification-center/received-applications p95 55 55 fail% 0.00
R3-1 GET /notification-center/sent-applications p95 53 53 fail% 0.00
R3-1 POST /notification-center/notices/read p95 53 53 fail% 0.00
R3-1 POST /notification-center/received-applications/read p95 51 51 fail% 0.00
R3-1 POST /notification-center/sent-applications/read p95 63 63 fail% 0.00
R3-1 POST /parties/{uuid}/join-requests p95 139 139 fail% 0.00
R3-1 POST /parties p95 74 74 fail% 0.00
R3-1 POST /posts p95 76 76 fail% 0.00
R3-1 GET /chat/rooms/{uuid}/messages p95 57 57 fail% 0.00
R3-1 POST /chat/rooms/{uuid}/read p95 54 54 fail% 0.00
R3-1 WS open /ws-chat p95 48 48 fail% 0.00
R3-1 STOMP CONNECT p95 97 97 fail% 0.00
R3-1 STOMP SEND echo p95 87 87 fail% 0.00
R3-10 flows 33.07 rps 114.28 verdict FAIL
R3-10 fail_count 17
R3-10 GET /posts p95 5194 5,194 fail% 0.08
R3-10 GET /posts/{uuid} p95 5409 5,409 fail% 0.00
R3-10 GET /posts/author/{uuid} p95 4786 4,786 fail% 0.00
R3-10 GET /users/me/parties p95 4579 4,579 fail% 0.02
R3-10 GET /users/{uuid}/basic-info p95 4529 4,529 fail% 0.00
R3-10 POST /posts/img/thumbnail/par/download p95 458 458 fail% 0.00
R3-10 POST /posts/{uuid}/img/original/par/download p95 158 158 fail% 0.00
R3-10 GET /notification-center/notices p95 4957 4,957 fail% 0.00
R3-10 GET /notification-center/received-applications p95 4388 4,388 fail% 0.00
R3-10 GET /notification-center/sent-applications p95 4759 4,759 fail% 0.33
R3-10 POST /notification-center/notices/read p95 4585 4,585 fail% 0.00
R3-10 POST /notification-center/received-applications/read p95 5104 5,104 fail% 0.00
R3-10 POST /notification-center/sent-applications/read p95 4745 4,745 fail% 0.00
R3-10 POST /parties/{uuid}/join-requests p95 7183 7,183 fail% 0.00
R3-10 POST /parties/{uuid}/join-requests/{applicant}/approve p95 6891 6,891 fail% 0.00
R3-10 POST /parties p95 5054 5,054 fail% 0.00
R3-10 POST /posts p95 4355 4,355 fail% 0.00
R3-10 GET /chat/rooms/{uuid}/messages p95 4486 4,486 fail% 0.00
R3-10 POST /chat/rooms/{uuid}/read p95 5258 5,258 fail% 0.00
R3-10 WS open /ws-chat p95 2385 2,385 fail% 0.00
R3-10 STOMP CONNECT p95 4670 4,670 fail% 11.08
R3-10 STOMP SEND echo p95 3666 3,666 fail% 1.42
R3-2.5 flows 9.06 rps 30.61 verdict PASS
R3-2.5 fail_count 0
R3-2.5 GET /posts p95 128 128 fail% 0.00
R3-2.5 GET /posts/{uuid} p95 143 143 fail% 0.00
R3-2.5 GET /posts/author/{uuid} p95 115 115 fail% 0.00
R3-2.5 GET /users/me/parties p95 62 62 fail% 0.00
R3-2.5 GET /users/{uuid}/basic-info p95 61 61 fail% 0.00
R3-2.5 POST /posts/img/thumbnail/par/download p95 50 50 fail% 0.00
R3-2.5 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R3-2.5 GET /notification-center/notices p95 95 95 fail% 0.00
R3-2.5 GET /notification-center/received-applications p95 93 93 fail% 0.00
R3-2.5 GET /notification-center/sent-applications p95 75 75 fail% 0.00
R3-2.5 POST /notification-center/notices/read p95 67 67 fail% 0.00
R3-2.5 POST /notification-center/received-applications/read p95 45 45 fail% 0.00
R3-2.5 POST /notification-center/sent-applications/read p95 65 65 fail% 0.00
R3-2.5 POST /parties/{uuid}/join-requests p95 158 158 fail% 0.00
R3-2.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 525 525 fail% 0.00
R3-2.5 POST /parties p95 83 83 fail% 0.00
R3-2.5 POST /posts p95 88 88 fail% 0.00
R3-2.5 GET /chat/rooms/{uuid}/messages p95 93 93 fail% 0.00
R3-2.5 POST /chat/rooms/{uuid}/read p95 95 95 fail% 0.00
R3-2.5 WS open /ws-chat p95 45 45 fail% 0.00
R3-2.5 STOMP CONNECT p95 112 112 fail% 0.00
R3-2.5 STOMP SEND echo p95 104 104 fail% 0.00
R3-2 flows 7.19 rps 24.61 verdict PASS
R3-2 fail_count 0
R3-2 GET /posts p95 119 119 fail% 0.00
R3-2 GET /posts/{uuid} p95 121 121 fail% 0.00
R3-2 GET /posts/author/{uuid} p95 78 78 fail% 0.00
R3-2 GET /users/me/parties p95 55 55 fail% 0.00
R3-2 GET /users/{uuid}/basic-info p95 58 58 fail% 0.00
R3-2 POST /posts/img/thumbnail/par/download p95 54 54 fail% 0.00
R3-2 POST /posts/{uuid}/img/original/par/download p95 54 54 fail% 0.00
R3-2 GET /notification-center/notices p95 60 60 fail% 0.00
R3-2 GET /notification-center/received-applications p95 58 58 fail% 0.00
R3-2 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R3-2 POST /notification-center/notices/read p95 55 55 fail% 0.00
R3-2 POST /notification-center/received-applications/read p95 41 41 fail% 0.00
R3-2 POST /notification-center/sent-applications/read p95 57 57 fail% 0.00
R3-2 POST /parties/{uuid}/join-requests p95 145 145 fail% 0.00
R3-2 POST /parties p95 60 60 fail% 0.00
R3-2 POST /posts p95 81 81 fail% 0.00
R3-2 GET /chat/rooms/{uuid}/messages p95 68 68 fail% 0.00
R3-2 POST /chat/rooms/{uuid}/read p95 89 89 fail% 0.00
R3-2 WS open /ws-chat p95 48 48 fail% 0.00
R3-2 STOMP CONNECT p95 101 101 fail% 0.00
R3-2 STOMP SEND echo p95 117 117 fail% 0.00
R3-3.5 flows 12.98 rps 42.51 verdict PASS
R3-3.5 fail_count 0
R3-3.5 GET /posts p95 116 116 fail% 0.00
R3-3.5 GET /posts/{uuid} p95 139 139 fail% 0.00
R3-3.5 GET /posts/author/{uuid} p95 89 89 fail% 0.00
R3-3.5 GET /users/me/parties p95 62 62 fail% 0.00
R3-3.5 GET /users/{uuid}/basic-info p95 70 70 fail% 0.00
R3-3.5 POST /posts/img/thumbnail/par/download p95 85 85 fail% 0.00
R3-3.5 POST /posts/{uuid}/img/original/par/download p95 49 49 fail% 0.00
R3-3.5 GET /notification-center/notices p95 75 75 fail% 0.00
R3-3.5 GET /notification-center/received-applications p95 62 62 fail% 0.00
R3-3.5 GET /notification-center/sent-applications p95 73 73 fail% 0.00
R3-3.5 POST /notification-center/notices/read p95 67 67 fail% 0.00
R3-3.5 POST /notification-center/received-applications/read p95 71 71 fail% 0.00
R3-3.5 POST /notification-center/sent-applications/read p95 80 80 fail% 0.00
R3-3.5 POST /parties/{uuid}/join-requests p95 197 197 fail% 0.00
R3-3.5 POST /parties p95 138 138 fail% 0.00
R3-3.5 POST /posts p95 89 89 fail% 0.00
R3-3.5 GET /chat/rooms/{uuid}/messages p95 87 87 fail% 0.00
R3-3.5 POST /chat/rooms/{uuid}/read p95 65 65 fail% 0.00
R3-3.5 WS open /ws-chat p95 46 46 fail% 0.00
R3-3.5 STOMP CONNECT p95 96 96 fail% 0.00
R3-3.5 STOMP SEND echo p95 99 99 fail% 0.00
R3-3 flows 10.74 rps 35.50 verdict PASS
R3-3 fail_count 0
R3-3 GET /posts p95 111 111 fail% 0.00
R3-3 GET /posts/{uuid} p95 127 127 fail% 0.00
R3-3 GET /posts/author/{uuid} p95 86 86 fail% 0.00
R3-3 GET /users/me/parties p95 56 56 fail% 0.00
R3-3 GET /users/{uuid}/basic-info p95 60 60 fail% 0.00
R3-3 POST /posts/img/thumbnail/par/download p95 91 91 fail% 0.00
R3-3 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R3-3 GET /notification-center/notices p95 57 57 fail% 0.00
R3-3 GET /notification-center/received-applications p95 51 51 fail% 0.00
R3-3 GET /notification-center/sent-applications p95 59 59 fail% 0.00
R3-3 POST /notification-center/notices/read p95 51 51 fail% 0.00
R3-3 POST /notification-center/received-applications/read p95 44 44 fail% 0.00
R3-3 POST /notification-center/sent-applications/read p95 55 55 fail% 0.00
R3-3 POST /parties/{uuid}/join-requests p95 136 136 fail% 0.00
R3-3 POST /parties p95 83 83 fail% 0.00
R3-3 POST /posts p95 108 108 fail% 0.00
R3-3 GET /chat/rooms/{uuid}/messages p95 79 79 fail% 0.00
R3-3 POST /chat/rooms/{uuid}/read p95 66 66 fail% 0.00
R3-3 WS open /ws-chat p95 47 47 fail% 0.00
R3-3 STOMP CONNECT p95 91 91 fail% 0.00
R3-3 STOMP SEND echo p95 83 83 fail% 0.00
R3-4 flows 13.91 rps 45.42 verdict PASS
R3-4 fail_count 0
R3-4 GET /posts p95 111 111 fail% 0.00
R3-4 GET /posts/{uuid} p95 133 133 fail% 0.00
R3-4 GET /posts/author/{uuid} p95 80 80 fail% 0.00
R3-4 GET /users/me/parties p95 58 58 fail% 0.00
R3-4 GET /users/{uuid}/basic-info p95 60 60 fail% 0.00
R3-4 POST /posts/img/thumbnail/par/download p95 234 234 fail% 0.00
R3-4 POST /posts/{uuid}/img/original/par/download p95 55 55 fail% 0.00
R3-4 GET /notification-center/notices p95 56 56 fail% 0.00
R3-4 GET /notification-center/received-applications p95 64 64 fail% 0.00
R3-4 GET /notification-center/sent-applications p95 67 67 fail% 0.00
R3-4 POST /notification-center/notices/read p95 67 67 fail% 0.00
R3-4 POST /notification-center/received-applications/read p95 73 73 fail% 0.00
R3-4 POST /notification-center/sent-applications/read p95 58 58 fail% 0.00
R3-4 POST /parties/{uuid}/join-requests p95 171 171 fail% 0.00
R3-4 POST /parties/{uuid}/join-requests/{applicant}/approve p95 185 185 fail% 0.00
R3-4 POST /parties p95 98 98 fail% 0.00
R3-4 POST /posts p95 115 115 fail% 0.00
R3-4 GET /chat/rooms/{uuid}/messages p95 94 94 fail% 0.00
R3-4 POST /chat/rooms/{uuid}/read p95 69 69 fail% 0.00
R3-4 WS open /ws-chat p95 46 46 fail% 0.00
R3-4 STOMP CONNECT p95 91 91 fail% 0.00
R3-4 STOMP SEND echo p95 84 84 fail% 0.00
R3-5 flows 18.64 rps 60.68 verdict PASS
R3-5 fail_count 0
R3-5 GET /posts p95 120 120 fail% 0.00
R3-5 GET /posts/{uuid} p95 170 170 fail% 0.00
R3-5 GET /posts/author/{uuid} p95 102 102 fail% 0.00
R3-5 GET /users/me/parties p95 75 75 fail% 0.00
R3-5 GET /users/{uuid}/basic-info p95 82 82 fail% 0.00
R3-5 POST /posts/img/thumbnail/par/download p95 216 216 fail% 0.00
R3-5 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R3-5 GET /notification-center/notices p95 71 71 fail% 0.00
R3-5 GET /notification-center/received-applications p95 84 84 fail% 0.00
R3-5 GET /notification-center/sent-applications p95 87 87 fail% 0.00
R3-5 POST /notification-center/notices/read p95 85 85 fail% 0.00
R3-5 POST /notification-center/received-applications/read p95 59 59 fail% 0.00
R3-5 POST /notification-center/sent-applications/read p95 74 74 fail% 0.00
R3-5 POST /parties/{uuid}/join-requests p95 208 208 fail% 0.00
R3-5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 227 227 fail% 0.00
R3-5 POST /parties p95 70 70 fail% 0.00
R3-5 POST /posts p95 104 104 fail% 0.00
R3-5 GET /chat/rooms/{uuid}/messages p95 96 96 fail% 0.00
R3-5 POST /chat/rooms/{uuid}/read p95 84 84 fail% 0.00
R3-5 WS open /ws-chat p95 46 46 fail% 0.00
R3-5 STOMP CONNECT p95 118 118 fail% 0.00
R3-5 STOMP SEND echo p95 114 114 fail% 0.00
R3-6 flows 21.71 rps 70.94 verdict PASS
R3-6 fail_count 0
R3-6 GET /posts p95 202 202 fail% 0.00
R3-6 GET /posts/{uuid} p95 287 287 fail% 0.00
R3-6 GET /posts/author/{uuid} p95 180 180 fail% 0.00
R3-6 GET /users/me/parties p95 109 109 fail% 0.00
R3-6 GET /users/{uuid}/basic-info p95 108 108 fail% 0.00
R3-6 POST /posts/img/thumbnail/par/download p95 196 196 fail% 0.00
R3-6 POST /posts/{uuid}/img/original/par/download p95 53 53 fail% 0.00
R3-6 GET /notification-center/notices p95 105 105 fail% 0.00
R3-6 GET /notification-center/received-applications p95 105 105 fail% 0.00
R3-6 GET /notification-center/sent-applications p95 113 113 fail% 0.00
R3-6 POST /notification-center/notices/read p95 110 110 fail% 0.00
R3-6 POST /notification-center/received-applications/read p95 102 102 fail% 0.00
R3-6 POST /notification-center/sent-applications/read p95 105 105 fail% 0.00
R3-6 POST /parties/{uuid}/join-requests p95 369 369 fail% 0.00
R3-6 POST /parties/{uuid}/join-requests/{applicant}/approve p95 289 289 fail% 0.00
R3-6 POST /parties p95 501 501 fail% 0.00
R3-6 POST /posts p95 902 902 fail% 0.00
R3-6 GET /chat/rooms/{uuid}/messages p95 170 170 fail% 0.00
R3-6 POST /chat/rooms/{uuid}/read p95 125 125 fail% 0.00
R3-6 WS open /ws-chat p95 45 45 fail% 0.00
R3-6 STOMP CONNECT p95 164 164 fail% 0.00
R3-6 STOMP SEND echo p95 186 186 fail% 0.00
R3-8 flows 29.07 rps 94.61 verdict PASS
R3-8 fail_count 0
R3-8 GET /posts p95 422 422 fail% 0.00
R3-8 GET /posts/{uuid} p95 624 624 fail% 0.00
R3-8 GET /posts/author/{uuid} p95 399 399 fail% 0.00
R3-8 GET /users/me/parties p95 214 214 fail% 0.00
R3-8 GET /users/{uuid}/basic-info p95 220 220 fail% 0.00
R3-8 POST /posts/img/thumbnail/par/download p95 278 278 fail% 0.00
R3-8 POST /posts/{uuid}/img/original/par/download p95 57 57 fail% 0.00
R3-8 GET /notification-center/notices p95 261 261 fail% 0.00
R3-8 GET /notification-center/received-applications p95 217 217 fail% 0.00
R3-8 GET /notification-center/sent-applications p95 298 298 fail% 0.00
R3-8 POST /notification-center/notices/read p95 286 286 fail% 0.00
R3-8 POST /notification-center/received-applications/read p95 206 206 fail% 0.00
R3-8 POST /notification-center/sent-applications/read p95 202 202 fail% 0.00
R3-8 POST /parties/{uuid}/join-requests p95 715 715 fail% 0.00
R3-8 POST /parties/{uuid}/join-requests/{applicant}/approve p95 888 888 fail% 0.00
R3-8 POST /parties p95 297 297 fail% 0.00
R3-8 POST /posts p95 320 320 fail% 0.00
R3-8 GET /chat/rooms/{uuid}/messages p95 402 402 fail% 0.00
R3-8 POST /chat/rooms/{uuid}/read p95 297 297 fail% 0.00
R3-8 WS open /ws-chat p95 46 46 fail% 0.00
R3-8 STOMP CONNECT p95 368 368 fail% 0.00
R3-8 STOMP SEND echo p95 386 386 fail% 0.00
R4-1 flows 3.88 rps 12.67 verdict PASS
R4-1 fail_count 0
R4-1 GET /posts p95 117 117 fail% 0.00
R4-1 GET /posts/{uuid} p95 122 122 fail% 0.00
R4-1 GET /posts/author/{uuid} p95 76 76 fail% 0.00
R4-1 GET /users/me/parties p95 55 55 fail% 0.00
R4-1 GET /users/{uuid}/basic-info p95 57 57 fail% 0.00
R4-1 POST /posts/img/thumbnail/par/download p95 58 58 fail% 0.00
R4-1 POST /posts/{uuid}/img/original/par/download p95 55 55 fail% 0.00
R4-1 GET /notification-center/notices p95 58 58 fail% 0.00
R4-1 GET /notification-center/received-applications p95 50 50 fail% 0.00
R4-1 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R4-1 POST /notification-center/notices/read p95 54 54 fail% 0.00
R4-1 POST /notification-center/received-applications/read p95 89 89 fail% 0.00
R4-1 POST /notification-center/sent-applications/read p95 61 61 fail% 0.00
R4-1 POST /parties/{uuid}/join-requests p95 152 152 fail% 0.00
R4-1 POST /parties p95 75 75 fail% 0.00
R4-1 POST /posts p95 70 70 fail% 0.00
R4-1 GET /chat/rooms/{uuid}/messages p95 53 53 fail% 0.00
R4-1 POST /chat/rooms/{uuid}/read p95 59 59 fail% 0.00
R4-1 WS open /ws-chat p95 47 47 fail% 0.00
R4-1 STOMP CONNECT p95 84 84 fail% 0.00
R4-1 STOMP SEND echo p95 82 82 fail% 0.00
R4-10 flows 34.06 rps 113.86 verdict FAIL
R4-10 fail_count 19
R4-10 GET /posts p95 4716 4,716 fail% 0.04
R4-10 GET /posts/{uuid} p95 4901 4,901 fail% 0.00
R4-10 GET /posts/author/{uuid} p95 4120 4,120 fail% 0.00
R4-10 GET /users/me/parties p95 4088 4,088 fail% 0.02
R4-10 GET /users/{uuid}/basic-info p95 3916 3,916 fail% 0.04
R4-10 POST /posts/img/thumbnail/par/download p95 311 311 fail% 0.00
R4-10 POST /posts/{uuid}/img/original/par/download p95 85 85 fail% 0.00
R4-10 GET /notification-center/notices p95 4376 4,376 fail% 0.00
R4-10 GET /notification-center/received-applications p95 3971 3,971 fail% 0.16
R4-10 GET /notification-center/sent-applications p95 4414 4,414 fail% 0.00
R4-10 POST /notification-center/notices/read p95 4197 4,197 fail% 0.00
R4-10 POST /notification-center/received-applications/read p95 4284 4,284 fail% 0.00
R4-10 POST /notification-center/sent-applications/read p95 4559 4,559 fail% 0.00
R4-10 POST /parties/{uuid}/join-requests p95 6835 6,835 fail% 0.00
R4-10 POST /parties/{uuid}/join-requests/{applicant}/approve p95 6193 6,193 fail% 0.00
R4-10 POST /parties p95 5271 5,271 fail% 0.00
R4-10 POST /posts p95 4323 4,323 fail% 0.00
R4-10 GET /chat/rooms/{uuid}/messages p95 4303 4,303 fail% 0.00
R4-10 POST /chat/rooms/{uuid}/read p95 4807 4,807 fail% 0.00
R4-10 WS open /ws-chat p95 1926 1,926 fail% 0.00
R4-10 STOMP CONNECT p95 4398 4,398 fail% 8.36
R4-10 STOMP SEND echo p95 3502 3,502 fail% 0.19
R4-2.5 flows 9.48 rps 30.47 verdict PASS
R4-2.5 fail_count 0
R4-2.5 GET /posts p95 109 109 fail% 0.00
R4-2.5 GET /posts/{uuid} p95 117 117 fail% 0.00
R4-2.5 GET /posts/author/{uuid} p95 73 73 fail% 0.00
R4-2.5 GET /users/me/parties p95 54 54 fail% 0.00
R4-2.5 GET /users/{uuid}/basic-info p95 53 53 fail% 0.00
R4-2.5 POST /posts/img/thumbnail/par/download p95 47 47 fail% 0.00
R4-2.5 POST /posts/{uuid}/img/original/par/download p95 50 50 fail% 0.00
R4-2.5 GET /notification-center/notices p95 55 55 fail% 0.00
R4-2.5 GET /notification-center/received-applications p95 53 53 fail% 0.00
R4-2.5 GET /notification-center/sent-applications p95 56 56 fail% 0.00
R4-2.5 POST /notification-center/notices/read p95 49 49 fail% 0.00
R4-2.5 POST /notification-center/received-applications/read p95 40 40 fail% 0.00
R4-2.5 POST /notification-center/sent-applications/read p95 53 53 fail% 0.00
R4-2.5 POST /parties/{uuid}/join-requests p95 137 137 fail% 0.00
R4-2.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 172 172 fail% 0.00
R4-2.5 POST /parties p95 65 65 fail% 0.00
R4-2.5 POST /posts p95 69 69 fail% 0.00
R4-2.5 GET /chat/rooms/{uuid}/messages p95 78 78 fail% 0.00
R4-2.5 POST /chat/rooms/{uuid}/read p95 62 62 fail% 0.00
R4-2.5 WS open /ws-chat p95 48 48 fail% 0.00
R4-2.5 STOMP CONNECT p95 81 81 fail% 0.00
R4-2.5 STOMP SEND echo p95 81 81 fail% 0.00
R4-2 flows 7.11 rps 24.19 verdict PASS
R4-2 fail_count 0
R4-2 GET /posts p95 112 112 fail% 0.00
R4-2 GET /posts/{uuid} p95 117 117 fail% 0.00
R4-2 GET /posts/author/{uuid} p95 76 76 fail% 0.00
R4-2 GET /users/me/parties p95 54 54 fail% 0.00
R4-2 GET /users/{uuid}/basic-info p95 53 53 fail% 0.00
R4-2 POST /posts/img/thumbnail/par/download p95 67 67 fail% 0.00
R4-2 POST /posts/{uuid}/img/original/par/download p95 45 45 fail% 0.00
R4-2 GET /notification-center/notices p95 57 57 fail% 0.00
R4-2 GET /notification-center/received-applications p95 50 50 fail% 0.00
R4-2 GET /notification-center/sent-applications p95 59 59 fail% 0.00
R4-2 POST /notification-center/notices/read p95 50 50 fail% 0.00
R4-2 POST /notification-center/received-applications/read p95 47 47 fail% 0.00
R4-2 POST /notification-center/sent-applications/read p95 57 57 fail% 0.00
R4-2 POST /parties/{uuid}/join-requests p95 141 141 fail% 0.00
R4-2 POST /parties p95 88 88 fail% 0.00
R4-2 POST /posts p95 73 73 fail% 0.00
R4-2 GET /chat/rooms/{uuid}/messages p95 66 66 fail% 0.00
R4-2 POST /chat/rooms/{uuid}/read p95 53 53 fail% 0.00
R4-2 WS open /ws-chat p95 47 47 fail% 0.00
R4-2 STOMP CONNECT p95 88 88 fail% 0.00
R4-2 STOMP SEND echo p95 84 84 fail% 0.00
R4-3.5 flows 12.73 rps 41.45 verdict PASS
R4-3.5 fail_count 0
R4-3.5 GET /posts p95 116 116 fail% 0.00
R4-3.5 GET /posts/{uuid} p95 131 131 fail% 0.00
R4-3.5 GET /posts/author/{uuid} p95 84 84 fail% 0.00
R4-3.5 GET /users/me/parties p95 58 58 fail% 0.00
R4-3.5 GET /users/{uuid}/basic-info p95 63 63 fail% 0.00
R4-3.5 POST /posts/img/thumbnail/par/download p95 69 69 fail% 0.00
R4-3.5 POST /posts/{uuid}/img/original/par/download p95 45 45 fail% 0.00
R4-3.5 GET /notification-center/notices p95 63 63 fail% 0.00
R4-3.5 GET /notification-center/received-applications p95 56 56 fail% 0.00
R4-3.5 GET /notification-center/sent-applications p95 65 65 fail% 0.00
R4-3.5 POST /notification-center/notices/read p95 68 68 fail% 0.00
R4-3.5 POST /notification-center/received-applications/read p95 52 52 fail% 0.00
R4-3.5 POST /notification-center/sent-applications/read p95 61 61 fail% 0.00
R4-3.5 POST /parties/{uuid}/join-requests p95 155 155 fail% 0.00
R4-3.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 191 191 fail% 0.00
R4-3.5 POST /parties p95 72 72 fail% 0.00
R4-3.5 POST /posts p95 85 85 fail% 0.00
R4-3.5 GET /chat/rooms/{uuid}/messages p95 86 86 fail% 0.00
R4-3.5 POST /chat/rooms/{uuid}/read p95 66 66 fail% 0.00
R4-3.5 WS open /ws-chat p95 50 50 fail% 0.00
R4-3.5 STOMP CONNECT p95 95 95 fail% 0.00
R4-3.5 STOMP SEND echo p95 95 95 fail% 0.00
R4-3 flows 10.95 rps 36.06 verdict PASS
R4-3 fail_count 0
R4-3 GET /posts p95 111 111 fail% 0.00
R4-3 GET /posts/{uuid} p95 120 120 fail% 0.00
R4-3 GET /posts/author/{uuid} p95 74 74 fail% 0.00
R4-3 GET /users/me/parties p95 54 54 fail% 0.00
R4-3 GET /users/{uuid}/basic-info p95 54 54 fail% 0.00
R4-3 POST /posts/img/thumbnail/par/download p95 141 141 fail% 0.00
R4-3 POST /posts/{uuid}/img/original/par/download p95 51 51 fail% 0.00
R4-3 GET /notification-center/notices p95 55 55 fail% 0.00
R4-3 GET /notification-center/received-applications p95 51 51 fail% 0.00
R4-3 GET /notification-center/sent-applications p95 58 58 fail% 0.00
R4-3 POST /notification-center/notices/read p95 53 53 fail% 0.00
R4-3 POST /notification-center/received-applications/read p95 52 52 fail% 0.00
R4-3 POST /notification-center/sent-applications/read p95 51 51 fail% 0.00
R4-3 POST /parties/{uuid}/join-requests p95 140 140 fail% 0.00
R4-3 POST /parties/{uuid}/join-requests/{applicant}/approve p95 176 176 fail% 0.00
R4-3 POST /parties p95 72 72 fail% 0.00
R4-3 POST /posts p95 80 80 fail% 0.00
R4-3 GET /chat/rooms/{uuid}/messages p95 78 78 fail% 0.00
R4-3 POST /chat/rooms/{uuid}/read p95 60 60 fail% 0.00
R4-3 WS open /ws-chat p95 48 48 fail% 0.00
R4-3 STOMP CONNECT p95 88 88 fail% 0.00
R4-3 STOMP SEND echo p95 84 84 fail% 0.00
R4-4 flows 14.44 rps 47.96 verdict PASS
R4-4 fail_count 0
R4-4 GET /posts p95 112 112 fail% 0.00
R4-4 GET /posts/{uuid} p95 132 132 fail% 0.00
R4-4 GET /posts/author/{uuid} p95 95 95 fail% 0.00
R4-4 GET /users/me/parties p95 58 58 fail% 0.00
R4-4 GET /users/{uuid}/basic-info p95 62 62 fail% 0.00
R4-4 POST /posts/img/thumbnail/par/download p95 231 231 fail% 0.00
R4-4 POST /posts/{uuid}/img/original/par/download p95 45 45 fail% 0.00
R4-4 GET /notification-center/notices p95 64 64 fail% 0.00
R4-4 GET /notification-center/received-applications p95 57 57 fail% 0.00
R4-4 GET /notification-center/sent-applications p95 58 58 fail% 0.00
R4-4 POST /notification-center/notices/read p95 62 62 fail% 0.00
R4-4 POST /notification-center/received-applications/read p95 54 54 fail% 0.00
R4-4 POST /notification-center/sent-applications/read p95 58 58 fail% 0.00
R4-4 POST /parties/{uuid}/join-requests p95 181 181 fail% 0.00
R4-4 POST /parties/{uuid}/join-requests/{applicant}/approve p95 211 211 fail% 0.00
R4-4 POST /parties p95 76 76 fail% 0.00
R4-4 POST /posts p95 86 86 fail% 0.00
R4-4 GET /chat/rooms/{uuid}/messages p95 82 82 fail% 0.00
R4-4 POST /chat/rooms/{uuid}/read p95 79 79 fail% 0.00
R4-4 WS open /ws-chat p95 46 46 fail% 0.00
R4-4 STOMP CONNECT p95 99 99 fail% 0.00
R4-4 STOMP SEND echo p95 91 91 fail% 0.00
R4-5 flows 18.68 rps 59.63 verdict PASS
R4-5 fail_count 0
R4-5 GET /posts p95 135 135 fail% 0.00
R4-5 GET /posts/{uuid} p95 185 185 fail% 0.00
R4-5 GET /posts/author/{uuid} p95 113 113 fail% 0.00
R4-5 GET /users/me/parties p95 81 81 fail% 0.00
R4-5 GET /users/{uuid}/basic-info p95 86 86 fail% 0.00
R4-5 POST /posts/img/thumbnail/par/download p95 186 186 fail% 0.00
R4-5 POST /posts/{uuid}/img/original/par/download p95 44 44 fail% 0.00
R4-5 GET /notification-center/notices p95 82 82 fail% 0.00
R4-5 GET /notification-center/received-applications p95 89 89 fail% 0.00
R4-5 GET /notification-center/sent-applications p95 95 95 fail% 0.00
R4-5 POST /notification-center/notices/read p95 91 91 fail% 0.00
R4-5 POST /notification-center/received-applications/read p95 85 85 fail% 0.00
R4-5 POST /notification-center/sent-applications/read p95 80 80 fail% 0.00
R4-5 POST /parties/{uuid}/join-requests p95 243 243 fail% 0.00
R4-5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 368 368 fail% 0.00
R4-5 POST /parties p95 116 116 fail% 0.00
R4-5 POST /posts p95 134 134 fail% 0.00
R4-5 GET /chat/rooms/{uuid}/messages p95 94 94 fail% 0.00
R4-5 POST /chat/rooms/{uuid}/read p95 92 92 fail% 0.00
R4-5 WS open /ws-chat p95 47 47 fail% 0.00
R4-5 STOMP CONNECT p95 132 132 fail% 0.00
R4-5 STOMP SEND echo p95 141 141 fail% 0.00
R4-6 flows 21.64 rps 70.87 verdict PASS
R4-6 fail_count 0
R4-6 GET /posts p95 193 193 fail% 0.00
R4-6 GET /posts/{uuid} p95 262 262 fail% 0.00
R4-6 GET /posts/author/{uuid} p95 174 174 fail% 0.00
R4-6 GET /users/me/parties p95 102 102 fail% 0.00
R4-6 GET /users/{uuid}/basic-info p95 104 104 fail% 0.00
R4-6 POST /posts/img/thumbnail/par/download p95 211 211 fail% 0.00
R4-6 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R4-6 GET /notification-center/notices p95 103 103 fail% 0.00
R4-6 GET /notification-center/received-applications p95 104 104 fail% 0.00
R4-6 GET /notification-center/sent-applications p95 110 110 fail% 0.00
R4-6 POST /notification-center/notices/read p95 106 106 fail% 0.00
R4-6 POST /notification-center/received-applications/read p95 96 96 fail% 0.00
R4-6 POST /notification-center/sent-applications/read p95 98 98 fail% 0.00
R4-6 POST /parties/{uuid}/join-requests p95 293 293 fail% 0.00
R4-6 POST /parties/{uuid}/join-requests/{applicant}/approve p95 483 483 fail% 0.00
R4-6 POST /parties p95 136 136 fail% 0.00
R4-6 POST /posts p95 135 135 fail% 0.00
R4-6 GET /chat/rooms/{uuid}/messages p95 119 119 fail% 0.00
R4-6 POST /chat/rooms/{uuid}/read p95 107 107 fail% 0.00
R4-6 WS open /ws-chat p95 46 46 fail% 0.00
R4-6 STOMP CONNECT p95 165 165 fail% 0.00
R4-6 STOMP SEND echo p95 170 170 fail% 0.00
R4-8 flows 29.84 rps 95.89 verdict PASS
R4-8 fail_count 0
R4-8 GET /posts p95 511 511 fail% 0.00
R4-8 GET /posts/{uuid} p95 747 747 fail% 0.00
R4-8 GET /posts/author/{uuid} p95 483 483 fail% 0.00
R4-8 GET /users/me/parties p95 293 293 fail% 0.00
R4-8 GET /users/{uuid}/basic-info p95 297 297 fail% 0.00
R4-8 POST /posts/img/thumbnail/par/download p95 338 338 fail% 0.00
R4-8 POST /posts/{uuid}/img/original/par/download p95 136 136 fail% 0.00
R4-8 GET /notification-center/notices p95 311 311 fail% 0.00
R4-8 GET /notification-center/received-applications p95 303 303 fail% 0.00
R4-8 GET /notification-center/sent-applications p95 316 316 fail% 0.00
R4-8 POST /notification-center/notices/read p95 305 305 fail% 0.00
R4-8 POST /notification-center/received-applications/read p95 249 249 fail% 0.00
R4-8 POST /notification-center/sent-applications/read p95 267 267 fail% 0.00
R4-8 POST /parties/{uuid}/join-requests p95 860 860 fail% 0.00
R4-8 POST /parties/{uuid}/join-requests/{applicant}/approve p95 1109 1,109 fail% 0.00
R4-8 POST /parties p95 325 325 fail% 0.00
R4-8 POST /posts p95 487 487 fail% 0.00
R4-8 GET /chat/rooms/{uuid}/messages p95 428 428 fail% 0.00
R4-8 POST /chat/rooms/{uuid}/read p95 328 328 fail% 0.00
R4-8 WS open /ws-chat p95 45 45 fail% 0.00
R4-8 STOMP CONNECT p95 463 463 fail% 0.00
R4-8 STOMP SEND echo p95 428 428 fail% 0.00
R5-1 flows 3.69 rps 12.52 verdict PASS
R5-1 fail_count 0
R5-1 GET /posts p95 123 123 fail% 0.00
R5-1 GET /posts/{uuid} p95 127 127 fail% 0.00
R5-1 GET /posts/author/{uuid} p95 77 77 fail% 0.00
R5-1 GET /users/me/parties p95 59 59 fail% 0.00
R5-1 GET /users/{uuid}/basic-info p95 59 59 fail% 0.00
R5-1 POST /posts/img/thumbnail/par/download p95 58 58 fail% 0.00
R5-1 POST /posts/{uuid}/img/original/par/download p95 45 45 fail% 0.00
R5-1 GET /notification-center/notices p95 62 62 fail% 0.00
R5-1 GET /notification-center/received-applications p95 77 77 fail% 0.00
R5-1 GET /notification-center/sent-applications p95 64 64 fail% 0.00
R5-1 POST /notification-center/notices/read p95 58 58 fail% 0.00
R5-1 POST /notification-center/received-applications/read p95 51 51 fail% 0.00
R5-1 POST /notification-center/sent-applications/read p95 60 60 fail% 0.00
R5-1 POST /parties/{uuid}/join-requests p95 301 301 fail% 0.00
R5-1 POST /parties p95 64 64 fail% 0.00
R5-1 POST /posts p95 78 78 fail% 0.00
R5-1 GET /chat/rooms/{uuid}/messages p95 52 52 fail% 0.00
R5-1 POST /chat/rooms/{uuid}/read p95 59 59 fail% 0.00
R5-1 WS open /ws-chat p95 47 47 fail% 0.00
R5-1 STOMP CONNECT p95 102 102 fail% 0.00
R5-1 STOMP SEND echo p95 118 118 fail% 0.00
R5-10 flows 33.81 rps 114.34 verdict FAIL
R5-10 fail_count 19
R5-10 GET /posts p95 4650 4,650 fail% 0.04
R5-10 GET /posts/{uuid} p95 4714 4,714 fail% 0.04
R5-10 GET /posts/author/{uuid} p95 3829 3,829 fail% 0.00
R5-10 GET /users/me/parties p95 4086 4,086 fail% 0.02
R5-10 GET /users/{uuid}/basic-info p95 4011 4,011 fail% 0.00
R5-10 POST /posts/img/thumbnail/par/download p95 195 195 fail% 0.00
R5-10 POST /posts/{uuid}/img/original/par/download p95 452 452 fail% 0.00
R5-10 GET /notification-center/notices p95 4505 4,505 fail% 0.16
R5-10 GET /notification-center/received-applications p95 3712 3,712 fail% 0.16
R5-10 GET /notification-center/sent-applications p95 3989 3,989 fail% 0.00
R5-10 POST /notification-center/notices/read p95 3895 3,895 fail% 0.00
R5-10 POST /notification-center/received-applications/read p95 3882 3,882 fail% 0.00
R5-10 POST /notification-center/sent-applications/read p95 4075 4,075 fail% 0.00
R5-10 POST /parties/{uuid}/join-requests p95 5706 5,706 fail% 0.00
R5-10 POST /parties/{uuid}/join-requests/{applicant}/approve p95 5190 5,190 fail% 0.00
R5-10 POST /parties p95 4568 4,568 fail% 0.00
R5-10 POST /posts p95 3999 3,999 fail% 0.00
R5-10 GET /chat/rooms/{uuid}/messages p95 3982 3,982 fail% 0.00
R5-10 POST /chat/rooms/{uuid}/read p95 4139 4,139 fail% 0.00
R5-10 WS open /ws-chat p95 1746 1,746 fail% 0.00
R5-10 STOMP CONNECT p95 4193 4,193 fail% 7.23
R5-10 STOMP SEND echo p95 3277 3,277 fail% 0.18
R5-2.5 flows 9.37 rps 30.13 verdict PASS
R5-2.5 fail_count 0
R5-2.5 GET /posts p95 112 112 fail% 0.00
R5-2.5 GET /posts/{uuid} p95 117 117 fail% 0.00
R5-2.5 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R5-2.5 GET /users/me/parties p95 54 54 fail% 0.00
R5-2.5 GET /users/{uuid}/basic-info p95 53 53 fail% 0.00
R5-2.5 POST /posts/img/thumbnail/par/download p95 55 55 fail% 0.00
R5-2.5 POST /posts/{uuid}/img/original/par/download p95 51 51 fail% 0.00
R5-2.5 GET /notification-center/notices p95 59 59 fail% 0.00
R5-2.5 GET /notification-center/received-applications p95 53 53 fail% 0.00
R5-2.5 GET /notification-center/sent-applications p95 58 58 fail% 0.00
R5-2.5 POST /notification-center/notices/read p95 53 53 fail% 0.00
R5-2.5 POST /notification-center/received-applications/read p95 55 55 fail% 0.00
R5-2.5 POST /notification-center/sent-applications/read p95 54 54 fail% 0.00
R5-2.5 POST /parties/{uuid}/join-requests p95 146 146 fail% 0.00
R5-2.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 173 173 fail% 0.00
R5-2.5 POST /parties p95 65 65 fail% 0.00
R5-2.5 POST /posts p95 80 80 fail% 0.00
R5-2.5 GET /chat/rooms/{uuid}/messages p95 66 66 fail% 0.00
R5-2.5 POST /chat/rooms/{uuid}/read p95 58 58 fail% 0.00
R5-2.5 WS open /ws-chat p95 54 54 fail% 0.00
R5-2.5 STOMP CONNECT p95 83 83 fail% 0.00
R5-2.5 STOMP SEND echo p95 78 78 fail% 0.00
R5-2 flows 7.53 rps 24.24 verdict PASS
R5-2 fail_count 0
R5-2 GET /posts p95 110 110 fail% 0.00
R5-2 GET /posts/{uuid} p95 122 122 fail% 0.00
R5-2 GET /posts/author/{uuid} p95 77 77 fail% 0.00
R5-2 GET /users/me/parties p95 53 53 fail% 0.00
R5-2 GET /users/{uuid}/basic-info p95 53 53 fail% 0.00
R5-2 POST /posts/img/thumbnail/par/download p95 46 46 fail% 0.00
R5-2 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R5-2 GET /notification-center/notices p95 59 59 fail% 0.00
R5-2 GET /notification-center/received-applications p95 50 50 fail% 0.00
R5-2 GET /notification-center/sent-applications p95 59 59 fail% 0.00
R5-2 POST /notification-center/notices/read p95 54 54 fail% 0.00
R5-2 POST /notification-center/received-applications/read p95 46 46 fail% 0.00
R5-2 POST /notification-center/sent-applications/read p95 62 62 fail% 0.00
R5-2 POST /parties/{uuid}/join-requests p95 138 138 fail% 0.00
R5-2 POST /parties p95 74 74 fail% 0.00
R5-2 POST /posts p95 88 88 fail% 0.00
R5-2 GET /chat/rooms/{uuid}/messages p95 67 67 fail% 0.00
R5-2 POST /chat/rooms/{uuid}/read p95 62 62 fail% 0.00
R5-2 WS open /ws-chat p95 44 44 fail% 0.00
R5-2 STOMP CONNECT p95 100 100 fail% 0.00
R5-2 STOMP SEND echo p95 85 85 fail% 0.00
R5-3.5 flows 13.18 rps 42.88 verdict PASS
R5-3.5 fail_count 0
R5-3.5 GET /posts p95 111 111 fail% 0.00
R5-3.5 GET /posts/{uuid} p95 124 124 fail% 0.00
R5-3.5 GET /posts/author/{uuid} p95 79 79 fail% 0.00
R5-3.5 GET /users/me/parties p95 58 58 fail% 0.00
R5-3.5 GET /users/{uuid}/basic-info p95 56 56 fail% 0.00
R5-3.5 POST /posts/img/thumbnail/par/download p95 54 54 fail% 0.00
R5-3.5 POST /posts/{uuid}/img/original/par/download p95 50 50 fail% 0.00
R5-3.5 GET /notification-center/notices p95 57 57 fail% 0.00
R5-3.5 GET /notification-center/received-applications p95 53 53 fail% 0.00
R5-3.5 GET /notification-center/sent-applications p95 60 60 fail% 0.00
R5-3.5 POST /notification-center/notices/read p95 60 60 fail% 0.00
R5-3.5 POST /notification-center/received-applications/read p95 54 54 fail% 0.00
R5-3.5 POST /notification-center/sent-applications/read p95 57 57 fail% 0.00
R5-3.5 POST /parties/{uuid}/join-requests p95 168 168 fail% 0.00
R5-3.5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 191 191 fail% 0.00
R5-3.5 POST /parties p95 68 68 fail% 0.00
R5-3.5 POST /posts p95 77 77 fail% 0.00
R5-3.5 GET /chat/rooms/{uuid}/messages p95 76 76 fail% 0.00
R5-3.5 POST /chat/rooms/{uuid}/read p95 58 58 fail% 0.00
R5-3.5 WS open /ws-chat p95 46 46 fail% 0.00
R5-3.5 STOMP CONNECT p95 89 89 fail% 0.00
R5-3.5 STOMP SEND echo p95 87 87 fail% 0.00
R5-3 flows 10.97 rps 36.53 verdict PASS
R5-3 fail_count 0
R5-3 GET /posts p95 111 111 fail% 0.00
R5-3 GET /posts/{uuid} p95 121 121 fail% 0.00
R5-3 GET /posts/author/{uuid} p95 75 75 fail% 0.00
R5-3 GET /users/me/parties p95 55 55 fail% 0.00
R5-3 GET /users/{uuid}/basic-info p95 54 54 fail% 0.00
R5-3 POST /posts/img/thumbnail/par/download p95 52 52 fail% 0.00
R5-3 POST /posts/{uuid}/img/original/par/download p95 46 46 fail% 0.00
R5-3 GET /notification-center/notices p95 53 53 fail% 0.00
R5-3 GET /notification-center/received-applications p95 52 52 fail% 0.00
R5-3 GET /notification-center/sent-applications p95 67 67 fail% 0.00
R5-3 POST /notification-center/notices/read p95 57 57 fail% 0.00
R5-3 POST /notification-center/received-applications/read p95 39 39 fail% 0.00
R5-3 POST /notification-center/sent-applications/read p95 57 57 fail% 0.00
R5-3 POST /parties/{uuid}/join-requests p95 145 145 fail% 0.00
R5-3 POST /parties/{uuid}/join-requests/{applicant}/approve p95 196 196 fail% 0.00
R5-3 POST /parties p95 119 119 fail% 0.00
R5-3 POST /posts p95 120 120 fail% 0.00
R5-3 GET /chat/rooms/{uuid}/messages p95 75 75 fail% 0.00
R5-3 POST /chat/rooms/{uuid}/read p95 68 68 fail% 0.00
R5-3 WS open /ws-chat p95 46 46 fail% 0.00
R5-3 STOMP CONNECT p95 91 91 fail% 0.00
R5-3 STOMP SEND echo p95 80 80 fail% 0.00
R5-4 flows 14.63 rps 47.59 verdict PASS
R5-4 fail_count 0
R5-4 GET /posts p95 113 113 fail% 0.00
R5-4 GET /posts/{uuid} p95 130 130 fail% 0.00
R5-4 GET /posts/author/{uuid} p95 86 86 fail% 0.00
R5-4 GET /users/me/parties p95 60 60 fail% 0.00
R5-4 GET /users/{uuid}/basic-info p95 61 61 fail% 0.00
R5-4 POST /posts/img/thumbnail/par/download p95 242 242 fail% 0.00
R5-4 POST /posts/{uuid}/img/original/par/download p95 56 56 fail% 0.00
R5-4 GET /notification-center/notices p95 60 60 fail% 0.00
R5-4 GET /notification-center/received-applications p95 59 59 fail% 0.00
R5-4 GET /notification-center/sent-applications p95 64 64 fail% 0.00
R5-4 POST /notification-center/notices/read p95 55 55 fail% 0.00
R5-4 POST /notification-center/received-applications/read p95 50 50 fail% 0.00
R5-4 POST /notification-center/sent-applications/read p95 56 56 fail% 0.00
R5-4 POST /parties/{uuid}/join-requests p95 155 155 fail% 0.00
R5-4 POST /parties p95 66 66 fail% 0.00
R5-4 POST /posts p95 93 93 fail% 0.00
R5-4 GET /chat/rooms/{uuid}/messages p95 88 88 fail% 0.00
R5-4 POST /chat/rooms/{uuid}/read p95 73 73 fail% 0.00
R5-4 WS open /ws-chat p95 46 46 fail% 0.00
R5-4 STOMP CONNECT p95 92 92 fail% 0.00
R5-4 STOMP SEND echo p95 89 89 fail% 0.00
R5-5 flows 18.54 rps 60.69 verdict PASS
R5-5 fail_count 0
R5-5 GET /posts p95 134 134 fail% 0.00
R5-5 GET /posts/{uuid} p95 191 191 fail% 0.00
R5-5 GET /posts/author/{uuid} p95 116 116 fail% 0.00
R5-5 GET /users/me/parties p95 81 81 fail% 0.00
R5-5 GET /users/{uuid}/basic-info p95 87 87 fail% 0.00
R5-5 POST /posts/img/thumbnail/par/download p95 213 213 fail% 0.00
R5-5 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R5-5 GET /notification-center/notices p95 84 84 fail% 0.00
R5-5 GET /notification-center/received-applications p95 94 94 fail% 0.00
R5-5 GET /notification-center/sent-applications p95 100 100 fail% 0.00
R5-5 POST /notification-center/notices/read p95 94 94 fail% 0.00
R5-5 POST /notification-center/received-applications/read p95 72 72 fail% 0.00
R5-5 POST /notification-center/sent-applications/read p95 77 77 fail% 0.00
R5-5 POST /parties/{uuid}/join-requests p95 231 231 fail% 0.00
R5-5 POST /parties/{uuid}/join-requests/{applicant}/approve p95 236 236 fail% 0.00
R5-5 POST /parties p95 78 78 fail% 0.00
R5-5 POST /posts p95 123 123 fail% 0.00
R5-5 GET /chat/rooms/{uuid}/messages p95 110 110 fail% 0.00
R5-5 POST /chat/rooms/{uuid}/read p95 95 95 fail% 0.00
R5-5 WS open /ws-chat p95 46 46 fail% 0.00
R5-5 STOMP CONNECT p95 149 149 fail% 0.00
R5-5 STOMP SEND echo p95 119 119 fail% 0.00
R5-6 flows 22.28 rps 72.02 verdict PASS
R5-6 fail_count 0
R5-6 GET /posts p95 188 188 fail% 0.00
R5-6 GET /posts/{uuid} p95 243 243 fail% 0.00
R5-6 GET /posts/author/{uuid} p95 178 178 fail% 0.00
R5-6 GET /users/me/parties p95 101 101 fail% 0.00
R5-6 GET /users/{uuid}/basic-info p95 102 102 fail% 0.00
R5-6 POST /posts/img/thumbnail/par/download p95 198 198 fail% 0.00
R5-6 POST /posts/{uuid}/img/original/par/download p95 48 48 fail% 0.00
R5-6 GET /notification-center/notices p95 101 101 fail% 0.00
R5-6 GET /notification-center/received-applications p95 100 100 fail% 0.00
R5-6 GET /notification-center/sent-applications p95 107 107 fail% 0.00
R5-6 POST /notification-center/notices/read p95 103 103 fail% 0.00
R5-6 POST /notification-center/received-applications/read p95 107 107 fail% 0.00
R5-6 POST /notification-center/sent-applications/read p95 91 91 fail% 0.00
R5-6 POST /parties/{uuid}/join-requests p95 259 259 fail% 0.00
R5-6 POST /parties/{uuid}/join-requests/{applicant}/approve p95 328 328 fail% 0.00
R5-6 POST /parties p95 136 136 fail% 0.00
R5-6 POST /posts p95 209 209 fail% 0.00
R5-6 GET /chat/rooms/{uuid}/messages p95 128 128 fail% 0.00
R5-6 POST /chat/rooms/{uuid}/read p95 107 107 fail% 0.00
R5-6 WS open /ws-chat p95 45 45 fail% 0.00
R5-6 STOMP CONNECT p95 173 173 fail% 0.00
R5-6 STOMP SEND echo p95 170 170 fail% 0.00
R5-8 flows 28.99 rps 93.89 verdict PASS
R5-8 fail_count 0
R5-8 GET /posts p95 450 450 fail% 0.00
R5-8 GET /posts/{uuid} p95 620 620 fail% 0.00
R5-8 GET /posts/author/{uuid} p95 398 398 fail% 0.00
R5-8 GET /users/me/parties p95 233 233 fail% 0.00
R5-8 GET /users/{uuid}/basic-info p95 224 224 fail% 0.00
R5-8 POST /posts/img/thumbnail/par/download p95 233 233 fail% 0.00
R5-8 POST /posts/{uuid}/img/original/par/download p95 127 127 fail% 0.00
R5-8 GET /notification-center/notices p95 268 268 fail% 0.00
R5-8 GET /notification-center/received-applications p95 278 278 fail% 0.00
R5-8 GET /notification-center/sent-applications p95 299 299 fail% 0.00
R5-8 POST /notification-center/notices/read p95 281 281 fail% 0.00
R5-8 POST /notification-center/received-applications/read p95 279 279 fail% 0.00
R5-8 POST /notification-center/sent-applications/read p95 257 257 fail% 0.00
R5-8 POST /parties/{uuid}/join-requests p95 760 760 fail% 0.00
R5-8 POST /parties/{uuid}/join-requests/{applicant}/approve p95 1097 1,097 fail% 0.00
R5-8 POST /parties p95 317 317 fail% 0.00
R5-8 POST /posts p95 402 402 fail% 0.00
R5-8 GET /chat/rooms/{uuid}/messages p95 431 431 fail% 0.00
R5-8 POST /chat/rooms/{uuid}/read p95 309 309 fail% 0.00
R5-8 WS open /ws-chat p95 46 46 fail% 0.00
R5-8 STOMP CONNECT p95 381 381 fail% 0.00
R5-8 STOMP SEND echo p95 405 405 fail% 0.00
R1 par_used 5429 5,429 par_skipped 11
R2 par_used 5254 5,254 par_skipped 0
R3 par_used 4920 4,920 par_skipped 11
R4 par_used 5354 5,354 par_skipped 18
R5 par_used 5458 5,458 par_skipped 0
limit flows [29.42, 29.07, 29.07, 29.84, 28.99] median 29.07
spread (29.84 - 28.99) / 29.07 = 2.9%
change vs 22.03 = 1.320 = +32.0%
vs baseline 8.86 = 3.28x
```
