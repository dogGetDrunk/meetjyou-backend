# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | REQ-001~004 | `UserImageDownloadService` → `UserProfileImageService` 로 바꾸고 프로필 업로드와 삭제도 이 서비스로 옮김, 일괄 조회는 별도 `UserProfileImageRepository` | detekt 실패: 컨트롤러 생성자 8개(기준 7, baseline 항목은 옛 시그니처만 매칭), `UserRepository` 함수 11개(기준 11). baseline 추가 금지 규칙. 기각 대안: `UserImgService` 안에서 판단(우회 경로가 사라지는 장점, 그러나 image→user 패키지 순환과 OCI 층에 도메인 판단), 컨트롤러 분리(경로 4개 이동으로 변경 범위 더 큼) | Claude |
