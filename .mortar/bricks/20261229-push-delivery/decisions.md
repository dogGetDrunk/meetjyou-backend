# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | Spec now fixes what a returned row is written with: the attempts and available_at read by the claim query. | Claude | |
| 1 | C-r1-02 | 기각-오판 | NotificationDispatcher.processItem marks a user with no active token SENT; DEAD is for a row whose every target failed permanently. The spec matches the code; the rule file wording is clarified in milestone 5. | Claude | |
| 1 | C-r1-03 | 수용 | Checked V1 and V43: no unique index on dedup_key. Spec states it and the resend key. | Claude | |
| 1 | C-r1-04 | 수용 | Spec gives the order: expiry, attempt limit, no active token, send. | Claude | |
| 1 | C-r1-05 | 수용 | Spec fixes the initial probe cursor, ascending ids and the empty probe batch. | Claude | |
| 1 | C-r1-06 | 수용 | Pending is counted after the rows are returned. | Claude | |
| 1 | C-r1-07 | 수용 | Spec says id descending, matching AC24. | Claude | |
| 1 | C-r1-08 | 수용 | Spec now follows AC2 as written: rule (b) refunds only the failure that started the outage; rule (a) refunds the run in the batch (AC1). | Claude | |
| 1 | C-r1-09 | 수용 | Its constructor call was confirmed; added to the test list. | Claude | |

에이전트 결정: acceptance-tests-r1 Q1 `lastProbeAt` does not advance when no row of the claimed batch ends `RESPONDED` or `UNAVAILABLE`; only such a send is a probe. Each ignored or errored row gets its own backoff, so this cannot spin.
에이전트 결정: acceptance-tests-r1 Q2 No startup validation of `PushDeliveryProperties`; the values come from code defaults and no requirement asks for it.
에이전트 결정: acceptance-tests-r1 Q3 `PushTokenService(pushTokenRepository, appVersionRepository, currentUserProvider, userRepository: UserRepository, properties: PushDeliveryProperties, clock: Clock = Clock.systemUTC())`, the existing parameters first.

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경, 목표에서 답이 나오지 않는 범위 판단 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`). intent 목표 절의 미정(`U<n>`)은 항목에서 나왔어도 항상 표 밖에 `사람 결정: U<n> <결정> <승인자, 발언 원문>` 한 줄(gate가 미정마다 이 줄을 확인). 사람이 정할 종류(H1~H7, mission 스킬의 "Decisions for the human")가 아닌 빈칸은 에이전트가 바로 정해 표 밖에 `에이전트 결정: <무엇> <이유>` 한 줄로 남기고, `result.md` 에 이 줄들을 나열.
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 기각-오판 | 사람이 직접 `mortar lock-write` 로 적용한 문서(2026-12-30, 이 세션의 `!` 명령). 이 세션은 `.claude/` 를 쓸 수 없어 사람의 실행 자체가 승인. 엔진의 `rule-docs` 요청은 같은 내용이 이미 있어 거절됨(`already has exactly this text`). 게이트는 경고만 함 | Claude | - |
| 1 | V-r1-02 | 수용 | 결과 저장 실패가 연속 실패에 세지도 끊지도 않는지 보는 테스트가 없었음. `NotificationDispatcherOutageTest` 에 추가. 잠긴 수용 테스트는 고칠 수 없어 구현자 단위 테스트로 보강 | Claude | - |

## 수용 테스트 이의

> 테스터가 잠근 수용 테스트(`logs/acceptance-tests-rN.md`)가 틀렸다고 보면 테스트를 고치지 않고 판정 칸을 비운 행을 더한 뒤 `mortar design-dispatch --role tester --execute`. 이의 칸은 `X-<n>`, 테스트 칸은 기준 번호(`AC5`. 숨긴 테스트는 이것만 가능) 또는 체크아웃에 있는 파일 경로(여럿이어도 되고 테스트 이름이나 설명을 붙여도 됨). 엔진이 읽지 못하는 행이 있으면 테스터를 띄우지 않고 고칠 행을 알려 줌. 테스터가 판정(`test-defect`, `product-defect`, `criteria-gap` 또는 `테스트 결함`, `제품 결함`, `기준 공백`)하면 보고서의 판정을 판정 칸에, 보고서 이름을 판정 근거 칸에 옮김. `product-defect` 는 구현을 고침. `criteria-gap` 은 사람에게 묻고 표 밖에 `사람 결정: X-<n> <결정> <승인자, 발언 원문>` 한 줄(승인된 intent를 바꿔야 하면 그 규칙대로).
> 테스터 보고서의 질문(`Q<n>`)마다 표 밖에 한 줄: 에이전트가 답하면 `에이전트 결정: acceptance-tests-rN Q<n> <답> <근거>`, 답이 사람이 정할 종류면 `사람 결정: acceptance-tests-rN Q<n> <답> <승인자, 발언 원문>`. 테스터가 도구를 제안하면 `사람 결정: 수용 테스트 도구 <도구> <승인|거절> [파일: <백틱으로 감싼 경로>, ...] <승인자, 발언 원문>` 한 줄. 구현 전 게이트가 통과했으면(빨간불 없음) 사람에게 묻고 `수용 테스트 빨간불 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.

| 이의 | 테스트 | 이의 근거 | 판정 | 판정 근거 |
|---|---|---|---|---|

사람 결정: acceptance-tests-r2 작성자를 `--designer agy` 표기로 claude-opus-5-6 에 맡김 (agy/gemini-helium 실행 3회가 보고서 형식 위반으로 실패) 사용자, "그래"

에이전트 결정: acceptance-tests-r2 Q1 결과 저장에 실패한 건은 연속 실패에 세지도 끊지도 않음. 승인된 intent의 AC6이 그렇게 정했고 spec의 REQ-001 문장이 빠뜨린 것이라 spec을 맞춤. 구현은 이미 저장이 성공한 뒤에만 셈(`NotificationDispatcher.dispatchRow`)

에이전트 결정: 수리된 수용 테스트를 빈 뼈대에서 다시 확인(`mortar gate --new-tests`)하려고, 최신 main 위에 구현을 뺀 뼈대 커밋을 만들고 확인 뒤 되돌림. 엔진이 옛 뼈대 커밋의 복사본에 지금 origin/main 을 가리키려다 실패해(`git update-ref` nonexistent object) 수용 검사를 끝낼 수 없었음
