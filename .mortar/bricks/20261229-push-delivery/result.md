# 결과

## 결과 요약

- 푸시 서비스 전체 장애 때 발송을 멈추고, 그 푸시의 시도 횟수를 깎지 않은 채 복구 뒤에 보냄
- 늦어진 푸시의 유효 기간(채팅 1시간, 약관 재동의 없음, 나머지 24시간), 방송 재발송은 받지 못한 사람에게만, 사용자당 활성 푸시 토큰 10개
- DB 마이그레이션과 새 환경 변수 없음(값은 코드 기본값, `notification.push.*` 로 바꿈)

## 변경 내용

- 발송기: 장애 판정(한 묶음의 연속 일시 실패, 또는 1분 넘게 이어진 실패), 탐침 발송, 유효 기간 만료 처리, 장애와 영구 실패 운영 알림
- FCM 발송 결과를 "응답함, 서비스 불가, 세지 않음" 세 가지 신호로 나눔
- 공지와 약관 재발송: 앞선 행이 모두 영구 실패이고 아무 기기도 받지 못한 사람만 대상
- 토큰 등록: 사용자 행 잠금 뒤 상한 초과분을 오래된 것부터 비활성화, 긴 기기 이름은 64자로 자름
- 알림 모듈 규칙 문서 갱신
- 테스트 수(base와 비교, 없으면 0): 추가 11, 고침 3, 합침 0, 삭제 0
- 잠긴 수용 테스트 69개
- 구현 시작 뒤 바뀐 수용 테스트: 2회차는 첫 판의 24개 기준이 "테스트 문제"로 거절돼 테스터가 다시 씀, 3회차에서 긴 기기 이름 기준(AC26) 수리. 파일 목록은 남은 후속 작업의 게이트 경고
- 넘긴 요청(`mortar request list`): 0건, 규칙 문서 요청 없음

## 비평 결정

- 1회차 9건: 수용 8, 기각-오판 1 (`decisions.md`)

## 구현 후 검증

- 1회차(커밋 00898615): 2건. 규칙 문서에 승인된 요청이 없다는 지적은 기각-오판(사람이 `mortar lock-write` 로 직접 적용), 결과 저장 실패가 연속 실패에 들지 않는 것을 보는 테스트가 없다는 지적은 수용
- 2회차(커밋 a9f2c226): 1회차 수용 항목 종결, `No defects found.`
- 테스트 작성자 실행 실패: 보고서 형식 위반 3회(agy/gemini-helium). 작성자를 claude-opus-5-6으로 바꿈(사용자 승인)

## gate 근거

- 원래 실행 20261230T002837Z-faee16f3: 시작 2026-12-30T00:28:37.115731+00:00, 542.0초, 커밋 a9f2c226, 테스트 통과
- 재사용한 실행 20261230T003932Z-7aa4b65c: 시작 2026-12-30T00:39:32.874785+00:00, 1.3초, 커밋 72bcc916(원래 실행 뒤 브릭 기록만 바뀜), exit 0
- Docker(MySQL) 테스트: 2026-12-30 사용자가 실행, `PushDeliveryMySqlAcceptanceDockerTest` 3, `BroadcastResendConcurrencyDockerTest` 2, `PushDeliveryDockerTest` 2 통과(실패 0, 건너뜀 0)

## 핵심 결정과 기각한 대안

- 장애 판정은 묶음 기준과 지속 시간 기준을 함께 둠. 기각: 재시도 기간만 늘림(적은 건수의 장애 알림이 몇 시간 뒤에 옴), 한 묶음 20건 기준만(20건이 안 모이는 장애를 모름), 차단 라이브러리(최소 호출 수가 필요, 의존성 증가)
- spec이 고칠 테스트로 적은 `NotificationDispatcherTest` 의 새 사례는 `NotificationDispatcherOutageTest` 에 둠. `BroadcastConcurrencyDockerTest` 는 고치지 않음(동시 재발송은 수용 테스트 `BroadcastResendConcurrencyDockerTest` 가 확인)

- 에이전트 결정: acceptance-tests-r1 Q1 `lastProbeAt` does not advance when no row of the claimed batch ends `RESPONDED` or `UNAVAILABLE`; only such a send is a probe. Each ignored or errored row gets its own backoff, so this cannot spin.
- 에이전트 결정: acceptance-tests-r1 Q2 No startup validation of `PushDeliveryProperties`; the values come from code defaults and no requirement asks for it.
- 에이전트 결정: acceptance-tests-r1 Q3 `PushTokenService(pushTokenRepository, appVersionRepository, currentUserProvider, userRepository: UserRepository, properties: PushDeliveryProperties, clock: Clock = Clock.systemUTC())`, the existing parameters first.
- 사람 결정: acceptance-tests-r2 작성자를 `--designer agy` 표기로 claude-opus-5-6 에 맡김 (agy/gemini-helium 실행 3회가 보고서 형식 위반으로 실패) 사용자, "그래"
- 에이전트 결정: acceptance-tests-r2 Q1 결과 저장에 실패한 건은 연속 실패에 세지도 끊지도 않음. 승인된 intent의 AC6이 그렇게 정했고 spec의 REQ-001 문장이 빠뜨린 것이라 spec을 맞춤. 구현은 이미 저장이 성공한 뒤에만 셈(`NotificationDispatcher.dispatchRow`)
- 에이전트 결정: 수리된 수용 테스트를 빈 뼈대에서 다시 확인(`mortar gate --new-tests`)하려고, 최신 main 위에 구현을 뺀 뼈대 커밋을 만들고 확인 뒤 되돌림. 엔진이 옛 뼈대 커밋의 복사본에 지금 origin/main 을 가리키려다 실패해(`git update-ref` nonexistent object) 수용 검사를 끝낼 수 없었음

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v2
- G9 (push-delivery): 확인됨. 수용 테스트 통과(장애 판정과 탐침, 유효 기간, 운영 알림, 재발송 대상)와 MySQL 수용 테스트 통과
- G10 (push-delivery): 확인됨. 수용 테스트 통과(토큰 상한과 긴 기기 이름)와 MySQL 동시 등록 테스트 통과
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC19, AC20, AC21, AC22, AC23, AC24, AC25, AC26, AC27, AC28
- 확인되지 않은 사례: 없음

## 남은 후속 작업

- 발송은 성공했는데 결과 저장이 실패하면, 그 묶음에서는 무효 토큰이 꺼지지 않음(검증 1회차 후속)
- 보냄 또는 영구 실패 결과의 저장이 실패하고 재시도 기록만 성공하면 그 푸시가 다시 나갈 수 있음(검증 1회차 후속)
- 결과 저장이 한 번 실패한 행이 재시도로 남는지 단정하는 테스트는 새 장애 테스트에 없음(검증 2회차 후속)
- 머지 = 운영 배포. 배포 뒤 전체 장애와 영구 실패 알림이 Discord 운영 채널로 옴

게이트 경고 원문:

warning: brick started on engine 57b0532763160640b53263ca0911e2a26aaeaa03, the installed engine is fb8f7f5fc093c12423847750849e7b030d53d4af: rules may have changed since the brick started
warning: rule documents changed without an approved request: .claude/rules/notification.md (a brick asks for them with `mortar request add --kind rule-docs`)
warning: acceptance tests changed after the implementation started (acceptance-tests-r2.md, a new round): src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendConcurrencyDockerTest.kt, src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/PushDeliveryMySqlAcceptanceDockerTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendAcceptanceIntegrationTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushDispatcherOutageAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushExpiryAndDeadAlertAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushTokenAcceptanceIntegrationTest.kt
warning: acceptance tests changed after the implementation started (acceptance-tests-r3.md, a new round): src/test/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendAcceptanceIntegrationTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushTokenAcceptanceIntegrationTest.kt
warning: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/notice/NoticeBroadcastApiIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherRecordFailureTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notification/push/PushTokenServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notification/sender/FcmNotificationSenderTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/terms/TermsReconsentBroadcastApiIntegrationTest.kt` (modified); name each in result.md and tell the human why it changed
