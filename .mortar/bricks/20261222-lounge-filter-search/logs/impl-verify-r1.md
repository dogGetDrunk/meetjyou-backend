No defects found.

## Follow-ups
- `result.md` is still the empty template at the verified commit. Milestones 3 and 4 in `spec.md` (accepted C-r1-03 and C-r1-04) need three things written there before the PR: the `./gradlew dockerTest` output on the final code, the keyword timing median, and a full-text search follow-up if that median is over 300 ms. The timing code was added in `a595f5b` and removed in `a7ed664`, and I found no recorded figure in the documents I read. This was a read-only run, so I did not run any tests.
- `PostListSearchImpl.searchPageIds` converts the offset with `pageable.offset.toInt()`, so an extremely large `page` value overflows to a wrong or negative offset. No decision covers this input.
