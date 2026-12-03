# Spec

## 요구사항

### REQ-001 해제한 가입 계정으로 새 가입

- 요구사항: 가입 때 쓴 소셜 계정을 해제한 뒤 같은 계정으로 새 가입이 됨 (intent 성공 기준 1)
- 수용 기준: 카카오 K로 가입 → 구글 G 연결 → K 해제(204) → K로 `POST /auth/registration` 201, 응답 uuid가 기존 사용자와 다름 → K 로그인 200이 새 uuid → G 로그인 200이 기존 uuid
- 수용 테스트 ID: AT-001
- 테스트: 새 테스트. `SocialAccountIntegrationTest` 에 `when` 블록 추가. 기존 테스트는 모두 구글로 가입하고 가입 계정이 아닌 카카오를 해제하므로 레거시 컬럼에 값이 남지 않아 결함을 재현하지 못함. 카카오 가입, 구글 연결, 구글 로그인 헬퍼를 같은 파일에 추가(기존 `signUpWithGoogle` 를 provider 인자를 받는 형태로 일반화). 수정 전 코드에서 409로 실패하는지 확인

### REQ-002 레거시 UNIQUE 제거

- 요구사항: Flyway 적용 후 `user` 에 `uk_user_external_id` 가 없고 같은 `external_id` 의 행 두 개를 저장할 수 있음. 컬럼과 NOT NULL은 유지 (intent 성공 기준 2)
- 수용 기준: 실제 MySQL에서 같은 `external_id` 로 `user` 행 두 개 INSERT 성공, `COUNT(*) = 2`
- 수용 테스트 ID: AT-002
- 테스트: 기존 `UserAnonymizationDockerTest` 의 "익명화된 유저의 원래 external_id로" 케이스를 고침. 이 케이스가 지키던 동작(익명화가 레거시 UNIQUE를 풀어 줌)은 UNIQUE가 사라지면서 의미가 없어지므로, 익명화 없이 같은 `external_id` 두 행이 저장되는지 확인하는 케이스로 바꿈. 클래스 KDoc의 `external_id UNIQUE` 문구도 제거. 수정 전 스키마에서는 두 번째 INSERT가 UNIQUE 위반으로 실패

### REQ-003 신원 중복은 계속 409

- 요구사항: `(provider, external_id)` 중복 가입과 동시 가입 경합은 `uk_social_account_provider_external` 로 계속 409 (intent 성공 기준 3)
- 수용 기준: 동시 가입 경합에서 진 쪽이 `UserAlreadyExistsException`(409) 또는 재시도 로그인, 500 없음
- 수용 테스트 ID: AT-003
- 테스트: 기존 `UserUniqueRaceDockerTest` 그대로(KDoc의 external_id 언급만 정리). 단위 수준은 기존 `UserServiceTest` "동시 가입에 져서 같은 소셜 계정의 unique 위반이 나면"을 고침: 위반 제약 이름을 `user.uk_user_external_id` 에서 `user_social_account.uk_social_account_provider_external` 로 바꿈(지워지는 매핑 대신 남는 매핑을 검증)

### REQ-004 빌드와 전체 테스트

- 수용 기준: `agent-pipeline gate` 통과 (`./gradlew build` 의 detekt, Konsist, test 포함) 및 `./gradlew dockerTest` 통과
- 수용 테스트 ID: AT-004
- 테스트: 기존 전체 스위트 그대로

## 변경 파일

- `src/main/resources/db/migration/V53__drop_user_external_id_unique.sql` (새 파일): `ALTER TABLE user DROP INDEX uk_user_external_id;`
- `user/User.kt`: `@Table` 의 `EXTERNAL_ID` `UniqueConstraint` 제거, 주석 갱신
- `user/UserUniqueConstraints.kt`: `EXTERNAL_ID` 상수 제거
- `user/UserService.kt`: `IDENTITY_CONSTRAINTS` 를 `SOCIAL_IDENTITY` 단일로 정리
- `.claude/rules/user.md`: 레거시 컬럼 설명(UNIQUE 없음)과 Open issue(contract 남은 범위, 프로필 `authProvider` 문제) 갱신
- 테스트: 위 AT별 기재

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음

### DB 스키마

- `user.uk_user_external_id` DROP. `user.external_id VARCHAR(100) NOT NULL` 과 `user.auth_provider` 는 그대로, 가입 때 계속 기록
- 신원 유일성은 `user_social_account.uk_social_account_provider_external (provider, external_id)` 만 담당

## 마일스톤

1. 수정 전 코드에서 AT-001, AT-002 실패 확인(재현)
2. migration, 엔티티, 매핑 정리
3. 테스트 고침과 추가, rules 문서 갱신
4. base 병합 후 `agent-pipeline gate`, `./gradlew dockerTest`

## 위험

- Flyway 버전 충돌: 다른 태스크가 먼저 V53을 병합하면 base 병합 때 번호를 올림
- 비평(S 선택)은 생략: 변경이 제약 1개 DROP과 그 매핑 정리로 좁고, 방향은 사람이 선택지 비교 후 결정함
