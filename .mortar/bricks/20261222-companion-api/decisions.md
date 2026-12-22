# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | 삭제 관문의 호스트 확인이 평문 읽기로 멤버십을 먼저 올리면 뒤의 일괄 잠금(갱신 없음)이 그 엔티티를 돌려줘 낡은 값으로 판정할 수 있음. 평문 읽기를 없애고 호스트 확인과 다른 멤버 확인을 잠근 행에서 함. 순서는 비평의 제안(모집글 → 신청 → 멤버십, 탈퇴의 순서)이 아니라 지금 나가기 API의 실제 순서(모집글 → JOINED 멤버십 → 대기 신청, `CompanionExitService.leaveParty`)를 따름: 둘 다 모집글 잠금을 먼저 잡아 승인과 직렬화되고, 탈퇴만 평문 스냅샷으로 고른 모집글을 잠그느라 다른 순서가 필요함. spec 문장을 고치고 규칙 갱신에 순서를 적음 | claude-opus-5-5 | |
| 1 | C-r1-02 | 수용 | 승인, 거절, 강퇴, 나가기, 완료는 옛 경로도 204 본문 없음(`PartyController` 의 `@ResponseStatus(NO_CONTENT)`). spec 표에 204로 적고, 신청 응답의 형제 메서드 `requestJoinCompanion` 을 명시, 새 경로마다 응답 JSON에 `partyUuid`, `partyName`, `imageState`, `name` 키가 없음을 테스트에 추가 | claude-opus-5-5 | |
| 1 | C-r1-03 | 기각-오판 | `PARTY_CREATED` 를 보내는 코드가 없음(`grep PARTY_CREATED src/main` 은 유형 정의와 템플릿 공장뿐). 옛 두 단계 생성도 생성 알림을 보내지 않으므로 한 번 생성에서 빠진 부수 효과가 아님. 템플릿 문구만 바꿈 | claude-opus-5-5 | |
| 1 | C-r1-04 | 수용 | `CompanionListIntegrationTest` 에 모집 상태 변경 뒤 새 목록의 `recruitmentStatus` 확인을 더함 | claude-opus-5-5 | |
| 1 | C-r1-05 | 수용 | 앞 브릭의 잠긴 수용 테스트가 이 브릭 목표와 어긋나면 이의 표로 다루는 것이 정해진 절차(mission 스킬 "An earlier brick's acceptance test that contradicts this brick's goal or a case is disputed like any other"). 지금 확인된 대상은 `HiddenPostAcceptanceTest`(삭제 = 숨김). 두 폴더에서 '파티' 문구와 접속 해제 사유를 확인하는 잠긴 테스트는 없음(`grep` 결과 0). 구현 전, 테스터 첫 실행 직후 이의를 올리고, 실행에서 더 드러나면 같은 절차 | claude-opus-5-5 | |
| 1 | C-r1-06 | 수용 | `./gradlew dockerTest` 는 CI의 필수 검사(`.github/workflows/ci.yml`, data-move result "required in CI"). 로컬에 Docker가 있으면 직접 돌려 결과를 result에 적고, 없으면 PR의 CI 결과로 확인했다고 적음. spec REQ-009에 명시 | claude-opus-5-5 | |
| 1 | C-r1-07 | 기각-오판 | 조회수 쓰기는 `PostService.getPostByUuid` 에서 `runCatching { postViewService.incrementIfEligible(...) }.onFailure { log.warn }` 로 감싸져 실패해도 응답은 그대로라 500이 되지 않음. 다른 쓰기: 신청, 승인, 수정, 상태 변경, 이미지, 계획서 쓰기는 모두 모집글 잠금을 먼저 잡아 삭제 뒤 404. 채팅 보내기가 삭제와 겹치는 경우는 보낼 수 있는 사람이 지우는 호스트 자신뿐이고, 혼자 남은 호스트 나가기에도 이미 있던 경우라 새로 생기지 않음 | claude-opus-5-5 | |
| 1 | C-r1-08 | 수용 | REQ-003, REQ-005에 `ApiErrorDocs` 와 `@Operation` 갱신과 새 오류 목록을 더함 | claude-opus-5-5 | |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경, 목표에서 답이 나오지 않는 범위 판단 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`). intent 목표 절의 미정(`U<n>`)은 항목에서 나왔어도 항상 표 밖에 `사람 결정: U<n> <결정> <승인자, 발언 원문>` 한 줄(gate가 미정마다 이 줄을 확인). 사람이 정할 종류(H1~H7, mission 스킬의 "Decisions for the human")가 아닌 빈칸은 에이전트가 바로 정해 표 밖에 `에이전트 결정: <무엇> <이유>` 한 줄로 남기고, `result.md` 에 이 줄들을 나열.
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 수용 | 초안을 최신 통합 브랜치의 규칙 문서 기준으로 다시 만듦(합치기 전 기준이라 PR #392가 고친 줄을 되돌릴 뻔함). 같은 종류로 다른 규칙 문서, `CLAUDE.md`, `docs`, 코드 주석에서 옛 삭제 설명을 찾았고 남은 것 없음. 규칙 파일은 잠겨 있어 사람이 `mortar lock-write` 로 적용. 문서라 재현 테스트 없음 | claude-opus-5-6 | |
| 1 | V-r1-02 | 기각-감수 | 오류 `message` 를 계획의 한국어 대신 영어로 유지. API 문서가 `message` 를 "개발용 영어 설명(화면 문구로 쓰지 마세요)"으로 정하고 `ErrorCode` 의 다른 문구가 모두 영어. 앱은 `COMPANION_HAS_MEMBERS` 코드로 화면 문구를 정함 | claude-opus-5-6 | 민석, "ㅇㅇ" (2026-12-22, "오류 문구를 영어로 유지해도 괜찮으면"에 대한 답) |

## 수용 테스트 이의

> 테스터가 잠근 수용 테스트(`logs/acceptance-tests-rN.md`)가 틀렸다고 보면 테스트를 고치지 않고 판정 칸을 비운 행을 더한 뒤 `mortar design-dispatch --role tester --execute`. 테스터가 판정(`test-defect`, `product-defect`, `criteria-gap` 또는 `테스트 결함`, `제품 결함`, `기준 공백`)하면 보고서의 판정을 판정 칸에, 보고서 이름을 판정 근거 칸에 옮김. `product-defect` 는 구현을 고침. `criteria-gap` 은 사람에게 묻고 표 밖에 `사람 결정: X-<n> <결정> <승인자, 발언 원문>` 한 줄(승인된 intent를 바꿔야 하면 그 규칙대로).
> 테스터 보고서의 질문(`Q<n>`)마다 표 밖에 한 줄: 에이전트가 답하면 `에이전트 결정: acceptance-tests-rN Q<n> <답> <근거>`, 답이 사람이 정할 종류면 `사람 결정: acceptance-tests-rN Q<n> <답> <승인자, 발언 원문>`. 테스터가 도구를 제안하면 `사람 결정: 수용 테스트 도구 <도구> <승인|거절> [파일: <백틱으로 감싼 경로>, ...] <승인자, 발언 원문>` 한 줄. 구현 전 게이트가 통과했으면(빨간불 없음) 사람에게 묻고 `수용 테스트 빨간불 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.

| 이의 | 테스트 | 이의 근거 | 판정 | 판정 근거 |
|---|---|---|---|---|
| X-1 | `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/UnknownPostRouteAcceptanceTest.kt` | 85번째 줄이 121자라 detekt `MaxLineLength`(120자)에 걸려 게이트(`./gradlew test build`)가 테스트를 돌리기 전에 `:detekt` 에서 실패함. 확인하는 내용에는 이의 없음, 줄바꿈만 필요. 같은 길이 초과가 `CompanionRouteRaceAcceptanceDockerTest.kt` 53, 236, 273번째 줄에도 있으나 이번 detekt 실행은 지적하지 않음 | test-defect | acceptance-tests-r2 |

에이전트 결정: 새 경로의 응답 DTO에는 옛 앱 전환용 별칭 키(`requestedAt`, 멤버의 `joinedAt`)도 넣지 않음. 새 계약은 옛 키 없이 시작하고, 옛 응답의 별칭은 #353 정리 대상
에이전트 결정: 생성과 수정의 동행 칸은 평평한 칸이 아니라 중첩 객체 `companion` 하나로 받음. 객체 단위 검증이 "전부 있거나 전부 없음"을 구조로 보장해 일부만 든 본문이 400이 됨(intent AC6)
에이전트 결정: 새 목록은 옛 목록과 같은 정렬 번역(`LegacyPartySort`)을 씀. 정렬 키를 새로 정하는 일은 이 브릭의 목표(같은 동작)와 무관해 후속으로 남김
에이전트 결정: 관리자 목록 경로는 기존 관리자 경로 관례(`/admin/...`)를 따라 `/admin/companions`, `/admin/users/{userUuid}/companions`, `/admin/plans/{planUuid}/companions`
에이전트 결정: 한 번 생성의 멱등 범위는 새 값을 두지 않고 `CREATE_POST` 를 씀. 자원이 모집글 uuid로 같고, 충돌 복구 경로(`resolveAfterConflict`)를 그대로 쓸 수 있음
사람 결정: acceptance-tests-r1 Q1 모집글 수정의 동행 정보는 `companion` 객체로 묶어 받고(승인된 intent가 제목 옆에 펼치는 것으로 읽히던 모양을 바꿈), 동행 칸이 객체 바깥에 있으면 400으로 거절 민석, "ㅇㅇ" (2026-12-22, "1번대로 `companion` 객체로 묶고, 동행 칸이 바깥에 있으면 400으로 거절할까요?" 에 대한 답)
에이전트 결정: 바깥 칸 거절은 값이 null이어도 적용하고 `PUT /posts/{postUuid}` 에만 둠. 생성은 `partyUuid` 와 `companion` 중 정확히 하나라는 규칙이 이미 있고, 질문과 답이 수정 요청에 대한 것이었음

에이전트 결정: 구현자 테스트는 잠긴 수용 테스트가 증명하지 않는 두 가지만 새로 작성 — 같은 확인을 두 벌 두면 이후 변경마다 두 곳을 고쳐야 함

에이전트 결정: 모집글 작성 요청의 `companion` 칸은 없을 때 멱등 해시에서 뺌 — 배포 전에 성공한 옛 앱 요청을 배포 뒤 같은 키로 재시도하면 해시가 달라져 409가 되기 때문

에이전트 결정: 한 번에 만들기와 정보 적용의 공용 로직은 새 클래스 없이 `CompanionInfoService` 에 둠 — 그 클래스의 의존성을 전부 그대로 쓰는 코드라 나누면 전달만 늘어남
