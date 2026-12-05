## Closure
- V-r1-01: closed — `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt:125` checks that `enter` is never called on the expired-token path, and `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt:139` checks the same on the missing-header path. All six rejection cases now carry it (`:103`, `:116`, `:125`, `:139`, `:151`, `:164`). The class uses `InstancePerLeaf` (`:41`), so each leaf builds a fresh `chatRoomEntry` mock and the check does not depend on test order.
- V-r1-02: closed — `src/main/java/com/dogGetDrunk/meetjyou/chat/room/ChatRoomRepository.kt:23` says `lockByUuid` must be the transaction's first read of the room, and why no locked refresh is needed (whole note: `src/main/java/com/dogGetDrunk/meetjyou/chat/room/ChatRoomRepository.kt:23-25`).

No defects found.
