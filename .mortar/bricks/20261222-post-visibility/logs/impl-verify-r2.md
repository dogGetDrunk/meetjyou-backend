## Closure

- V-r1-01: closed — `src/main/java/com/dogGetDrunk/meetjyou/companion/LegacyPartySort.kt:76` adds the id in the direction of the last translated order, not always ascending. This equals what `withIdTieBreak` adds for the lounge at `src/main/java/com/dogGetDrunk/meetjyou/post/PostListPages.kt:43`, so all three cases in the r1 table end with a descending id again. Any id order the client sends is still kept. The reproducing test at `src/test/java/com/dogGetDrunk/meetjyou/post/PostPartySyncIntegrationTest.kt:355` lists posts with equal status and start date through `PostService.getAllPosts`. It covers `status` in both directions, `progressStatus,desc`, `party.recruitmentStatus,asc`, and a status order followed by a descending start date. Every descending case there would fail with the old ascending id. I read the tests but did not run them.

No defects found.
