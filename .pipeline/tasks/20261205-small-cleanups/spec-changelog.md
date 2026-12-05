# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-05 | REQ-003 | 프로필 검사 대상을 내 프로필 1개에서 basic-info, advanced-info 포함 3개로 | 두 검사도 가짜 계정의 선호도를 읽어(`UserService.getPublicUserProfile`) 같은 이유로 404를 받아 주고 있었음. 같은 종류를 한 번에 정리 | Claude |
