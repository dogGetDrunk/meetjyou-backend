# 결과

## 결과 요약

- CI에서 채팅 거절 테스트가 가끔 실패하던 원인은 테스트가 아니라 서버의 결함이었음. 서버가 다른 메시지를 보내는 중에 명령을 거절하면 사유가 담긴 `ERROR` 가 사라지고 연결만 끊김
- 서버를 고쳐, 보내던 메시지가 끝난 바로 다음에 `ERROR` 가 나가고 그 뒤에 연결이 닫힘. 테스트의 기존 케이스와 대기 시간은 바꾸지 않음
- 근본 원인은 Spring 결함(spring-projects/spring-framework#37328, 최신 버전도 미해결)이라 버전을 올려서는 해결되지 않음

## 변경 내용

- `chat/connection/ErrorDeliveringWebSocketSession.kt` (새 파일): `ERROR` 만 Spring의 대기열을 건너뛰고, 진행 중인 전송이 끝나면 바로 나감. 거절이 시작된 뒤의 다른 메시지는 버림. 앞 전송이 전송 제한 시간(10초) 안에 끝나지 않으면 `ERROR` 를 포기하고 경고 로그를 남김
- `config/WebSocketConfig.kt` : 위 세션을 쓰도록 `@EnableWebSocketMessageBroker` 대신 그 설정 클래스를 상속한 `ChatMessageBrokerConfiguration` 을 둠. Spring이 고쳐지면 걷어낼 방법을 주석에 남김
- 테스트 수(base와 비교): 추가 5(통합 2, 단위 3), 고침 0, 합침 0, 삭제 0. 잠긴 수용 테스트 0. 구현 뒤 바뀐 수용 테스트 없음
- API, DB, `ERROR` 의 형식은 그대로라 앱 변경은 필요 없음

## 고치기 전과 후

| 상황 | 고치기 전 | 고친 뒤 |
|---|---|---|
| `CONNECTED` 전송과 겹치게 만든 거절 20회 | 20회 모두 `ERROR` 없음 | 20회 모두 `ERROR` 받음 |
| 겹치게 만들지 않은 거절 | 500회 중 0회 누락 | 300회 중 0회 누락 |
| 느린 앱: 전송이 실제로 막힌 상태에서 거절, 1초 뒤 읽기 재개 | `ERROR` 도 종료 코드도 없이 끊김 | 밀린 메시지 뒤에 `ERROR` , 종료 코드 1002 |
| 멈춘 앱: 끝까지 읽지 않음 | 64ms 뒤 연결 정리 | 10,079ms 뒤 연결 정리(승인된 상한 10초) |
| 멈춘 앱에 묶인 채팅 전송 스레드가 풀리는 시간 | 19,689ms | 19,689ms(그대로) |

- 임시 테스트로 측정했고 커밋하지 않음. 멈춘 앱에서 늘어난 비용은 거절을 처리하는 요청 스레드 하나가 최대 10초 묶이는 것뿐

## 성공 기준 결과

| 기준 | 결과 | 근거 |
|---|---|---|
| AC1 `CONNECTED` 를 보내는 중의 두 번째 연결 명령 | 통과 | `ChatStompFrameGuardIntegrationTest` 새 케이스 |
| AC2 `CONNECTED` 를 보내는 중의 해석할 수 없는 명령 | 통과 | 같은 테스트의 새 케이스 |
| AC3 보내던 메시지, `ERROR` 순서이고 그 뒤에는 없음 | 통과 | `ErrorDeliveringWebSocketSessionTest` |
| AC4 제한 시간을 넘으면 포기하고 닫음, 경고 로그 | 통과 | `ErrorDeliveringWebSocketSessionTest` , 멈춘 앱 측정 |
| AC5 평소 채팅은 그대로 | 통과 | 기존 케이스를 바꾸지 않고 전체 테스트 통과(gate 근거) |
| AC6 고치기 전 코드에서 실패 | 실패 확인 | 아래 출력 |

고치기 전 코드에서 새 통합 테스트를 실행한 출력(10개 중 새 케이스 2개만 실패, CI와 같은 "`ERROR` 를 못 받음" 지점)

```
ChatStompFrameGuardIntegrationTest > Given: 서버가 CONNECTED를 아직 보내는 중일 때 > When: 두 번째 CONNECT를 보내면 > Then: ERROR(INVALID_INPUT_VALUE)를 받은 뒤 연결이 종료된다 FAILED
    org.opentest4j.AssertionFailedError: Expected value to not be null, but was null.
ChatStompFrameGuardIntegrationTest > Given: 서버가 CONNECTED를 아직 보내는 중일 때 > When: 해석할 수 없는 명령을 보내면 > Then: ERROR(INTERNAL_SERVER_ERROR)를 받은 뒤 연결이 종료된다 FAILED
    org.opentest4j.AssertionFailedError: Expected value to not be null, but was null.
```

## 비평 결정

- 비평, 반박 생략(S)

## 구현 후 검증

- 독립 검증 생략(S). 대신 일부러 망가뜨린 구현 7종을 단위 테스트로 돌려 6종이 실패하는 것을 확인
- 놓친 1종은 "거절 중" 표시를 잠금 안에서 한 번 더 확인하는 부분을 지운 변형. 표시 확인과 잠금 사이의 아주 짧은 틈에서만 차이가 나 테스트로 만들 수 없고, 이유를 코드 주석에 남김
- 이 과정에서 두 가지를 고침: 순서를 잠금의 공정성에 기대던 설계를 없앰, 제한 시간이 사라지면 테스트가 멈추던 것을 실패하게 바꿈

## gate 근거

- 통과: `20261223T162621Z-f21d45b9` , 307.3초, 커밋 `9863293` , 테스트 2,025개 중 실패 0, 건너뜀 0
- 최종 게이트: `20261223T163615Z-45490ebd` , 1.5초, 커밋 `a2a7ea2` , 종료 코드 0. 위 통과를 재사용(코드 같음)
- 앞선 실행 1회 실패( `20261223T162451Z-0698df25` , 3.4초): 이 세션이 샌드박스 안에서 띄운 Gradle 데몬을 게이트가 재사용해 임시 폴더에 쓰지 못함. 테스트는 시작되지 않았고, 그 데몬을 끈 뒤 통과

## 핵심 결정과 기각한 대안

- 서버를 고침(사람 결정). 기각: 테스트만 안정화(결함을 알고도 남김), 원인만 기록(CI 실패가 계속됨), Spring 버전 올리기(최신 코드도 같음)
- `ERROR` 를 보내는 스레드가 앞 전송을 기다림. 기각: 오류 처리기가 직접 보내기(해석할 수 없는 명령에는 세션 정보가 없어 못 고침), 대기열이 비는지 지켜보다 닫기(드물게 유실이 남음), 앞 전송을 맡은 스레드에 종료까지 넘기기(멈춘 앱에서만 이득인데 상태가 늘어남)
- 기다림의 상한은 새 숫자를 만들지 않고 Spring의 전송 제한 시간을 그대로 씀
- 에이전트 결정: `ERROR` 만 대기열을 건너뛰고 거절을 처리하는 스레드가 직접 씀(Spring이 재정의용으로 연 메서드 하나로 끝남)
- 에이전트 결정: 새 연결 설정 클래스는 `WebSocketConfig.kt` 안에 둠(채팅 규칙 파일이 자동으로 읽히는 파일)
- 에이전트 결정: `.claude/rules/chat.md` 는 고치지 않음(기존 문장이 그대로 맞고, 이유는 코드 주석과 테스트가 지킴)
- 에이전트 결정: 비평, 독립 검증, 반박 생략(S)

## 남은 후속 작업

- 게이트 경고(시간): "the tests took 307.3s, 2.2 times the reference of 142.3s (the median of the first 5 passing runs of these gate commands)". 새 데몬으로 컴파일부터 다시 한 실행이고, 새 테스트가 늘린 시간은 몇 초 수준(단위 테스트 클래스 1.0초, 케이스 10개인 통합 테스트 클래스 전체 5.5초). 기준값은 바꾸지 않음. 다음 게이트에서도 계속 느리면 따로 확인 필요
- 게이트 경고(기존 테스트 변경): `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompFrameGuardIntegrationTest.kt` (modified). 케이스 2개와 겹침을 만드는 도우미 연결만 더했고, 기존 케이스 8개의 검사는 그대로
- 로컬 빌드 함정(이슈 없음): 게이트의 부분 컴파일이 `meetjyou.kotlin_module` 을 빈 파일로 남겨, 다음 테스트 컴파일이 건드리지 않은 파일에서 `Unresolved reference` 로 실패함. 게이트 결과에는 영향이 없고, `./gradlew kaptGenerateStubsKotlin --rerun compileKotlin --rerun` 으로 풀림. 다시 만드는 조건은 확인하지 않음
- Spring 이슈 #37328이 고쳐진 버전으로 올릴 때 `ErrorDeliveringWebSocketSession` 과 `ChatMessageBrokerConfiguration` 을 지우고 `@EnableWebSocketMessageBroker` 를 되돌림. 겹침 테스트 2개가 그대로 통과하면 걷어내도 됨
