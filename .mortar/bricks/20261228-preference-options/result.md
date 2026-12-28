# 결과

## 결과 요약

- 디자이너가 확정한 선호 값 7개를 회원가입, 프로필 수정, 모집글 동행자 조건, 라운지 필터에서 쓸 수 있음
- 성격 6개: 활발한 `ACTIVE`, 유머러스한 `HUMOROUS`, 진지한 `SERIOUS`, 독립적인 `INDEPENDENT`, 계획적인 `ORGANIZED`, 즉흥적인 `SPONTANEOUS`. 기타 1개: 음주를 하지 않아요 `NOT_DRINK`
- 필터 규칙, 성격 최대 3개 저장, '무관' 처리는 바꾸지 않음

## 변경 내용

- 서버 값 목록 `Personality`, `Etc` 에 값 추가
- `V66__add_designer_preference_values.sql`: `preference` 테이블에 7행만 추가, 이미 있는 값은 건너뜀, 기존 행은 그대로
- 지난 수용 테스트 두 곳 수정(테스터가 고침, 검사는 약해지지 않음)
  - `LoungeFilterAcceptanceTest`: 모르는 값이면 400이라는 검사의 예를 정식 값이 된 `NOT_DRINK` 에서 `UNKNOWN` 으로
  - `PreferenceOptionMigrationAcceptanceDockerTest`: 서버와 DB의 값 목록 비교를 V64 시점이 아니라 최신 migration 기준으로
- 테스트 수(base와 비교): 추가 H2 29개(저장과 조회 15, 필터 14)와 이관 테스트 파일 1개(MySQL, 개수는 CI에서 확인), 고침 2, 합침 0, 삭제 0
- 잠긴 수용 테스트: 파일 5개(새 파일 3, 고친 지난 파일 2)

## 비평 결정

- 생략 (S)

## 구현 후 검증

- 생략 (S)

## gate 근거

- 최종 게이트 `20261228T140445Z-5d6a7b1d`: 커밋 3058d48, 13.4초, 통과. H2 테스트 2,221개, 실패 0, 건너뜀 0
- 이 실행의 `:test` 는 Gradle 빌드 캐시에서 나옴(`FROM-CACHE`). 실제 실행은 같은 구현과 같은 테스트로 돌린 앞선 수용 검사
- 수용 검사 통과 `20261228T140349Z-2b7be5e9`: 커밋 e565cf1
- 구현 전 실패 `20261228T134702Z-09936efc`: 값 7개를 뺀 뼈대 커밋 d5c4147 에서 게이트가 실패함. 엔진은 기준을 묶어 판정하므로 기준 하나하나의 실패는 확인하지 않음
- `dockerTest` 는 로컬에서 돌리지 못함(Docker 없음). AC7과 AC8은 PR의 CI가 확인

## 핵심 결정과 기각한 대안

- 필터에서 고르는 성격 개수는 서버가 제한하지 않음. 기각: 서버에서 3개로 제한(3개 제한은 앱 화면의 몫)
- 이미 있는 값이 있어도 실패하지 않게 `INSERT IGNORE` 사용, V64와 같은 방식

### 에이전트가 정한 것

- 에이전트 결정: spec 비평 생략, S 크기라 선택 사항이고 값 목록 두 곳과 INSERT migration 하나만 바뀜
- 에이전트 결정: migration 파일 이름은 `V66__add_designer_preference_values.sql`, 지난 수용 테스트가 `add_preference_options` 로 끝나는 파일을 하나로 보고 찾기 때문
- 에이전트 결정: 새 성격은 목록 끝에, `NOT_DRINK` 는 `DRINK` 바로 뒤에 둠, `NOT_SMOKE` 와 같은 배치이고 이름으로 저장되어 순서는 동작에 영향 없음
- 에이전트 결정: 지난 수용 테스트 `LoungeFilterAcceptanceTest` 도 테스터가 고치는 데 동의, 모르는 값이면 400이라는 검사의 예로 `NOT_DRINK` 를 써서 목표와 충돌함. 검사를 빼지 않고 다른 모르는 값으로 바꿨는지 테스트가 공개되면 확인
- 에이전트 결정: acceptance-tests-r3 Q1 지금은 빨간불 승인을 요청하지 않음, 테스트가 공개되면 값 7개를 뺀 임시 사본에서 AC1~AC6 테스트를 돌려 실패를 직접 확인함. 뼈대에 이미 값 이름이 있어 `mortar gate --new-tests` 의 통과(종료 코드만 봄)는 이 기준들의 증거가 되지 못함. 임시 사본에서 실패하지 않는 기준이 있으면 머지 전에 사람에게 물음
- 에이전트 결정: acceptance-tests-r3 Q2 AC7과 AC8은 `./gradlew dockerTest` 로 따로 확인함, 최종 커밋의 통과는 PR의 CI(`./gradlew build dockerTest`)로, 빈 V66에서의 실패는 Docker를 쓸 수 있을 때 로컬에서 확인함. 로컬 게이트의 통과를 AC7과 AC8의 증거로 쓰지 않음. 실패를 확인하지 못하면 머지 전에 사람에게 승인을 물음
- 에이전트 결정: 빈 뼈대를 새 값 이름 없이 다시 만들어 `mortar gate --new-tests` 를 다시 받고 바로 되돌림. 첫 뼈대는 enum에 값 7개를 이미 넣어 H2 테스트의 구현이 끝난 상태였고, 그래서 5차 테스트가 구현과 뼈대에서 모두 통과해 "뼈대에서도 통과한다"는 이유로 거부됨. 숨긴 테스트는 새 값을 문자열로만 써서 이름이 없어도 컴파일됨

## 돌아본 점

- 수용 검사가 네 번 실패하고 테스터를 여섯 번 돌림. 마지막 거부의 원인은 테스트가 아니라 첫 빈 뼈대였음: 값 이름을 뼈대에 미리 넣어 구현 없이도 테스트가 통과함
- 테스터가 두 번째 수정에서 이 점을 질문으로 짚었는데 바로 고치지 않아 두 번을 더 돌림. enum 값처럼 이름이 곧 동작인 변경은 뼈대에 이름을 넣지 않아야 함
- 첫 세 번의 실패 원인은 따로 확인하지 않음
- 원인을 찾으려고 사용자 승인을 받아 숨긴 테스트를 열어 봄. 그 뒤 구현과 테스트는 바꾸지 않음

## 남은 후속 작업

- 머지 뒤 iOS 레포 이슈 #17 수정(AC9): 오케스트레이터 세션이 함
- 서버만 이전 버전으로 되돌릴 때는 새 값을 쓰는 `user_preference`, `comp_preference` 행을 먼저 지워야 함. 이전 서버는 모르는 값이 있는 모집글 조회에서 500을 냄
- 게이트 경고, 구현을 시작한 뒤 바뀐 수용 테스트
  - acceptance-tests-r2, r3, r4: 테스트 결함 판정에 따른 수정. 새 파일 3개와 `PreferenceOptionMigrationAcceptanceDockerTest`, r2와 r4는 `LoungeFilterAcceptanceTest` 도
  - acceptance-tests-r5: 모집글 요청 모양을 계획서에 채운 뒤의 수정. `DesignerLoungeFilterAcceptanceTest`, `DesignerPreferenceOptionAcceptanceTest`
- 사람에게 넘긴 요청: 0건

## 미션 기준 결과

- 미션 20261228-preference-options-mission v1
- G1 (전부): 확인됨. AC1~AC6 수용 테스트 통과
- G2 (전부): 확인 대기. MySQL 이관 테스트는 PR의 CI가 실행, 결과는 PR 댓글에 남김
- G3 (이슈 수정 전 단계): 확인 대기. 머지 뒤 오케스트레이터 세션이 수정
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6
- 확인되지 않은 사례: AC7 (PR의 CI에서 실행), AC8 (PR의 CI에서 실행), AC9 (머지 뒤 이슈 수정)
