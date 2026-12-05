# Stop showing the original writer for posts without a current host (FE-19)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G8: for a post whose party has no current host (HOST + JOINED), the read responses (GET /posts, GET /posts/{postUuid}, the per-author list) no longer present the original writer as the representative; they answer in a defined form and log no warning. Both read variants (list and single) are tested. Create and update responses are unchanged (the requester is the current host). Such a post still appears in nobody's "my posts" list (unchanged, correct).

Human decision (2026-12-06): a post has no representative of its own; the current host can only edit and delete it. So after a completed party's host leaves, the post appearing in nobody's list is correct, and showing the first writer as author is wrong.

The state is reachable: when a COMPLETED party's host leaves, the row keeps role HOST with status LEFT, so isCurrentHost() is false (.claude/rules/party.md, leaving rules). The comment above PostService.fallbackToAuthor ("Not reachable with today's data", PostService.kt:322-323) is wrong; fix it.

Decide in the intent (ask the human): the response form for author/authorUuid when there is no current host (e.g. null) and how the app contract change is handled.

Evidence: fallbackToAuthor at PostService.kt:327, called from :340 and :352; response GetPostResponse.kt:21-22, 60-61. Update .claude/rules/post-plan.md if it describes the fallback. Size S. No migration.
