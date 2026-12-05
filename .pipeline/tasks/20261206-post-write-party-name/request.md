# partyName in post create and update responses (FE-20)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G5: the POST /posts and PUT /posts/{postUuid} responses carry partyName, the same value the read responses already carry (GetPostResponse partyName = post.party.name, PR #339).

Human decision (2026-12-06): the app shows the party name as the post's representative label (week 82 decision), so create and update responses should carry it too.

Expected: CreatePostResponse, UpdatePostResponse and their factory call sites in PostService. Additive field, no breaking change. Size S. No migration.
