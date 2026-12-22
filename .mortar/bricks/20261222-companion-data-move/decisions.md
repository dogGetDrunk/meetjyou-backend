# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | 운영 스키마의 외래 키 상태를 확인하지 못했다는 이유로 이름을 조회하기로 했으므로 개수도 가정할 수 없음. 이름으로 지우는 인덱스 둘은 V27, V51이 만들어 운영에도 있음. 반영: 외래 키가 없거나 여러 개여도 migration이 도는 방식으로 바꾸고, 이름이 다르거나 없는 스키마의 테스트를 더함 | claude-opus-5-6 | |
| 1 | C-r1-02 | 수용 | 응답은 메모리 값이라 저장이 빠져도 테스트가 통과할 수 있음. 반영: `uuid` 와 `createdAt` 을 고칠 수 있는 칸으로 명시하고 `@CreationTimestamp` 를 뺌. DB에서 다시 읽어 확인 | claude-opus-5-6 | |
| 1 | C-r1-03 | 수용 | 옛 앱은 파티를 만든 뒤 모집글을 붙이기 전에도 이미지를 올릴 수 있어 업로드를 유지. 받는 사람은 현재 호스트뿐이라 해가 없음. 반영: 불변식을 다시 씀: 숨은 동안 `uuid` 와 `postUuid` 칸에 없고 어떤 모집글 경로로도 찾을 수 없음. 업로드 주소의 객체 이름에만 보임 | claude-opus-5-6 | |
| 1 | C-r1-04 | 수용 | 읽는 곳 하나를 놓치는 것이 intent의 주된 위험. 반영: 숨은 모집글 테스트가 볼 화면과 순서를 모두 적음(마감 → 삭제 → 다시 붙이기 → 신청 포함) | claude-opus-5-6 | |
| 1 | C-r1-05 | 수용 | 기본값이 `party.createdAt` 이라 번역에서 빠지면 `sort` 없는 요청이 깨짐. 반영: 기본 정렬도 같은 번역을 거치게 하고 정렬 테스트의 대상을 적음 | claude-opus-5-6 | |
| 1 | C-r1-06 | 수용 | 스케줄러 단위 테스트는 저장소 질의의 필터를 보지 못함. 반영: 실제 질의로 도는 정리 테스트에 숨은 모집글과 `image/party/` 경우를 더함 | claude-opus-5-6 | |
| 1 | C-r1-07 | 수용 | 손으로 모으면 빠질 수 있음. 반영: 기대값이 바뀐 테스트 목록을 base와의 diff에서 만드는 방법을 적음 | claude-opus-5-6 | |
| 1 | C-r1-08 | 수용 | 빠진 이름은 409가 500으로 바뀔 수 있음. `uk_post_party` 는 제약과 함께 없어지고 같은 409를 잠금 안의 검사가 줌. 반영: 지금 매핑된 제약 이름과 새 제약 이름을 모두 적음 | claude-opus-5-6 | |
| 1 | C-r1-09 | 수용 | CHECK와 외래 키는 MySQL에서만 걸리고, 두 테스트는 없어질 `party` 테이블을 봄. 반영: 장소 스키마 테스트 둘의 파티 검사를 모집글과 동행 계획서로 옮기고, migration 테스트가 새 CHECK, 외래 키, 유니크 키를 MySQL에서 확인 | claude-opus-5-6 | |

에이전트 결정: 모집글을 숨길 때 본문을 비움. 사용자가 지운 글이고 다시 읽는 곳이 없음. 제목은 옛 파티 이름 자리에 쓰여 남김
에이전트 결정: 옛 정렬 `recruitmentStatus` 는 방향을 뒤집어 모집글 상태로 번역. 상태 이름의 글자 순서가 옛 값과 반대라 그대로 두면 순서가 바뀜
에이전트 결정: 옛 이름을 유지하는 것은 컨트롤러, DTO, 오류 코드, 알림 유형, 서비스 메서드 이름까지. 메서드는 여전히 옛 파티 uuid를 받고 새 경로는 companion-api가 더함
에이전트 결정: 운영의 외래 키 이름에 기대지 않으려고 채팅 테이블은 지우고 새로 만듦. 행은 어차피 모두 지워짐
에이전트 결정: acceptance-tests-r1 Q1 지금처럼 둠. 모집글 이미지 내려받기 주소는 DB를 읽지 않고 어떤 uuid에나 주소를 주며, 이 브릭은 API를 바꾸지 않음. 지운 글의 이미지는 정리 이벤트가 지움
에이전트 결정: acceptance-tests-r1 Q2 지금과 같은 404 `PARTY_JOIN_REQUEST_NOT_FOUND`. 탈퇴가 먼저 끝나면 대기 신청이 지워져 승인할 신청이 없음(기존 `WithdrawalApproveRaceDockerTest` 의 결과)
에이전트 결정: acceptance-tests-r1 Q3 보이는 모집글로 씀. 지금 도구도 파티마다 모집글을 만들고, 부하 테스트가 모집글 목록을 읽음

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경, 목표에서 답이 나오지 않는 범위 판단 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`). intent 목표 절의 미정(`U<n>`)은 항목에서 나왔어도 항상 표 밖에 `사람 결정: U<n> <결정> <승인자, 발언 원문>` 한 줄(gate가 미정마다 이 줄을 확인). 사람이 정할 종류(H1~H7, mission 스킬의 "Decisions for the human")가 아닌 빈칸은 에이전트가 바로 정해 표 밖에 `에이전트 결정: <무엇> <이유>` 한 줄로 남기고, `result.md` 에 이 줄들을 나열.
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | V-r1-01 | 수용 | `CompanionBulkDeleter` 설명을 실제 삭제 순서로 고침. 같은 종류를 `src/main` 과 `src/loadtestData` 의 파티 관련 주석 전체에서 찾아 5곳을 더 고침: `CompanionPlanRepository` 의 잠금 순서, `CompanionPlan` 의 부모와 migration 번호, `CompanionPlanMarker` 의 migration 번호, `CompanionMemberRepository` 의 탈퇴 조회, `OrphanImageSweepScheduler` 의 대상, `PostService` 의 정렬 예시. 서술 글이라 재현 테스트는 없음, 삭제 순서 자체는 외래 키가 있는 MySQL 테스트가 지킴 | claude-opus-5-6 | |
| 1 | V-r1-02 | 수용 | `party.md` 초안의 가리키는 곳을 `CompanionPackageAcceptanceTest` 로 고침. 규칙 파일 8개와 루트 `CLAUDE.md` 가 부르는 코드 이름이 모두 실재하는지도 확인(없는 것은 예시 이름과 프레임워크 이름뿐). 규칙 파일은 잠겨 있어 사람이 `mortar lock-write` 로 적용 | claude-opus-5-6 | |

## 수용 테스트 이의

> 테스터가 잠근 수용 테스트(`logs/acceptance-tests-rN.md`)가 틀렸다고 보면 테스트를 고치지 않고 판정 칸을 비운 행을 더한 뒤 `mortar design-dispatch --role tester --execute`. 테스터가 판정(`test-defect`, `product-defect`, `criteria-gap` 또는 `테스트 결함`, `제품 결함`, `기준 공백`)하면 보고서의 판정을 판정 칸에, 보고서 이름을 판정 근거 칸에 옮김. `product-defect` 는 구현을 고침. `criteria-gap` 은 사람에게 묻고 표 밖에 `사람 결정: X-<n> <결정> <승인자, 발언 원문>` 한 줄(승인된 intent를 바꿔야 하면 그 규칙대로).
> 테스터 보고서의 질문(`Q<n>`)마다 표 밖에 한 줄: 에이전트가 답하면 `에이전트 결정: acceptance-tests-rN Q<n> <답> <근거>`, 답이 사람이 정할 종류면 `사람 결정: acceptance-tests-rN Q<n> <답> <승인자, 발언 원문>`. 테스터가 도구를 제안하면 `사람 결정: 수용 테스트 도구 <도구> <승인|거절> [파일: <백틱으로 감싼 경로>, ...] <승인자, 발언 원문>` 한 줄. 구현 전 게이트가 통과했으면(빨간불 없음) 사람에게 묻고 `수용 테스트 빨간불 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.

| 이의 | 테스트 | 이의 근거 | 판정 | 판정 근거 |
|---|---|---|---|---|
| X-1 | src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyPartyValuesAcceptanceTest.kt | 198번 줄: 한 줄이 120자를 넘어 `./gradlew build` 의 detekt 검사(MaxLineLength)가 실패하고, 그래서 게이트가 어떤 구현으로도 통과할 수 없음. 해당 줄만 나누면 되고 확인하는 내용은 그대로 두면 됨 | test-defect | acceptance-tests-r2 |
| X-2 | src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionChatAcceptanceTest.kt | 104번 줄: 한 줄이 120자를 넘어 `./gradlew build` 의 detekt 검사(MaxLineLength)가 실패하고, 그래서 게이트가 어떤 구현으로도 통과할 수 없음. 해당 줄만 나누면 되고 확인하는 내용은 그대로 두면 됨 | test-defect | acceptance-tests-r2 |
| X-3 | src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionExitAcceptanceTest.kt | 97번 줄: 한 줄이 120자를 넘어 `./gradlew build` 의 detekt 검사(MaxLineLength)가 실패하고, 그래서 게이트가 어떤 구현으로도 통과할 수 없음. 해당 줄만 나누면 되고 확인하는 내용은 그대로 두면 됨 | test-defect | acceptance-tests-r2 |
| X-4 | src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyTwoStepCreateAcceptanceTest.kt | "AC17 옛 경로 조회와 모집글 붙이기가 404다": 없는 파티 uuid의 `GET /parties/{uuid}/members` 에 404를 기대하지만, 이관 전 코드(커밋 8d32ad1의 `PartyService.getPartyMembers`)는 멤버십부터 확인해 403 `PartyMemberAccessDeniedException` 을 답함. G3은 옛 경로가 "지금과 같게 동작"할 것을 요구하고 이 차이는 의도된 차이 넷에 없음. 404로 바꾸면 이관 전 동작과 달라짐. 이 한 줄만 403이거나 멤버 경로를 빼야 함. 나머지 줄은 그대로 맞음 | criteria-gap | acceptance-tests-r3 |
| X-5 | src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt | "AC3 멤버십, 신청, 계획서 사본, 채팅방의 부모는 모집글뿐이고 모집글을 가리키는 외래 키는 연쇄 삭제가 없다": 모집글을 가리키는 모든 외래 키에 연쇄 삭제가 없기를 기대하지만, 확정 인터페이스의 DB 스키마는 "No FK to `post` from `companion_*` or `chat_room` cascades (as today for party)"로 새 테이블만 말함. 실제로 걸리는 셋(`fk_comp_preference_post`, `fk_post_view_counts_post`, `fk_post_view_logs_post`)은 V14와 V16이 처음부터 연쇄 삭제로 만든 것이고 이 브릭이 바꾸기로 한 적이 없음. 조회 대상을 `companion_*` 와 `chat_room` 으로 좁히면 맞음. MySQL 8.0.46에서 실행해 확인 | test-defect | acceptance-tests-r4 |
| X-6 | src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt | "AC3 장소 CHECK 셋이 상점과 관광공사 값을 함께 가진 행을 거절한다": `PLAN_INSERT` 가 `post_id` 를 늘 1로 넣어서, 앞의 "tour id only" 행이 들어간 뒤 "place only" 행이 `uk_companion_plan_post`(모집글 하나에 계획서 하나, 확정 인터페이스)에 걸려 CHECK까지 가지 못함. 행마다 다른 `post_id` 를 쓰면 맞음(외래 키 검사는 이미 꺼져 있음). `chk_post_single_place` 부분은 통과. MySQL 8.0.46에서 실행해 확인 | test-defect | acceptance-tests-r4 |

사람 결정: X-4 이관 때 지운 파티(어디에도 없는 파티 uuid)의 `GET /parties/{uuid}/members` 는 지금처럼 403(멤버 아님)을 유지. 나머지 옛 경로는 404 민석, "3번은 추천대로"
사람 결정: acceptance-tests-r3 Q1 X-4와 같은 질문. 403 유지 민석, "3번은 추천대로"

에이전트 결정: 모집글 목록의 읽은 행 수 테스트(`PostListRowsExaminedDockerTest`)는 페이지 쿼리 상한 60을 그대로 두고, 전체 개수 쿼리는 "글 수 이하"라는 상한을 따로 둠. 숨은 글을 빼는 조건이 생겨 MySQL이 개수 쿼리가 읽은 인덱스 행을 보고하기 때문(조건 없는 COUNT는 0으로 보고). 실측(글 315개): 페이지 쿼리는 `idx_post_hidden_created_at` 으로 10행, 개수 쿼리는 315행 0.06ms로 옛 형태 0.05ms와 비슷

에이전트 결정: `UserUniqueRaceDockerTest` 와 `RefreshTokenRotationConcurrencyDockerTest` 의 설정 클래스에서 `@SpringBootConfiguration` 을 떼고 `@ContextConfiguration` 으로 직접 가리킴. 앱 전체를 띄우는 dockerTest가 이 설정을 스캔해 가짜 탈퇴 부품이 든 `userService` 를 쓰고 있었고, 그래서 승인과 탈퇴 경합 수용 테스트가 진짜 탈퇴를 실행하지 못함
