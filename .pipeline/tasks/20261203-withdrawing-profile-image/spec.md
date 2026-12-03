# Spec

## 요구사항

### REQ-001 원본 주소는 표시 규칙상 사진이 있는 회원에게만

- 요구사항: `POST /users/{userUuid}/img/profile/original/par/download` 는 `UserDisplay.of(user).hasProfileImage == true` 일 때만 PAR 발급, 아니면 404 `PROFILE_IMAGE_NOT_FOUND`
- 수용 기준
  - NORMAL + `hasProfileImage=true` → 200 + 원본 오브젝트 PAR
  - DELETED(사진 플래그 true 그대로), PURGED, 없는 UUID, NORMAL + `hasProfileImage=false` → 404 `PROFILE_IMAGE_NOT_FOUND`, OCI 호출 0회
- 수용 테스트 ID: AT-001
- 테스트
  - 새 `UserProfileImageServiceTest`: 새 클래스의 판단 규칙(동등 분할: 4가지 차단 분류 + 허용 1)을 검증할 기존 테스트 없음. `UserImgServiceTest` 는 오브젝트 키 생성 층이라 바뀌지 않음(그대로)
  - `ImageParConnectionIntegrationTest` 고침: 프로필 원본 허용(커넥션 미점유)과 탈퇴 신청 회원 404 + OCI 호출 없음 사례 추가

### REQ-002 썸네일은 같은 길이와 순서, 차단 자리는 null

- 요구사항: `POST /users/img/profile/thumbnail/par/download` 응답 `List<ParResponse?>`, 요청 UUID 순서 그대로, REQ-001 규칙상 사진 없는 회원 자리는 `null`
- 수용 기준
  - [허용, DELETED, PURGED, 사진 없음, 없는 UUID] 요청 → [PAR, null, null, null, null], OCI 호출은 허용 회원 썸네일 1회
  - 회원 조회는 `findAllByUuidIn` 1회(단건 조회 없음), UUID 개수와 무관
- 수용 테스트 ID: AT-002
- 테스트: `UserProfileImageServiceTest`(새, 위와 같은 이유), `ImageParConnectionIntegrationTest` 고침(허용과 차단 섞인 일괄 요청: 응답 위치별 null, OCI 호출 대상, 커넥션 미점유)

### REQ-003 DB 작업은 읽기 전용 트랜잭션 안, OCI 호출은 그 밖

- 요구사항: `PartyImageDownloadService` 와 같은 `TransactionTemplate`(read-only) 패턴. 트랜잭션은 엔티티가 아닌 판단 결과(Boolean, UUID 집합)만 반환
- 수용 기준: OCI 호출 시점 트랜잭션 없음, 활성 커넥션 0(통합), 단위에서는 read-only 트랜잭션 commit 뒤 OCI 호출 순서
- 수용 테스트 ID: AT-003
- 테스트: `ImageParConnectionIntegrationTest` 의 `assertOciCalls`(고침, REQ-001/002 사례에 포함), `UserProfileImageServiceTest` 의 `verifyOrder`

### REQ-004 오류 코드와 문서

- 요구사항: `ErrorCode.PROFILE_IMAGE_NOT_FOUND(404, "Profile image not found")`, `ProfileImageNotFoundException`(notFound 패키지), Swagger 설명 갱신, `.claude/rules/user.md` 의 open follow-up 문장을 새 동작으로 교체
- 수용 기준: `ErrorCodeStatusTest` 표에 새 코드 404, 업로드와 삭제 위임은 `UserProfileImageServiceTest` 에서 현재 회원 UUID와 순서(오브젝트 삭제 → 플래그 해제) 확인, 삭제 통합은 `ImageParConnectionIntegrationTest` 기존 사례 그대로
- 수용 테스트 ID: AT-004
- 테스트: `ErrorCodeStatusTest` 고침(표에 한 줄)

## 확정 인터페이스

### API 시그니처·DTO

- `UserProfileImageService`(user 패키지, `@Transactional` 없음): 컨트롤러의 프로필 이미지 경로 4개의 단일 진입점
  - `fun resolveOriginal(userUuid: UUID): ParResponse` — 차단 시 `ProfileImageNotFoundException`
  - `fun resolveThumbnails(userUuids: List<UUID>): List<ParResponse?>` — 요청과 같은 길이와 순서
  - `fun createUploadPars(): List<ParResponse>`, `fun delete()` — 기존 컨트롤러 로직 그대로 옮김(동작 변경 없음)
- `UserProfileImageRepository : Repository<User, Long>` 의 `findAllByUuidIn(uuids: Collection<UUID>): List<User>` (원본도 같은 조회를 한 건으로 사용)
- `OracleObjectStorageController` 는 `UserImgService`, `UserService`, `CurrentUserProvider` 대신 `UserProfileImageService` 하나를 받음, 썸네일 반환 타입 `ResponseEntity<List<ParResponse?>>`
- `UserImgService` 는 그대로(오브젝트 키와 OCI 호출 층)

### DB 스키마

- 변경 없음

## 마일스톤

1. 오류 코드, 예외, 레포지토리 메서드
2. `UserImageDownloadService` + 단위 테스트
3. 컨트롤러 연결, 통합 테스트, 규칙 문서
