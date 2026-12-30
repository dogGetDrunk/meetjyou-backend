# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.
> `결과 분류` 는 수용이든 기각이든 지적마다 하나: `결함`(그대로 두면 결함이 생김), `보완`(문서나 테스트만 나아짐), `변화 없음`(바뀐 것 없음). `결함` 이면 `안 고쳤으면` 칸에 무엇이 어떻게 잘못됐을지 한 줄 필수. 빠지거나 표 밖의 목록 줄로 적으면 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 결과 분류 | 안 고쳤으면 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|---|---|
| 1 | C-r1-01 | 수용 | 게이트 명령은 `test` 와 `build` 뿐이고 실제 MySQL 테스트(`dockerTest`)는 CI만 돌림. 이 세션은 Docker에 닿지 못하므로 CI 실행과 로그 확인을 마일스톤 4로 넣고, 그 전까지 미확인으로 둠 | 보완 | | claude-opus-5-6 | |
| 1 | C-r1-02 | 수용 | 새 오류 문구 두 개와 경로별 API 설명에 들어갈 내용을 계획에 적음. 공통 오류 문서(`ApiErrorDocs`)는 완료된 동행의 오류만 싣고 신청 오류는 없어 바꾸지 않음 | 보완 | | claude-opus-5-6 | |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경, 목표에서 답이 나오지 않는 범위 판단 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`). intent 목표 절의 미정(`U<n>`)은 항목에서 나왔어도 항상 표 밖에 `사람 결정: U<n> <결정> <승인자, 발언 원문>` 한 줄(gate가 미정마다 이 줄을 확인). 사람이 정할 종류(H1~H7, mission 스킬의 "Decisions for the human")가 아닌 빈칸은 에이전트가 바로 정해 표 밖에 `에이전트 결정: <무엇> <이유>` 한 줄로 남기고, `result.md` 에 이 줄들을 나열.
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|

## 수용 테스트 이의

> 테스터가 잠근 수용 테스트(`logs/acceptance-tests-rN.md`)가 틀렸다고 보면 테스트를 고치지 않고 판정 칸을 비운 행을 더한 뒤 `mortar design-dispatch --role tester --execute`. 이의 칸은 `X-<n>`, 테스트 칸은 기준 번호(`AC5`. 숨긴 테스트는 이것만 가능) 또는 체크아웃에 있는 파일 경로(여럿이어도 되고 테스트 이름이나 설명을 붙여도 됨). 엔진이 읽지 못하는 행이 있으면 테스터를 띄우지 않고 고칠 행을 알려 줌. 테스터가 판정(`test-defect`, `product-defect`, `criteria-gap` 또는 `테스트 결함`, `제품 결함`, `기준 공백`)하면 보고서의 판정을 판정 칸에, 보고서 이름을 판정 근거 칸에 옮김. `product-defect` 는 구현을 고침. `criteria-gap` 은 사람에게 묻고 표 밖에 `사람 결정: X-<n> <결정> <승인자, 발언 원문>` 한 줄(승인된 intent를 바꿔야 하면 그 규칙대로).
> 테스터 보고서의 질문(`Q<n>`)마다 표 밖에 한 줄: 에이전트가 답하면 `에이전트 결정: acceptance-tests-rN Q<n> <답> <근거>`, 답이 사람이 정할 종류면 `사람 결정: acceptance-tests-rN Q<n> <답> <승인자, 발언 원문>`. 테스터가 도구를 제안하면 `사람 결정: 수용 테스트 도구 <도구> <승인|거절> [파일: <백틱으로 감싼 경로>, ...] <승인자, 발언 원문>` 한 줄. 구현 전 게이트가 통과했으면(빨간불 없음) 사람에게 묻고 `수용 테스트 빨간불 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.

| 이의 | 테스트 | 이의 근거 | 판정 | 판정 근거 |
|---|---|---|---|---|
| X-9 | `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/reapplylimit/CancelApplicationRaceDockerAcceptanceTest.kt` | The Spring context never starts, so no scenario runs. CI run 52729255858 (`./gradlew build dockerTest`, commit e612b191): only this spec failed, with `BeanDefinitionOverrideException`. Every other `@SpringBootTest` under `src/dockerTest` (15 files) has `@ActiveProfiles("test")` and `spring.main.allow-bean-definition-overriding=true`, because component scan also picks up nested configs of other specs; this file has neither | test-defect | acceptance-tests-r5 |

## 에이전트 결정

에이전트 결정: 취소와 동시에 들어온 승인이나 거절이 지면 404로 답함(앞서 거절된 신청이 있어도 같음) 지금 취소로 행이 지워졌을 때의 응답과 같고, 취소가 끝난 뒤 새로 들어온 요청만 AC20을 따름
에이전트 결정: 가장 최근 신청을 찾는 저장소 메서드를 취소 제외 이름(`findLatestNotCancelled`)으로 바꿈 옛 이름을 남기면 취소한 신청까지 읽는 호출이 다시 생길 수 있음
에이전트 결정: acceptance-tests-r1 Q1 `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/JoinRequestRouteAcceptanceTest.kt` (the case that re-applies 25 hours after a rejection, and its title) and `src/test/java/com/dogGetDrunk/meetjyou/acceptance/sentread/SentApplicationReadAcceptanceTest.kt` (the `DATEADD(HOUR, -25, status_changed_at)` update before a second application); move both past 3 days, for example 73 hours, and keep every other check; 두 파일의 존재와 옛 값의 위치를 체크아웃에서 확인함
에이전트 결정: 빈 뼈대 필요 없음 수용 테스트가 새 상태와 오류 코드를 문자열로만 써서 이름 없이도 컴파일되고, enum 값을 미리 넣으면 구현 일부가 끝난 셈이 됨
에이전트 결정: acceptance-tests-r3 repair (done, no longer applies): the only known problem is the line length. detekt (`MaxLineLength`, 120) fails the build before any test runs. Wrap every line longer than 120 characters and change nothing else, no check, value or case: `CancelApplicationRaceDockerAcceptanceTest.kt` lines 83, 177, 204; `CancelledApplicationVisibilityAcceptanceTest.kt` lines 115, 196, 219, 282, 285, 298, 304, 323, 350; `ReapplicationLimitAcceptanceTest.kt` lines 98, 143, 163, 340, 343, 354, 387, 446, 450, 466, 487. The whole report has exactly three `##` sections, in this order, checked against the engine's rules: (1) `## Technique tables` with at least one table; (2) `## Tests` with these three files, each as a path heading in backticks, its `Cases:` line and the whole file in one fenced block; `Cases:` lines: ReapplicationLimit `AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC14, AC15, AC18, AC22`, CancelledApplicationVisibility `AC9, AC10, AC11, AC12, AC13, AC17, AC20`, CancelApplicationRaceDocker `AC16, AC21`; (3) `## Questions` with `None.` alone. Leave out `## Earlier tests`: the two earlier files are right and the engine keeps them. Leave out Verdicts, Removed, Dependency proposal and every other `##` heading
사람 결정: 테스터를 고친 지침으로 한 번 더 돌리고, 그래도 실패하면 숨긴 수용 테스트를 열어 원인을 확인함 damiannlee, "그래"
에이전트 결정: 이의 X-1부터 X-8까지를 거둠 숨긴 테스트를 열어 보니 판정할 내용이 아니라 줄 길이 문제였고, 테스트가 맞는지에는 이견이 없음. 이의 표가 비면 보고서에 판정 섹션이 필요 없어 형식 오류도 줄어듦
에이전트 결정: 숨긴 수용 테스트를 2026-12-30에 읽기 전용으로 엶(사람 승인은 위 줄) 제품 코드는 연 뒤에 바꾸지 않았고, 이후 제품 코드를 바꾸면 `result.md` 에 그 이유를 적음
에이전트 결정: acceptance-tests-r4 repair (done, no longer applies): every H2 scenario passed; the only known problem is that `ReapplicationLimitAcceptanceTest.kt` and `CancelledApplicationVisibilityAcceptanceTest.kt` use the shared H2 database and leave rows that break the clean-up of later specs. In both files add `properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"]` to `@SpringBootTest` and `import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL`, exactly as `JoinRequestRouteAcceptanceTest.kt` does with the same profile and mock beans. Change nothing else, no check, value or case, and keep every line within 120 characters. The whole report has exactly three `##` sections, in this order: (1) `## Technique tables` with at least one table; (2) `## Tests` with these two files only, each as a path heading in backticks, its `Cases:` line and the whole file in one fenced block; `Cases:` lines: ReapplicationLimit `AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC14, AC15, AC18, AC22`, CancelledApplicationVisibility `AC9, AC10, AC11, AC12, AC13, AC17, AC20`; (3) `## Questions` with `None.` alone. Leave out every other `##` heading; the engine keeps the files the report does not write
에이전트 결정: 진단용 통합 테스트 `ReapplicationFlowIntegrationTest` 를 지움 수용 테스트가 실행되지 않던 동안 제품을 확인하려고 만든 것이고, 같은 상황을 이제 수용 테스트가 모두 확인함
에이전트 결정: acceptance-tests-r5 repair for X-9 (done, no longer applies): in `CancelApplicationRaceDockerAcceptanceTest.kt` make the class annotations the same as in `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionRouteRaceAcceptanceDockerTest.kt`: `@SpringBootTest(classes = [MeetjyouApplication::class], webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["spring.config.additional-location=file:./src/test/resources/", "spring.main.allow-bean-definition-overriding=true"])` over several lines, then `@ActiveProfiles("test")`, with the imports `com.dogGetDrunk.meetjyou.MeetjyouApplication` and `org.springframework.test.context.ActiveProfiles`. Change nothing else, no check, value, case or dynamic property, and keep every line within 120 characters. The whole report has exactly four `##` sections, in this order: (1) `## Verdicts` with the one heading `### X-9 test-defect` (or another verdict if you judge so) and the reason below it; (2) `## Technique tables` with at least one table; (3) `## Tests` with this one file only: its path heading in backticks, `Cases: AC16, AC21` and the whole file in one fenced block; (4) `## Questions` with `None.` alone. Leave out every other `##` heading; the engine keeps the files the report does not write
