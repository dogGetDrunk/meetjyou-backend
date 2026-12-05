# Spec

## 요구사항

### REQ-001

- 요구사항: 모집글 이미지 업로드 PAR 발급(`POST /posts/{postUuid}/img/par/upload`)과 이미지 삭제(`DELETE /posts/{postUuid}/img`)가 공유하는 `PostService.assertCurrentUserIsPostHost` 가 현재 파티장 확인(`validateCurrentHost`) 뒤 `post.party.requireNotCompleted()` 를 부름. 행 잠금 없음(`PartyService.assertCurrentUserIsHost` 와 같은 수준)
- 수용 기준:
  - AT-001: 완료된 파티의 현재 파티장 → 두 경로 모두 409 `PARTY_COMPLETED`, OCI 호출 0건 (intent 성공 기준 1, 2)
  - AT-002: 완료된 파티에서 파티와 무관한 사용자 → 두 경로 모두 403, OCI 호출 0건 (성공 기준 3)
  - AT-003: 완료되지 않은 파티의 기존 동작 그대로 (성공 기준 4)
- 수용 테스트 ID: AT-001, AT-002, AT-003
- 테스트:
  - AT-001, AT-002: 새 테스트 `ImageParConnectionIntegrationTest` 의 `given("G1 완료된 파티의 모집글 이미지 쓰기")`. 기존 테스트는 모두 진행 중인 파티만 다뤄 완료 상태를 확인할 수 없음. 두 경로를 HTTP로 실제 호출하고 OCI 호출 기록으로 미호출을 확인. 수정 전 코드에서 AT-001이 실패(200/204)하는 것을 확인
  - AT-003: 기존 테스트 그대로 — 같은 파일의 "업로드 PAR 모집글", "AT-004-3 작성자와 현재 파티장이 다를 때", "이미지 삭제" 케이스

### REQ-002

- 요구사항: `.claude/rules/post-plan.md` 의 "Posts of a COMPLETED party are read-only" 줄에 이미지 업로드 PAR과 삭제도 거부되며 잠금 없이 검사한다는 내용 추가 (성공 기준 5)
- 수용 테스트 ID: 없음(문서)

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음. 두 경로에 409 `PARTY_COMPLETED` 응답이 추가됨(기존 오류 코드)

### DB 스키마

- 변경 없음

## 마일스톤

- 구현과 테스트 한 커밋, 게이트, PR
