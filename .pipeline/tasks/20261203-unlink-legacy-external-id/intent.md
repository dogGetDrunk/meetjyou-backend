# Intent

> 메인 설계 에이전트가 사람과 대화로 작성. 작성을 마치면 첫 줄의 template 표시 삭제.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 소셜 계정을 2개 이상 연결한 사용자가 가입 때 쓴 계정(예: 카카오 K)을 해제하면, K로 로그인은 404, K로 가입은 409가 끝없이 반복되어 그 소셜 계정을 영구히 쓸 수 없음 (#302)
- 해제(`SocialAccountService.unlink`)는 `user_social_account` 행만 지우고, 가입 때 레거시 `user.external_id` 에 쓴 subject는 그대로 남음. 이 컬럼의 전역 UNIQUE(`uk_user_external_id`)가 같은 subject의 새 가입 INSERT를 막음
- 이 수정 전에 이미 해제한 운영 사용자도 같은 상태로 갇혀 있음

## 근본 원인과 구조적 선택지

- 근본 원인: V37 expand 이후 신원 판별은 `user_social_account` 만 보는데(`.claude/rules/user.md`), 더 이상 신원에 쓰이지 않는 레거시 `user.external_id` 에 전역 UNIQUE가 살아 있음. 죽은 컬럼의 살아 있는 제약이 신원 테이블과 어긋날 때마다 가입을 막음
- 선택지 (사람에게 제시)
  - A. unlink 때 레거시 값을 남은 계정 값으로 교체: 스키마 불변, 프로필 `authProvider` 도 맞춰짐. 기존 피해자는 별도 데이터 보정 필요, 레거시 제약은 남아 경로마다 같은 처리를 반복해야 함, 후속 태스크(`20261203-auth-session-cookie`)와 같은 `SocialAccountService` 수정
  - B. `uk_user_external_id` 만 DROP, 컬럼은 유지(expand 상태 유지): migration 하나로 기존 피해자까지 해결, `SocialAccountService` 안 건드림. 인덱스를 지운 뒤 중복 값이 생기면 정리 없이는 다시 걸 수 없음
  - C. 레거시 컬럼 전체 contract(DROP + `BasicUserResponse.authProvider` 이전): 앱 응답 필드 이전과 이전 이미지 롤백 불가가 따라와 M 크기
- 사람이 고른 방향: B ("B로 진행해", 2026-12-03)

## 의도

- 레거시 `user.external_id` 의 UNIQUE 제약을 없애 신원 판별을 `user_social_account` 의 제약(`uk_social_account_provider_external`)만으로 하게 하고, 해제한 소셜 계정으로 새 가입이 가능하게 함

## 포함 범위

- Flyway migration 추가: `user` 테이블의 `uk_user_external_id` 인덱스 DROP (`external_id` 컬럼과 NOT NULL은 유지, 가입 때 계속 기록)
- `User` 엔티티 `@Table` 의 해당 `UniqueConstraint` 제거(H2 테스트 스키마도 같은 상태가 되도록)
- `UserUniqueConstraints.EXTERNAL_ID` 와 이를 쓰는 409 매핑(`UserService.IDENTITY_CONSTRAINTS`) 정리, 관련 테스트 정리
- 시나리오 테스트: 카카오 K 가입 → 구글 연결 → K 해제 → K로 새 가입 성공
- `.claude/rules/user.md` 의 레거시 컬럼 설명과 Open issue 문장 갱신

## 제외 범위

- 레거시 컬럼 DROP과 `BasicUserResponse.authProvider` 이전(V37 contract 단계, 선택지 C): 별도 태스크
- 해제한 provider가 프로필 응답 `authProvider` 에 계속 보이는 문제: 재가입 문제와 별개, 후속으로 기록
- `SocialAccountService.unlink` 로직 변경
- 운영 DB에 migration 직접 실행(배포 시 Flyway가 적용, 배포는 사람)
- 탈퇴 정리의 `anonymizedExternalId` 제거(인덱스가 없어도 무해, 이번 범위 밖)

## 성공 기준

1. K로 가입 → G 연결 → K 해제 후 K로 새 가입(`POST /registration`)이 201로 성공해 기존 사용자와 다른 새 사용자가 생기고, 이후 K 로그인은 그 새 사용자로 됨. 기존 사용자는 G로 계속 로그인됨
2. MySQL 스키마(Flyway 적용 후)에 `uk_user_external_id` 가 없고, 같은 `external_id` 를 가진 `user` 행 두 개를 넣을 수 있음 (dockerTest)
3. `(provider, external_id)` 중복 가입과 동시 가입 경합은 여전히 409로 거절됨(`uk_social_account_provider_external`, 기존 `UserUniqueRaceDockerTest` 통과)
4. `./gradlew build` (detekt, Konsist 포함), `./gradlew test`, `./gradlew dockerTest` 전체 통과

## 요청 원문과 다른 점

- 이슈의 수정 방향 1안("해제 대상이 `user.authProvider`/`externalId` 와 같으면 남은 계정 값이나 익명화 마커로 교체")을 택하지 않고, 이슈가 "근본"으로 적은 레거시 제약 쪽을 부분 contract(UNIQUE만 DROP)로 처리. 사람 결정 B
- 컬럼 전체 contract는 하지 않음(제외 범위)

## 작업 크기

S — migration 하나와 엔티티 제약, 409 매핑 정리, 시나리오 테스트로 끝나는 버그 수정

## 출처

- 노션 태스크: https://app.notion.com/p/42156d9a97d9819e8c17cc1df45eb297
- GitHub 이슈: dogGetDrunk/meetjyou-backend#302
