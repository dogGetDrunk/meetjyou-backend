### V-r1-01 Two existing CONNECT rejection tests do not check that the room entry is skipped

- **Kind:** an acceptance criterion not fully met (a spec'd test change done only in part).
- **Grounds:** `ChatStompInterceptorConnectTest.kt:120-126` (expired access token, `CustomExpiredJwtException`) and `ChatStompInterceptorConnectTest.kt:128-139` (no `Authorization` header, `UnauthenticatedException`) have no `verify(exactly = 0) { chatRoomEntry.enter(any(), any(), any()) }`. The other four rejection cases have it (`:103`, `:116`, `:149`, `:162`).
- **Decision broken:** REQ-001 test plan, AT-001-1: "기존 거절 케이스들에는 `enter` 미호출 검증 추가(검증 실패 시 부수 효과 없음)". This applies to every existing rejection case, not only some of them.
- **Impact:** Low. If a refactor moved `chatRoomEntry.enter` ahead of token validation, no test would catch the side effects (presence, participant row, cursor) on the expired-token and missing-header paths. The expired-token path is the one the app hits on every token refresh.

### V-r1-02 The `lockByUuid` KDoc leaves out the required "first room read, no locked refresh" note

- **Kind:** a decision not implemented (a documentation item the spec names explicitly).
- **Grounds:** the KDoc at `ChatRoomRepository.kt:17-22` covers serialization and the cursor reason only. It does not say that `lockByUuid` must be the transaction's first chat-room read, or that no locked refresh is needed because of that.
- **Decision broken:** REQ-003 requirement: "트랜잭션의 첫 채팅방 읽기이므로 locked refresh 불필요(KDoc에 명시)".
- **Impact:** Low. The DB lock still serializes sends either way. But a future caller that loads the room earlier in the same transaction gets no warning that the returned entity may be a stale managed instance. `PartyRowLock`/`PostRowLock` document this premise next to their locks.
