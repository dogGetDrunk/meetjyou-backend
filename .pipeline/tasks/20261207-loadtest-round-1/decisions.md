# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | Correct: `getReferenceById` needs ids and the access value carried only uuids. Access projection now returns the room id (= party id, `@MapsId`) and `ChatRoomAccess` carries the user id the interceptor already loads | 메인 설계자 | |
| 1 | C-r1-02 | 수용 | No existing integration test asserts the SEND broadcast `unreadCount` (grep: only room-list aggregation tests use it). Added AT-002 behavior test over null cursor, cursor below, sender excluded, LEFT/BANNED excluded, connected reader; run on unchanged code first | 메인 설계자 | |
| 1 | C-r1-03 | 수용 | Today no CONNECT step checks party completion (interceptor, `enterRoom`, read step check membership only), so a JOINED member of a COMPLETED party connects. REQ-001 states it and a CONNECT test pins it | 메인 설계자 | |
| 1 | C-r1-04 | 수용 | `ChatReadCursorStore` uses `EntityManager` native/JPQL (Hibernate-prepared); the outbox handler is a synchronous AFTER_COMMIT + REQUIRES_NEW listener on the same thread. M1 confirms by listing the captured SQL per path in the changelog (each expected statement present, incl. per-receiver outbox insert); if one is missing, switch to a JDBC-level counter | 메인 설계자 | |
| 1 | C-r1-05 | 수용 | SEND fixtures fixed: sender + one connected member, with zero and one offline receiver, identical in M1 and after; the connected reader exercises the multi-reader cursor write | 메인 설계자 | |
| 1 | C-r1-06 | 수용 | No integration test asserts the participant row on approve (`ApproveJoinRequestTest` mocks `ChatParticipantService`). Added an integration test of `ChatParticipantService.enterRoom(roomUuid, userUuid)`: first call inserts, repeat is a no-op, non-member rejected — the entry point the approval uses | 메인 설계자 | |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`).
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 수용 | Correct: result.md was still the template at the verified commit. Written with the full G2 baseline (per repetition limit, flows/s, rps, first-FAIL APIs, p95 margin, DB steal and CPU per stage, PAR, commits, cleanup and residue, v1 reference, stop-rule judgment and human decisions) | 메인 설계자 | |
| 1 | V-r1-02 | 수용 | Correct. Fixed as a class: every membership rejection whose check moved into the new queries now has a test on each path — CONNECT LEFT (unit) and LEFT/BANNED against the real access query (`ChatStompQueryCountIntegrationTest`), approval entry LEFT/BANNED and unknown room (`ChatParticipantEntryIntegrationTest`), entry read step LEFT (`ChatReadServiceQueryOptimizationTest`). Red check: letting LEFT through `ChatRoomAccess.from` fails the CONNECT unit test | 메인 설계자 | |
| 1 | V-r1-03 | 수용 | Correct. Same class on SEND: unknown room (unit `ChatServiceTest` and integration), LEFT/BANNED sender against the real joined-members query (integration). Red check: widening that query to LEFT fails the SEND rejection, unread-count and push-recipient tests | 메인 설계자 | |
