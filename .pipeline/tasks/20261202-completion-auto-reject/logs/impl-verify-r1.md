### V-r1-01 `rejectionDedupKey` signature differs from the fixed interface

- **Kind:** a fixed interface that differs from the code.
- **Grounds:** spec.md, "확정 인터페이스 > 내부", fixes the signature as `` `PartyService.rejectionDedupKey(partyUuid: UUID, membership: UserParty): String` (private 또는 companion) ``. The code at `src/main/java/com/dogGetDrunk/meetjyou/party/PartyService.kt` (diff lines 468-472) declares `private fun rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, membership: UserParty): String`. It takes an extra `applicantUuid` parameter. Both callers pass it in: `rejectJoinRequest` through `notifyApplicantRejected`, and `rejectPendingRequests` through the `findAllById` uuid map.
- **Decision it breaks:** spec "확정 인터페이스" (internal signatures), REQ-004 ("키 생성 함수 하나를 수동 거절과 일괄 거절이 공유").
- **Impact:** behavior is unaffected. The key format `join_rejected:<party>:<applicant>:<statusChangedAt epoch seconds>` matches REQ-004, and AT-001 and AT-003 pin it. However, the recorded interface that host-auto-delegation will read no longer matches the code. The main designer must either bring the code back to the spec signature or record the change in the spec.
