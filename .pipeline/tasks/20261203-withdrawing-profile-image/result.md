# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 프로필 사진 주소(PAR) 발급이 화면 표시 규칙(`UserDisplay.of(user).hasProfileImage`)을 따르게 함 → 탈퇴 신청(유예 30일) 회원의 실제 사진을 UUID만으로 받던 경로 차단
- 원본: 탈퇴 신청 이후, 없는 UUID, 사진 없는 회원 → 구분 없는 404 `PROFILE_IMAGE_NOT_FOUND`
- 썸네일 여러 장: 요청 순서 유지, 해당 자리 `null`

## 변경 내용

- `UserProfileImageService`(새): 프로필 이미지 경로 4개(업로드, 원본, 썸네일, 삭제)의 단일 진입점. 다운로드는 읽기 전용 트랜잭션에서 일괄 조회해 판단한 뒤 트랜잭션 밖에서 OCI 호출(파티 `PartyImageDownloadService` 와 같은 패턴), 업로드와 삭제는 기존 동작 그대로 위임
- `UserProfileImageRepository`(새): `findAllByUuidIn` 일괄 조회, 원본도 같은 조회 사용
- `ErrorCode.PROFILE_IMAGE_NOT_FOUND`(404), `ProfileImageNotFoundException`
- `OracleObjectStorageController`: 의존성 8개 → 6개, 썸네일 반환 타입 `List<ParResponse?>`, Swagger 설명 갱신
- `.claude/rules/user.md`: "download PARs don't check status (open follow-up)" 문장을 새 동작으로 교체
- 테스트 수(base와 비교, 없으면 0): 추가 12, 고침 2, 합침 0, 삭제 0
  - 추가: `UserProfileImageServiceTest` 9(원본 허용 1, 차단 4, 업로드 1, 삭제 1, 썸네일 섞임 1, 중복 UUID 1), `ImageParConnectionIntegrationTest` 3(원본 허용, 원본 탈퇴 신청 404, 썸네일 섞임)
  - 고침: `ErrorCodeStatusTest` 2(공유 표에 새 코드 한 줄)

## 비평 결정

- S 태스크라 비평 생략(선택 사항)

## 구현 후 검증

- S 태스크라 생략(선택 사항)

## gate 근거

- 최종 gate: run `20261203T125700Z-93bcbb94`, 2026-12-03T12:57:00Z 시작, 132.1초, 커밋 `989e42fc71145249fd66d535ac54a505aa06da87`(base `be33f74` 병합 후), `./gradlew test build` 통과, exit 0
- 앞선 실행: 샌드박스가 `~/.gradle` 잠금 파일을 막아 시작 실패 1회, detekt 실패 1회(아래 결정으로 해소), 테스트 통과 후 base 이동으로 base 검사 실패 1회

## 핵심 결정과 기각한 대안

- 판단 기준 = `UserDisplay.of(user).hasProfileImage`(사람 결정): 표시와 다운로드가 한 규칙. 기각: 탈퇴 회원만 차단(사진 없는 정상 회원에게 없는 객체의 PAR을 계속 발급, 규칙이 둘로 갈림)
- 원본 404 하나로 통일(사람 결정): 탈퇴, 없음, 사진 없음을 구분하지 않아 이 API로 탈퇴 여부가 드러나지 않음. 기각: 파티 선례의 204(사람이 404 선택)
- 썸네일은 그 자리 `null`: `ParResponse` 에 uuid가 없어 클라이언트가 순서로 매칭. 기각: 노션 예시 "그 회원만 빼기"(매칭이 깨지거나 uuid 필드 추가로 계약 변경이 커짐)
- 컨트롤러 진입점을 `UserProfileImageService` 하나로 모음: detekt `LongParameterList`(8 > 7, baseline은 옛 시그니처만 매칭)와 `UserRepository` `TooManyFunctions`(11) 해소, baseline 추가 금지 규칙 준수. 기각: `UserImgService` 안에서 판단(우회 경로가 없어지는 장점, 그러나 image↔user 패키지 순환과 OCI 층에 도메인 판단), 사용자 이미지 컨트롤러 분리(경로 4개 이동으로 변경 범위 더 큼)

## 남은 후속 작업

- 사람 확인: 앱이 프로필 원본 404와 썸네일 `null` 을 기본 이미지로 표시하는지(프론트 공유 필요, 썸네일 응답 원소가 nullable로 바뀜)
- 탈퇴 전에 이미 발급된 PAR은 만료(`OCI_PAR_EXPIRATION_MINUTES`)까지 유효(intent 제외 범위)
