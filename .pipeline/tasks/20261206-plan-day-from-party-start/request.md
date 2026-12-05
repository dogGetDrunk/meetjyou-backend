# Number trimmed plan days from the party's first day (FE-34)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G6: in the trimmed plan shown to non-owners, dayNum counts the party's first day (KST) as 1, and the response start date follows the same basis (itinStart + dayNum - 1 = the marker's date). Paths: party plan (GET /parties/{uuid}/plan), the plan in post responses, the party detail snapshot. The hand-over copy is a plan owned by the new host and keeps numbering from its own start date. When the plan starts before the party, results are unchanged.

Human decisions (2026-12-06): Day1 = the party's first day. Example: party 12/20-12/24, plan 12/22-12/26 -> shown as 12/22-12/24 = Day3-5 (today Day1-3). The response itinStart is the party's first day (12/20 in the example), so days before the plan starts appear as days without markers.

Evidence: PlanPartyWindow.cut sets start = maxOf(plan.itinStart, partyStart) and returns itinStart = start (PlanPartyWindow.kt:35); renumber computes dayNum from that start (:43). Callers: PartyService.kt:102 (party plan), :124 (snapshot), PostService.kt:359 via forViewer (post), PartyPlanHandover.kt:40 (hand-over copy, PlanCopy.forNewHost stores cut.itinStart and the cut's dayNum). Stored completion snapshots hold the full plan and are cut at read time (unverified assumption: confirm).

Expected: change cut/renumber, keep the copy on its own numbering (e.g. a parameter or a separate renumber), boundary tests (plan before/inside/after the party start, single-day overlap, KST midnight). Update .claude/rules/post-plan.md ("days renumbered from 1"). Size M. No migration. A later task outside the epic (remove Plan.memo) touches the same files and will come after this one.
