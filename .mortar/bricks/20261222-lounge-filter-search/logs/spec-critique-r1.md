### C-r1-01 Bare `sort=views` returns the least-viewed posts first, against AC11
- **Defect:** `spec.md:34` says `views` "honours the direction" but never says which direction is the 조회순 sort. `spec.md:33` does give explicit directions for the others (`createdAt,desc`, `createdAt,asc`, `joined,desc`). Spring reads a `sort` value with no direction as ascending, so `sort=views` puts zero-view posts on top.
- **Grounds:** `intent.md:108` (AC11) expects "조회수 많은 글부터". The parameter table (`spec.md:61`) lists only "plus `views`, `deadline`". `deadline` works without a direction, so a client can reasonably send `views` the same way.
- **Impact:** A client sending the documented name gets the reverse of the approved order with a 200. The tester could also lock AT-004 to either form.
- **Suggested fix:** State the exact request for 조회순 in REQ-004, the parameter table and the Swagger text. Also state what a bare `views` does. The main designer chooses between requiring `views,desc` and defaulting to descending.

### C-r1-02 The id tie-break for `deadline` contradicts "the direction is ignored"
- **Defect:** `spec.md:11` ends every order with the post id "in the direction of the last requested order". `spec.md:35` says the direction of `deadline` is ignored. Under the first rule, `deadline,asc` and `deadline,desc` order posts with the same `itinStart` differently. Under the second they must be identical.
- **Grounds:** The two quoted rules. `deadline` also sorts its two groups in opposite directions (`itinStart` ascending, then descending), so "the last requested order" does not identify one direction for it.
- **Impact:** Posts sharing a start date are likely, so the case is reachable. Paging stays stable within one request form, but the implementer and the tester can each follow a different line, and a locked AT-004 or AC16 test could then fail a valid implementation.
- **Suggested fix:** Give `deadline` one fixed id direction in REQ-004, and exempt it from the general rule in REQ-001.

### C-r1-03 No step requires the MySQL container tests to run, though AC19 depends on them
- **Defect:** The spec assigns the MySQL checks to container tests (`spec.md:29`, `spec.md:37`, `spec.md:43`) but never says that `./gradlew dockerTest` must run and pass, or where its output is recorded. Milestone 3 (`spec.md:82`) asks only for "MySQL tests" and records only the timing in `result.md`.
- **Grounds:** The configured gate is `./gradlew test build`. `CLAUDE.md` lists `./gradlew dockerTest` as a separate command that needs a running Docker daemon. I could not check whether `build` also triggers it, because the build script is outside the input documents. `intent.md:66` requires AC2, AC9, AC11, AC12 and AC19 to be confirmed on MySQL containers, and `intent.md:48` says the query premise has not yet run on MySQL.
- **Impact:** If `build` does not include `dockerTest`, the gate can pass with V64, the `LIKE` escape and collation, and both named sorts unproven on MySQL. AC19 would have no executed proof, since both of its tests are container tests.
- **Suggested fix:** Add a completion step that runs `./gradlew dockerTest` and records the result in `result.md`, or state that the gate or CI already runs it.

### C-r1-04 The keyword timing has no data size or threshold, so it cannot trigger the intent's follow-up
- **Defect:** Milestone 3 (`spec.md:82`) plans "one local timing of the keyword query" without naming the database, the number of posts, the keyword selectivity, or what counts as slow.
- **Grounds:** `intent.md:35` handles the full-scan risk by reviewing full-text search if slowness is measured in a local reproduction. That condition needs a defined measurement.
- **Impact:** A timing on H2 or a nearly empty table would satisfy the milestone while saying nothing about the risk. The result could not support either outcome.
- **Suggested fix:** Specify MySQL, a seeded post count with realistic content length, a rare or no-match keyword (including the count query), and the threshold above which a full-text follow-up is recorded. The main designer sets the numbers.
