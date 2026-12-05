# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | 수정 전에도 A가 먼저 INSERT하므로 id 비교는 무의미. AT-003-1을 "A 미커밋 동안 B 스레드 미반환, B 행 미가시" + `data_lock_waits` 의 OBJECT_NAME = `chat_room` 확인으로 바꾸고, 보내는 사람을 달리하고 접속자 없이 구성. AT-004-1도 `data_lock_waits` 로 대기 관측 명시 | claude-opus-5-5 | |
| 1 | C-r1-02 | 수용 | `ChatRoomEntry.enter` 는 트랜잭션 없음, 각 서비스 호출이 자기 트랜잭션(기존과 같음, 유니크 경합 흡수가 가능한 유일한 경계). 읽음 처리 실패 시 이미 커밋된 참여 행은 남김: 참여 행은 "방에 들어온 적 있음" 기록이고 강퇴 경로(`removeParticipant`)가 지우므로 남아도 접근 권한을 주지 않음. AT-001-2에 참여 행 존재 단언 추가 | claude-opus-5-5 | |
| 1 | C-r1-03 | 수용 | intent의 "조건부 UPDATE 한 번"은 성공 기준 4(바뀐 행만 정확한 이전 값으로 이벤트)를 만족할 수 없음(MySQL 다중 행 UPDATE는 바뀐 행과 이전 값을 반환하지 않음). 잠금 읽기 1회 + 조건부 일괄 UPDATE 1회로 하고 spec과 changelog에 차이 기록. intent의 "읽기 경로 잠금 없음"은 채팅방 행 잠금에 대한 것이고 유지됨 | claude-opus-5-5 | damiannlee, "잠금 읽기 + 일괄 UPDATE 승인 (Recommended)" |
| 1 | C-r1-04 | 기각-오판 | 같은 트랜잭션에서 헬퍼 뒤에 관리 중 엔티티의 커서를 읽는 곳이 없음: `getMessages` 는 응답(`toChatMessageResponses`, ChatReadService.kt:80)을 커서 갱신(84-91) 전에 계산, `markAsRead`/`markLatestMessageAsRead`/`markLatestMessageAsReadForUsers` 는 Unit, 보내기의 unreadCount(ChatService.kt:92)도 갱신(109) 전, `getUnreadCount` 는 별도 읽기 전용 트랜잭션. 헬퍼 KDoc에 "갱신 뒤 관리 엔티티 커서는 이전 값" 명시 | claude-opus-5-5 | |
| 1 | C-r1-05 | 수용 | 전수 확인: `chat_message` INSERT는 `ChatService.kt:77` 하나, `last_read_message_id` 쓰기는 `UserParty.kt:84`(`updateLastReadMessageId`) 하나. 메서드 삭제와 함께 `lastReadMessageId` setter를 private로 막아 다른 쓰기 경로가 생기지 않게 함. spec에 목록 기록 | claude-opus-5-5 | |
| 1 | C-r1-06 | 수용 | 대상 목록이 비면 쿼리 0회로 반환, 잠금 읽기에서 전진할 행이 없으면 UPDATE 생략(쿼리 1회, 이벤트 0). AT-004-3에 두 케이스 추가 | claude-opus-5-5 | |
| 1 | C-r1-07 | 수용 | `.claude/rules/party.md` 의 "chat read cursor" 무잠금 쓰기 설명을 고치고, 일괄 UPDATE 뒤 오래된 관리 엔티티 값이 다시 쓰이지 않도록 `@DynamicUpdate` 유지가 필요하다는 이유 추가. intent 범위 밖 문서라 사람에게 확인 | claude-opus-5-5 | damiannlee, "같이 고침 (Recommended)" |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`).
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 수용 | spec은 기존 거절 케이스 전부에 `enter` 미호출 검증을 요구. 같은 종류 전수 확인: `ChatStompInterceptorConnectTest` 의 거절 케이스 6개(refresh, 탈퇴, 만료, 헤더 없음, 방 없음, 멤버 아님) 모두에 추가(만료, 헤더 없음 2개 누락분), `ChatStompInterceptorFrameGuardTest` 의 재CONNECT 거절은 이미 `confirmVerified(..., chatRoomEntry)` 로 확인. 기존 테스트 고침, 새 테스트 없음 | claude-opus-5-5 | |
| 1 | V-r1-02 | 수용 | `ChatRoomRepository.lockByUuid` KDoc에 "트랜잭션의 첫 채팅방 읽기, 이미 로드된 방은 관리 인스턴스로 돌아오지만 보내기는 잠금만 필요해 locked refresh 없음" 추가. 같은 종류(새 잠금 메서드의 전제 문서화) 전수: 이번 변경의 다른 잠금 읽기 `ChatReadCursorStore.lockCursors` 는 스칼라 값을 반환해 관리 인스턴스 문제가 없고 KDoc에 그 이유가 있음 | claude-opus-5-5 | |

검증 상한 사람 승인: d6e522e15387bb5c0e65a38a96053f8453a0883e damiannlee, "승인하고 진행 (Recommended)"
