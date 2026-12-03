# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 가입에 쓴 소셜 계정을 해제한 뒤 그 계정으로 로그인 404, 가입 409가 반복되던 문제(#302) 수정
- 원인은 unlink 코드가 아니라, V37 이후 신원 판별에 쓰이지 않는 레거시 `user.external_id` 에 남아 있던 전역 UNIQUE. 이 제약만 DROP(V53)해 신원 유일성을 `user_social_account (provider, external_id)` 하나로 일원화
- migration이 인덱스를 지우는 것만으로, 수정 전에 이미 해제한 운영 사용자도 데이터 보정 없이 풀림

## 변경 내용

- `V53__drop_user_external_id_unique.sql`: `uk_user_external_id` DROP. 컬럼과 NOT NULL 유지, 가입 때 계속 기록
- `User`: `@Table` 의 external_id `UniqueConstraint` 제거(H2 스키마도 같은 상태), 익명화 주석 갱신
- `UserUniqueConstraints.EXTERNAL_ID` 제거, `UserService` 의 가입 409 매핑을 `uk_social_account_provider_external` 단일로 정리
- `.claude/rules/user.md`: UNIQUE 재추가 금지와 이유, 남은 contract 범위와 프로필 `authProvider` 문제를 Open issue로 갱신
- 테스트
  - `SocialAccountIntegrationTest`: 카카오 가입 → 구글 연결 → 카카오 해제 → 카카오 재가입 201, 새 uuid로 카카오 로그인, 기존 uuid로 구글 로그인(AT-001). 헬퍼를 provider 인자형(`signUp`, `link`, `login`)으로 일반화
  - `UserAnonymizationDockerTest`: "익명화가 레거시 UNIQUE를 풀어 줌" 케이스를 "같은 external_id 두 행 저장"으로 교체(AT-002)
  - `UserServiceTest`: 동시 가입 identity 위반 케이스의 제약 이름을 남는 매핑(`uk_social_account_provider_external`)으로 교체(AT-003)
  - `UserWithdrawalLifecycleTest`: 익명화 케이스 이름에서 "레거시 external_id를 풀어 주며" 표현 수정
- 테스트 수(base와 비교, 없으면 0): 추가 1, 고침 3, 합침 0, 삭제 0

## 재현

- 수정 전 코드에서 AT-001 실패 확인: 재가입이 `PUBLIC.UK_USER_EXTERNAL_ID_INDEX_2` 위반. H2는 제약 이름 형식이 MySQL과 달라 매핑되지 않고 500, MySQL에서는 이슈대로 409
- AT-002의 수정 전 실패는 실행으로 확인하지 못함(로컬 Docker 데몬 꺼짐). V1의 `external_id UNIQUE` 로 두 번째 INSERT가 거절된다는 추론. 수정 후 통과는 PR CI의 `dockerTest` 로 확인

## 비평 결정

- S 크기라 비평 생략. 변경이 제약 1개 DROP과 그 매핑 정리로 좁고, 방향은 사람이 선택지 3개 비교 후 결정함

## 구현 후 검증

- S 크기라 생략

## gate 근거

- `agent-pipeline gate` 실행 ID `20261203T124704Z-85fdba0f`, 2026-12-03T12:47:04Z 시작, 235.2초, 커밋 `d27a1f3f`, `./gradlew test build` exit 0, 재사용 아님
- base 이동(#317 병합) 후 재실행: 실행 ID `20261203T130158Z-bc5c4b3f`, 2026-12-03T13:01:58Z 시작, 145.7초, 커밋 `5faa5590`(base `be33f74c` 병합), exit 0, 재사용 아님
- base 재이동(#320 병합, 충돌 없음) 후 재실행: 실행 ID `20261203T131426Z-f2565f6e`, 2026-12-03T13:14:26Z 시작, 129.5초, 커밋 `d919e137`(base `843c2c6b` 병합), exit 0, 재사용 아님
- base 세 번째 이동(#318 병합, 채팅 테스트만, 충돌 없음) 후 재실행: 실행 ID `20261203T132730Z-0341f55d`, 2026-12-03T13:27:30Z 시작, 340.8초, 커밋 `3bcf1bde`(base `967d2080` 병합), exit 0, 재사용 아님
- `./gradlew dockerTest` 는 로컬 Docker 데몬이 꺼져 있어 실행 못 함. PR CI(`./gradlew build dockerTest`) success로 AT-002, AT-003 확인: run `47109793677`(커밋 `d099ebdf`), run `47111974463`(커밋 `937aa61a`), run `47114040540`(커밋 `ed02d59a`, base `843c2c6b` 병합 후). 최종 커밋 CI는 머지 조건

## 핵심 결정과 기각한 대안

- 채택 B: `uk_user_external_id` 만 DROP, 컬럼 유지(사람 결정 "B로 진행해")
  - 근거: 죽은 컬럼의 살아 있는 제약이라는 근본 원인을 제거, 기존 피해자 자동 복구, 후속 태스크 `20261203-auth-session-cookie` 와 같은 `SocialAccountService` 를 건드리지 않음
  - 감수: 인덱스가 사라진 뒤 같은 값이 생기면 정리 없이 다시 걸 수 없음(다시 걸 이유도 없음, 규칙 문서에 금지로 기록)
- 기각 A: unlink 때 레거시 값을 남은 계정 값으로 교체. 스키마 불변이고 프로필 `authProvider` 도 맞춰지는 장점이 있으나, 기존 피해자 보정 migration이 따로 필요하고 레거시 제약이 남아 같은 처리를 경로마다 반복해야 함
- 기각 C: 레거시 컬럼 전체 contract. 앱 응답 필드 이전과 이전 이미지 롤백 불가가 따라와 M 크기, 별도 태스크로

## 남은 후속 작업

- 운영 반영: 다음 배포 때 Flyway가 V53 적용(인덱스 DROP, 메타데이터 수준). 배포는 사람
- 해제한 provider가 프로필 응답 `BasicUserResponse.authProvider` 에 계속 보임: V37 contract 나머지(컬럼 DROP과 응답 필드 이전)와 함께 처리할 별도 태스크 후보
- 다른 태스크가 먼저 V53을 병합하면 base 병합 때 번호 조정 필요
