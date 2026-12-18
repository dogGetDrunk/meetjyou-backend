# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 파티에 계획서를 연결하면(파티 생성, 파티 정보 수정) 원본을 빌려 쓰지 않고 파티가 가진 사본을 새로 만들어 연결함. 사본은 파티 일정 안의 장소만 담고 메모는 없으며 주인이 없음
- 사본은 파티의 일부(`party_plan`, `party_plan_marker` 테이블, V60)라서 현 파티장만 파티 전용 주소(`PUT /parties/{uuid}/plan`, `/plan/markers`)로 고치고, 완료된 파티는 409, 파티와 함께 지워짐. `/plans` 는 개인 계획서만 다룸
- 원본과 사본은 완전히 독립. 그래서 이전 구조가 어긋남을 막으려고 두던 장치 넷이 사라짐: 위임 때 사본 생성, 완료 스냅샷, 원본 삭제 때 파티에서 떼기, 완료 파티 계획서 수정 차단 예외
- 내 계획서 목록에서 모집 상태 칸 제거(팀 안건으로 올릴 것)
- 성공 기준 SC1~SC10 모두 테스트로 확인(아래 표)
- 작업 중 문제: 단위 테스트 전체 실행이 두 번(2시간, 9시간) 끝나지 않고 멈춤. 같은 부모 아래 같은 이름의 Kotest 테스트 두 개가 원인이었음(`PlanServiceTest` 의 "소유자가 삭제하면"). Kotest는 이때 시작하지 않은 테스트의 실패를 보내고 Gradle은 실패 대신 영원히 기다림. 두 테스트를 하나로 합쳐 해결했고, 이후 긴 실행은 멈춤 감시를 붙여 돌림

## 변경 내용

- 새 파티 계획서 영역(`party/plan/`): 엔티티 둘과 저장소, 연결할 때 사본을 만드는 `PartyPlanLinker` 와 `PlanCopy`, 읽기 `PartyPlanReader`, 쓰기 `PartyPlanService`, 쓰기 잠금 `PartyPlanWriteLock`(파티 행 → 현 파티장 확인 → 완료 확인 → 파티 계획서 행)
- 개인 계획서와 파티 계획서가 공유하는 칸은 공통 상위 클래스(`plan/PlanFields`, `plan/MarkerFields`)로 두어 마커 코드가 두 벌이 되지 않게 함
- 마이그레이션 V60: 새 테이블 둘만 만들고, 옛 연결 칸(`party.plan_id`, `post.plan_id`, `party.plan_snapshot`)은 매핑만 끊고 남김(확장 단계)
- 파티 정보 수정의 `planUuid`: 지금 사본 uuid면 그대로 둠, 호출자의 다른 개인 계획서면 옛 사본을 지우고 새로 복사, 비우면 사본 삭제. 모든 파티 응답과 모집글 응답의 `planUuid` 는 사본 uuid
- 모집글의 계획서 공개 여부는 파티에 계획서가 있을 때만 값을 가짐(없으면 생성과 수정 모두 null)
- 파티 일괄 삭제 순서에 파티 계획서 마커 → 파티 계획서 추가
- 부하 테스트 데이터 도구(시드, 정리, 스키마 검사)와 `docs/ops/loadtest-data.md` 에 새 테이블 반영
- 규칙 문서 갱신: `.claude/rules/party.md`, `post-plan.md`, `place.md`, `user.md`
- 테스트 수(base와 비교, 성공 장면 기준 Kotest 잎 테스트를 이름으로 셈)
  - 추가 28: 새 파일 25(`PartyOwnedPlanIntegrationTest` 13, `PartyPlanServiceTest` 7, `PartyPlanSchemaDockerTest` 5)와 기존 파일 3
  - 고침: 이름을 바꾼 테스트 36, 그 밖에 이름은 그대로 두고 본문을 고친 테스트가 있는 파일 34개(파일 안 테스트 수는 세지 않음)
  - 합침 1: `PlanServiceTest` 의 같은 이름 두 테스트를 하나로(검사 둘 다 유지)
  - 삭제 13: 범위에서 없어진 동작(완료 스냅샷, 원본 삭제 때 파티에서 떼기, 위임 때 사본 생성)의 테스트. 파일째 지운 것 3(`PlanSnapshotSizeDockerTest` 1, `PlanDeleteCompletedPartyDockerTest` 2). 기존 파일 안에서 줄어든 10 중 일부는 이름이 바뀐 다른 테스트로 검사가 옮겨졌을 수 있음(이름만으로는 합침과 삭제를 가르지 못함)

## 성공 기준 결과

| 기준 | 결과 | 근거 |
|---|---|---|
| SC1 연결하면 파티 일정으로 자른 메모 없는 사본 | 확인됨 | `PartyOwnedPlanIntegrationTest` "본인 계획서로 파티를 만들면", `CreatePartyTest`, `PlanCopyTest` |
| SC2 원본과 사본 독립 | 확인됨 | `PartyOwnedPlanIntegrationTest` "원본과 사본" |
| SC3 `/plans` 로 사본 접근 불가, 내 계획서 목록에 없음 | 확인됨 | `PartyOwnedPlanIntegrationTest`(연결한 사람이 `/plans` 다섯 경로 모두 404, 목록에 원본만) |
| SC4 현 파티장만 수정, 그 밖 403, 완료 409 | 확인됨 | `PartyPlanServiceTest`, `PartyOwnedPlanIntegrationTest` "파티 계획서 쓰기", `CompletedPartyWriteIntegrationTest` |
| SC5 위임에 사본 없음, 새 파티장이 바로 수정 | 확인됨 | `PartyExitIntegrationTest` |
| SC6 스냅샷 없음 | 확인됨 | 완료된 파티도 같은 파티 계획서를 보여 줌(`PartyPlanViewTest` "완료된 파티의 계획서 조회"). 스냅샷 칸 매핑과 저장, 조회 코드 제거(`Party.planSnapshot`, `readPlanSnapshot`) |
| SC7 교체나 해제 때 옛 사본 삭제, 파티 일괄 삭제 때 사본 삭제 | 확인됨 | `PartyOwnedPlanIntegrationTest` "파티 정보 수정의 planUuid", `PartyExitIntegrationTest`, `PartyPlanSchemaDockerTest` |
| SC8 내 계획서 목록에 모집 상태 없음 | 확인됨 | 응답 DTO에서 칸 자체를 지움(`PlanSummaryResponse.recruitStatus`, `PlanRecruitStatus` 삭제)이라 응답에 나올 수 없음. HTTP 응답에 키가 없음을 직접 단언하는 테스트는 없음. 목록에 사본이 없는 것은 `PartyOwnedPlanIntegrationTest` |
| SC9 읽기 규칙 유지(파티원이나 공개 모집글만, 누구에게나 잘린 모습) | 확인됨 | `PartyPlanViewTest`, `GetAllPostsPlanResolutionTest`, `PostDetailConnectionIntegrationTest` |
| SC10 `./gradlew test`, `./gradlew dockerTest` 통과 | 확인됨 | 아래 gate 근거 |

## 비평 결정

- 1라운드, 6건 모두 수용(`decisions.md`)
  - 옛 칸 셋을 같은 배포에서 지우면 롤백이나 배포 전환 중 옛 컨테이너가 파티와 모집글 조회 전부에서 실패함 → 확장과 축소 두 단계로 나눔(V60은 새 테이블만)
  - 파티 계획서 기간은 파티의 현재 일정. 읽을 때 잘라 보이고, 마커 교체는 요청 그대로 저장(일정이 준 뒤 숨은 마커는 교체 때 사라짐)
  - 목 객체 테스트로는 `/plans` 접근 불가를 증명 못 함 → 실제 경로 다섯 곳을 부르는 통합 테스트
  - 모집글 수정도 계획서 유무로 공개 여부를 정함
  - 관리자 계획서별 파티 조회가 파티 계획서를 거치도록 바뀐 사례 테스트
  - 완료 파티 허용 목록 문서(`ApiErrorDocs`) 갱신
- 비평자는 같은 회사 모델(claude, `same_vendor: true`). 다른 회사 모델을 쓸 수 없어 엔진이 대체함

## 구현 후 검증

- 1라운드(커밋 `6f138ba`): 3건, 모두 수용
  - 계획서 없는 파티의 모집글 수정에서 공개 요청이 null로 남는 사례 테스트 누락 → `PostPartySyncIntegrationTest` 에 추가
  - 새 엔티티 둘에 V60의 CHECK 제약(장소 출처 하나) 선언 누락으로 H2 스키마가 MySQL보다 느슨함 → `@Check` 선언과 H2 스키마 확인 사례 추가
  - spec 확정 인터페이스의 장소 교체 본문 형식이 REQ-003과 엇갈림 → 문서 정정
  - 두 테스트는 수정 전 코드(모집글은 검증자가 말한 회귀를 일부러 넣은 코드)에서 실패하고 수정 뒤 통과하는 것을 확인
- 2라운드(커밋 `10909ac`): 세 항목 모두 닫힘, `No defects found.`
- 검증자도 같은 회사 모델(claude-opus-5-5)
- 실행 실패와 재시도: 없음

## gate 근거

- 최종 gate: 실행 `20261218T020011Z-0480a573`, 2026-12-18 02:00:11 UTC, 3.3초, HEAD `7deb3aa`(base `d3627430` 병합). exit 0. Gradle이 테스트 작업을 up-to-date로 봄(직전 실행과 입력이 같음, base 병합은 문서 두 파일뿐). 엔진 경고: "verification round 2 still stands: since 10909ac3cfb6 only the base changed (7626c90a6524 to d3627430fdca), in files the brick does not change, and the brick's own diff is unchanged"
- 테스트가 실제로 돈 실행: `20261218T015744Z-8097f898`, 2026-12-18 01:57:44 UTC, 127.6초, HEAD `f2eb7d5`. 테스트는 통과했고 base가 앞서 있어 base 확인에서 멈췄음
- 단위 테스트 1,323개 통과, 실패 0, 건너뜀 0(`build/test-results/test`)
- dockerTest(MySQL Testcontainers, gate 밖에서 직접 실행): HEAD `7deb3aa` 에서 254개 통과, 실패 0, 건너뜀 0(4분 7초, `build/test-results/dockerTest`)
- detekt: 첫 gate에서 29건으로 실패 → 쓰기 잠금 분리, 저장소 메서드 이름의 밑줄 제거, 이유를 단 `LongParameterList` 억제(기존 관례), 긴 줄 정리로 해결. 기준선은 319건에서 315건으로 줄었음(기존 Marker, Plan, PlanService, PostService 항목을 억제로 옮김, 새 항목 추가 없음)

## 핵심 결정과 기각한 대안

- 파티 계획서는 계획서 테이블이 아니라 파티 애그리거트의 별도 엔티티(민석, 2026-12-17 "확정하고 진행해")
  - 근거: 사본의 불변식(현 파티장만 수정, 완료 뒤 수정 불가, 기간 = 파티 일정, 파티원과 공개 모집글만 읽기, 파티와 함께 삭제)이 모두 파티 상태로 판단됨. 사본은 개인 계획서의 한 종류가 아니라 파티의 일부
  - 기각: 계획서의 주인 칸 비우기(빈 값이 파티 사본을 뜻하는 의미 결합, 고아 사본을 DB가 못 막음), 계획서에 파티 칸 추가(배타 칸, 목록 N+1), 상속(하위 타입 없는 공통 행을 DB가 못 막음, 조인 비용)
  - 마커 중복 우려는 공통 상위 클래스와 공통 생성기로 줄여 엔티티 선언, 저장소, DDL만 두 벌
- 파티 계획서는 파티 전용 주소로(민석 "B"). 기각: 기존 `/plans/{uuid}` 재사용(한 주소에 권한 규칙 둘, 완료 경합 막으려면 계획서 경로에 파티 잠금 추가 필요)
- 사본에는 계획서 메모와 장소 메모를 넣지 않음. 파티 날짜가 바뀌면 읽을 때 잘라 보여 주고, 마커 교체는 요청 그대로 저장
- 옛 칸 삭제는 다음 마이그레이션으로 미룸(확장과 축소). 기각: 한 번에 삭제(롤백과 배포 전환 중 장애)
- 쓰기 잠금 분리: 서비스에 잠금과 검사를 두면 함수당 throw 4개, 생성자 7개. 기각: 정적 분석 기준선에 추가(규칙상 금지)

## 남은 후속 작업

- **머지 확인 필요**: 이 PR은 `db/migration/V60__party_owned_plan.sql` 을 포함하므로 머지 = 운영 배포 + Flyway 실행
- 축소 마이그레이션: `party.plan_id`, `post.plan_id`, `party.plan_snapshot` 삭제. 이때 부하 테스트 도구의 옛 칸 차단 규칙 두 개(`SchemaGuard`)도 함께 제거
- iOS 레포 이슈로 넘길 것
  - 파티 계획서 읽기와 쓰기 주소가 `/parties/{uuid}/plan` 으로 바뀜. 파티와 모집글의 `planUuid` 는 사본 uuid라 `/plans/{uuid}` 로 열면 404
  - 장소 교체 본문은 `{ "markers": [...] }`
  - 내 계획서 목록 응답에서 `recruitStatus` 제거
  - 모집글 목록 `sort=plan.title` 은 이제 400(없는 정렬 필드)
  - 배포 순서: 서버 배포 뒤 옛 앱은 파티 계획서를 `/plans` 로 열지 못함. 앱 전환 시점을 프론트와 맞출 것
- 팀 안건: 내 계획서 목록의 모집 상태 칸 제거(intent 결정, 안건으로 올리기로 함)
- 기존 파티, 개인 계획서, 마커 엔티티에도 마이그레이션의 CHECK 제약(V49, V50, V58) `@Check` 선언이 없음. H2 스키마가 MySQL보다 느슨함(구현 검증 1라운드에서 발견, 이 브릭 결정 밖)
- 구현 검증 2라운드 후속: 새 모집글 수정 테스트는 공개 여부가 이미 null인 모집글에서 시작해서, 요청의 `true` 를 그대로 넘기는 회귀는 잡지만 저장된 값을 계획서 상태와 상관없이 유지하는 회귀는 잡지 못함
- 비평과 구현 검증 모두 같은 회사 모델이 수행함(다른 회사 모델 미사용)
