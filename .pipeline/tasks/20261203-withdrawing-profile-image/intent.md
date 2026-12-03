# Intent

> 메인 설계 에이전트가 사람과 대화로 작성.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 12/2 결정으로 탈퇴 신청(DELETED, 유예 30일)부터 화면에는 `(탈퇴한 사용자)` 와 기본 사진만 보임(`UserDisplay.of`)
- 그러나 프로필 사진 주소 발급 API 2개는 회원 상태를 보지 않음 → UUID만 알면 완전 탈퇴(purge) 전까지 실제 사진을 받을 수 있음
  - 원본: `POST /users/{userUuid}/img/profile/original/par/download`
  - 썸네일 여러 장: `POST /users/img/profile/thumbnail/par/download` (로그인한 누구나 UUID 최대 50개)
- UUID는 게시글 작성자, 채팅 참여자 등 응답에 그대로 실려 나가 얻기 쉬움

## 근본 원인과 구조적 선택지

- 근본 원인: 사진 주소 발급(`UserImgService`)이 회원을 조회하지 않고 UUID로 오브젝트 키만 만들어 PAR 발급 → 사진 표시 규칙(`UserDisplay.of(user).hasProfileImage`)을 다운로드 경로가 거치지 않는 구조
- 방향(S): 파티 선례 `PartyImageDownloadService` 와 같은 모양으로, 읽기 전용 트랜잭션에서 회원을 일괄 조회해 표시 규칙으로 판단한 뒤 그 바깥에서 OCI 호출(open-in-view 제외 경로라 OCI 호출 중 커넥션 미점유 유지)

## 의도

- 사진 다운로드 주소 발급이 화면 표시 규칙 하나를 따르게 함: `UserDisplay.of(user).hasProfileImage == true` 인 회원에게만 PAR 발급
- 결과적으로 탈퇴 신청 이후 회원(DELETED, PURGED), 없는 UUID, 사진 없는 정상 회원(`hasProfileImage=false`)은 주소를 받지 못함

## 포함 범위

- 원본 주소 발급: 위 조건이 아니면 404 하나로 통일(새 `ErrorCode` `PROFILE_IMAGE_NOT_FOUND`, 404). 탈퇴, 없는 UUID, 사진 없음을 구분하지 않음
- 썸네일 여러 장 주소 발급: 요청과 같은 길이와 순서의 목록, 조건이 아닌 회원 자리는 `null` (응답 타입 `List<ParResponse?>`, 파티 썸네일과 동일)
- 회원 조회는 N+1 없이 일괄(`findAllByUuidIn` 류), DB 작업은 읽기 전용 트랜잭션 안에서 끝내고 OCI 호출은 트랜잭션과 커넥션 없이
- Swagger 설명에 404와 `null` 동작 명시, `ErrorCodeStatusTest` 표에 새 코드 추가
- `.claude/rules/user.md` 의 "profile image download PARs don't check status ... (open follow-up)" 문장을 새 동작으로 갱신
- 단위 테스트와 통합 테스트(`ImageParConnectionIntegrationTest` 의 커넥션 미점유 검증 포함)

## 제외 범위

- 탈퇴 전에 이미 발급된 PAR 회수: 만료(`OCI_PAR_EXPIRATION_MINUTES`)까지 유효하게 둠
- 업로드 PAR, 삭제 API, 모집글과 파티 이미지 API
- 프론트엔드 수정 및 확인(404와 `null` 을 기본 이미지로 표시하는지는 사람이 확인)

## 성공 기준

- DELETED, PURGED 회원, 없는 UUID, `hasProfileImage=false` 인 정상 회원의 원본 요청 → 404 `PROFILE_IMAGE_NOT_FOUND`, OCI PAR 발급 호출 없음
- `hasProfileImage=true` 인 정상 회원의 원본 요청 → 지금처럼 PAR 응답
- 썸네일 요청에 위 회원이 섞여 있으면 → 같은 길이와 순서, 해당 자리만 `null`, 그 회원들에 대한 OCI 호출 없음
- 회원 조회 쿼리 수가 요청 UUID 개수와 무관(일괄 조회)
- 두 경로 모두 OCI 호출 시점에 트랜잭션 없음, 활성 커넥션 0
- `./gradlew test` 와 `agent-pipeline gate` 통과

## 요청 원문과 다른 점

- 응답 방식 결정(요청에 "결정 필요"로 남아 있던 항목): 원본은 404(오류 응답), 썸네일은 노션 예시안 "그 회원만 빼고"가 아니라 그 자리 `null`. 근거: `ParResponse` 에 uuid가 없어 클라이언트가 순서로 매칭하므로 빼면 매칭이 깨짐
- 차단 대상 확대: 탈퇴 신청 회원에 더해 없는 UUID와 사진 없는 정상 회원도 주소를 받지 않음(사람 결정: 표시 규칙과 동일 기준)
- 프론트 기본 이미지 표시 확인은 이 태스크가 하지 않고 사람 확인 항목으로 넘김

## 작업 크기

S — API 2개의 발급 조건 추가, 파티 선례를 따르는 작은 변경

## 출처

- 노션 태스크: https://app.notion.com/p/42b56d9a97d9819f8141e35bccc358b3
- GitHub 이슈: 없음
