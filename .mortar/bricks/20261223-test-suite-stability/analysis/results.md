# 측정 기록

| 실행 | 설정 | 통과/실패 | 만든 컨텍스트 | 캐시 최대 | 전체 GC 뒤 | 시간 |
|---|---|---|---|---|---|---|
| 수정 전 | 상한 32, 공유 DB | 1997/0 | 33 | 32 | 630MB | 14분 23초 |
| 실험 | 상한 16, 컨텍스트별 DB(밖에서 줌) | 1997/0 | 34 | 16 | 506, 568MB | 22분 34초(동시 실행) |
| 실험 | 상한 8, 컨텍스트별 DB(밖에서 줌) | 1997/0 | 43 | 8 | 354, 381MB | 23분 23초(동시 실행) |
| 최종(커밋 dc22ec0, 밖에서 준 값 없음) | 커밋된 설정 | 2019/1 | 43 | 8 | 343MB | 56분 57초(과부하) |
| **최종 재측정(커밋 71fc0d8, 밖에서 준 값 없음, 단독 실행)** | 커밋된 설정(`maxSize = 8`) | 2020/0 | 43 | 8 | 310, 352MB | 17분 8초 |
| 게이트(커밋 dc22ec0) | 커밋된 설정 | 2020/0 | 기록 안 함 | 기록 안 함 | 기록 안 함 | 30분 1초(과부하) |

- 최종 실행의 서로 다른 H2 DB 54개, 메모리 부족 오류 0
- 최종 실행과 게이트는 동시에 돌렸고, 그동안 부하 평균이 117에서 206(코어 8개). 내 실행이 모두 끝난 뒤에도 약 200이라 시간은 비교에 쓰지 않음
- 최종 실행의 실패 1개: `CompanionDeleteAcceptanceTest` AC12, 알림 수 기대 [3, 1, 0], 실제 [3, 2, 0]. 테스트가 채팅 수신 직후 알림 수를 세는데 알림 행은 커밋 뒤 다른 처리기가 저장함. 이번 변경과 무관한 기존 경합

- AC5와 AC6의 증거는 최종 재측정 한 번: 실패 0, 캐시 최대 8, 전체 GC 2회 뒤 최대 352MB(기준 512MB), 메모리 부족 오류 0, 서로 다른 H2 DB 54개
- 시간: 수정 전 14분 23초(1997개), 최종 재측정 17분 8초(2020개). 둘 다 단독으로 한 번씩 잰 값이라 차이 약 3분은 대략의 크기임. 컨텍스트를 10개 더 만드는 비용(33에서 43)과 새 테스트 23개가 포함됨

## 측정 도구 확인 (AC10, AC12)

대상 테스트: `AppVersionCacheCommitTest`, `NotificationOutboxDedupKeyLengthTest`, Kover는 `NoticeBroadcastFailureIntegrationTest`, PIT는 `AppVersionServiceTest` 추가. PIT 변이 대상은 `AppVersionService*`

| 실행 | 적용된 상한 | 테스트 실패 | 초기화한 DB | 비운 테이블 | `MEASUREMENT_H2_RESET_FAILED` | 시간(과부하) |
|---|---|---|---|---|---|---|
| Kover, 기본 | `maxSize = 32` | 0 | 난수 이름 2개 | `MEASUREMENT_H2_RESET_TABLES 28` | 0 | 8분 6초 |
| Kover, `-PtestContextCacheMax=2` | `maxSize = 2` | 0 | 난수 이름 2개 | `MEASUREMENT_H2_RESET_TABLES 28` | 0 | 11분 59초 |
| Kover, `-PtestContextCacheMax=1` | `maxSize = 1` | 0 | 난수 이름 2개 | `MEASUREMENT_H2_RESET_TABLES 28` | 0 | 4분 27초 |
| PIT 작은 대상 | `maxSize = 32` | 변이 없는 기준 실행 0(빌드 성공) | `appversioncache`, 난수 이름 | `MEASUREMENT_H2_RESET_TABLES 28` | 0 | 10분 6초 |

- PIT 결과: 변이 54개 중 42개 잡음(78%). 로그의 `MEASUREMENT_TEST_FAILED` 는 변이를 넣은 실행에서 나옴
- 첫 Kover 시도 2회는 테스트 4건이 실패. 샌드박스용으로 `analysis/measure.gradle` 이 실은 byte-buddy 에이전트가 Kover 에이전트보다 먼저 실린 탓이고, 뒤에 싣도록 순서를 바꾼 뒤 통과. 저장소 빌드 설정과는 무관
- 첫 PIT 시도는 샌드박스가 임시 폴더 쓰기를 막아 실패, `analysis/pit.gradle` 에서 임시 폴더를 지정해 해결
