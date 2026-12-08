# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | Intent criterion 1 covers both lists. AT-002 must also be red on the unchanged code; the busy host's posts are seeded as the oldest rows so the old joined plan has to scan. Cannot be made red within the stop rule → stop and ask the human (no reinterpretation) | 메인 설계자 | |
| 1 | C-r1-02 | 수용 | Counted set named exactly: digests of this spec's schema with ``FROM `post` `` (post table only; other tables' batch loads excluded by the closing backtick). Count query stays inside; the all-posts count measured 0 rows examined per call on MySQL 8.0.41 locally (digest-L1, 2,289 calls); M1 records it on the test image | 메인 설계자 | |
| 1 | C-r1-03 | 수용 | Busy host's posts are the oldest; host id query rewritten as an inner join from the memberships (not EXISTS) so it can drive from the host's k parties; bounds derived per statement (60 all posts, 112 host list) and measured values recorded | 메인 설계자 | |
| 1 | C-r1-04 | 수용 | Fallback join declaration applies to both id queries; host-list `sort=plan.title` case added to AT-003 | 메인 설계자 | |
| 1 | C-r1-05 | 수용 | Stop rule: still green at N = 2,000 after ANALYZE → stop at M1, record rows and EXPLAIN, ask the human | 메인 설계자 | |
| 1 | C-r1-06 | 수용 | Partly already true (the draft uses NOT_SUPPORTED, no test transaction), but the spec did not say it. Spec now fixes: one committed seed in beforeSpec, created_at rewrite and ANALYZE after commit, each call in its own TransactionTemplate, own database per spec | 메인 설계자 | |
| 1 | C-r1-07 | 수용 | Missing id is impossible by schema (party_id NOT NULL + FK, the only inner join) and the shared snapshot, so it is a defect: `?: throw IllegalStateException` naming the id, never a short page | 메인 설계자 | |
| 1 | C-r1-08 | 수용 | REQ-005 now lists the follow-ups the intent routes to result.md | 메인 설계자 | |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`).
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 기각-감수 | Keep the separate association-sort id query (`findPageIdsSortedByAssociation`) instead of putting the joins back into the one id query: the default sort keeps reading the post table alone. Class fix for the stale spec: spec.md's fixed interface and REQ-001..003 now state every change logged in spec-changelog (`PostListQueries`, the association-sort query, the removed `findAll` redeclaration, the host list unchanged). Association-sort rows are recorded once in spec-changelog, not bounded by a test | 메인 설계자 | 민석, "구현대로 유지 (Recommended)" 선택(2026-12-08, AskUserQuestion) |
| 1 | V-r1-02 | 수용 | Per-statement rows examined on the test image recorded for both lists before and after (count statement included) in spec-changelog | 메인 설계자 |  |
| 1 | V-r1-03 | 수용 | Not yet run when round 1 started (M3). Local stage-3 rerun done and recorded in measurement/local and result.md | 메인 설계자 |  |
| 1 | V-r1-04 | 수용 | Not yet written when round 1 started (M4). result.md written with the G3 record, follow-ups and the host-list gap of criterion 1 | 메인 설계자 |  |
| 2 | (none) | — | Round 2: V-r1-02..04 closed, no defects. Follow-up applied: spec.md REQ-001 test text matches the digest reset and 4,096 length | 메인 설계자 | |

사람 결정: 파티장별 모집글 목록(`findAllByHost`)은 바꾸지 않고 전체 목록만 두 단계 조회로 바꿈. M1 측정에서 개선 전 코드의 파티장 목록이 글 315개와 2,015개 모두 100행만 읽어(사용자 const → user_party → post 순서의 실행 계획) 개선 전 실패를 만들 수 없음. 파티장 목록 행 수 테스트는 회귀 방지로 남기고, 의도 성공 기준 1의 "개선 전 코드에서 실패"는 파티장 목록에서 못 채움으로 result.md에 기록 민석, "전체 목록만 고침 (Recommended)" 선택(2026-12-08, AskUserQuestion)
