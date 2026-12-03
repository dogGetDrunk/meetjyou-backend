# 노션 작업 249: 소셜 계정 연결 해제 후 같은 계정으로 재가입 불가 (#302)

사용자 요청(2026-12-03): "새로 확인한 것들 중에 수정이 필요한 사안은 보드 태스크로 만들어줘. 50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자. 병렬 작업 준비해줘" — 노션 스프린트 보드의 아래 작업을 병렬 레인으로 진행
- 노션: https://app.notion.com/p/42156d9a97d9819e8c17cc1df45eb297
- 이슈: https://github.com/dogGetDrunk/meetjyou-backend/issues/302

## 노션 작업 내용
- 카카오로 가입 → 구글 연결 → 카카오 해제 후 카카오 로그인은 404, 카카오 가입은 409가 끝없이 반복
- 원인: SocialAccountService.unlink는 user_social_account 행만 지우고 user.external_id(UNIQUE uk_user_external_id)는 그대로 남음
- 수정 방향(이슈): 해제 대상이 user.authProvider/externalId와 같으면 남은 계정 값이나 익명화 마커로 교체. 근본은 V37 expand 이후 레거시 컬럼 contract 여부 판단
- 소셜 계정 2개 이상 연결한 사람만 해당, 앱 수정 필요 없음

## Agreed before launch
- 레인 2의 첫 작업. 후속: 20261203-auth-session-cookie(둘 다 SocialAccountService를 건드림)
