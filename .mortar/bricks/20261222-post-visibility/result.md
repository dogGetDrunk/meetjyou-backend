# 결과

## 결과 요약

- 모집글을 공개와 비공개로 나누고, 진행 상태(모집 중, 모집 마감, 완료)를 한 칸으로 합침
- 비공개 모집글은 라운지 목록과 검색, 다른 사람이 보는 호스트의 모집글 목록에서만 빠짐. 접근을 막는 기능은 아니라서 주소를 아는 사용자는 상세를 볼 수 있음
- 계획서를 공개한 모집글은 비멤버도 공지를 볼 수 있음
- 지금 앱이 쓰는 요청, 주소, 응답 칸과 값은 그대로. 유일한 예외는 위 공지 읽기(403 → 200)
- 머지하면 운영에 배포되고 DB 칸이 삭제됨. 배포 뒤에는 이전 이미지로 되돌릴 수 없음(intent에서 승인된 위험)

## 변경 내용

- 모집글 작성과 수정 요청에 `isPublic` 추가. 안 보내면 작성은 공개, 수정은 그대로 둠
- 비공개와 계획서 공개를 함께 요청하면 400. 비공개로 바꾸면 계획서도 비공개가 되고, 다시 공개해도 계획서는 비공개로 남음
- 모집글 상세, 목록, 작성, 수정 응답과 내 동행 목록에 `isPublic` 과 세 값을 담는 `status` 추가. 옛 `postStatus`, `recruitmentStatus`, `progressStatus` 는 완료된 동행도 예전 값으로 나감
- 모집글 상태 변경 요청으로도 완료 가능. 대기 신청 거절과 알림은 기존 완료 요청과 같은 코드이고, 다시 보내도 알림이 또 나가지 않음
- DB 변경 V65: 완료 여부 칸을 상태 칸으로 합치고 삭제, 공개 여부 칸과 라운지 조회용 인덱스 추가
- 옛 상태 이름으로 정렬할 때 같은 값의 순서가 페이지마다 달라 글이 빠지거나 겹치던 기존 문제 수정
- 규칙 문서 `.claude/rules/party.md` , `.claude/rules/post-plan.md` 갱신(사람이 `mortar lock-write` 로 적용)
- 테스트 수(base와 비교): 추가 3, 고침 12, 합침 0, 삭제 0 (구현자 테스트. 고침 12 = 단위와 통합 5, dockerTest 7)
- 잠긴 수용 테스트: `src/test` 671개(이번에 추가된 `acceptance/visibility` 178개 포함)와 dockerTest. 이번에 추가된 dockerTest 파일은 2개
- 구현 시작 뒤 바뀐 수용 테스트
  - 2라운드(이의 X-1, X-2): `CompanionListAcceptanceTest` 는 생성자 인자 수가 코드 검사 한도를 넘어 묶음, `PrivatePostReachAcceptanceTest` 는 응답이 안쪽 값으로 풀려 비교되던 오류 수정. 검사 내용은 그대로
  - 3라운드(main 병합 뒤 재실행): `ExplicitPlanChoiceAcceptanceTest` , `HandedOverPostAcceptanceTest` , `StatusSortPagingAcceptanceTest` 추가

## 비평 결정

- 3건(C-r1-01, C-r1-02, C-r1-03) 모두 수용: 영향받는 기존 테스트 목록, 상태를 읽는 곳 전체의 규칙, 목록 정렬의 방향을 계획에 추가

## 구현 후 검증

- 1라운드(커밋 21793b9): 1건, 수용. 라운지를 상태로 내림차순 정렬하면 같은 상태의 글이 오래된 순으로 뒤집힘(V-r1-01). 재현 테스트를 먼저 실패시킨 뒤 수정
- 2라운드(커밋 b484568): 위 항목 종결, No defects found.
- 실행 실패와 재시도: 검증 0회. 테스터 3회(실행 중 규칙 문서가 바뀜 1, 이의 표의 경로 표기 오류 1, 종료 코드 1로 끝났고 로그가 비어 원인 미확인 1)
- 비평, 테스터, 검증 모두 이 세션과 같은 회사의 모델이 맡음(엔진 선택)

## gate 근거

- `mortar gate` 종료 코드 0: 커밋 b484568, 시작 2026-12-22T18:11:28Z, 테스트 318.1초, 1997개 통과, 실패 0, 건너뜀 0
- 이 실행은 엔진 기록에 없음: 환경 변수 설정과 한 명령으로 묶어 샌드박스 안에서 돌아 기록 파일 쓰기가 거부됨(`this gate run could not be recorded`, 시도한 ID 20261222T181128Z-08a56898). 종료 코드에는 영향 없음
- 구현 전 빨간불: 1971개 중 88개 실패, 모두 이번 기능의 수용 테스트
- dockerTest(MySQL)는 이 환경에서 실행할 수 없어 컴파일만 확인. 실제 실행은 PR의 CI가 처음

## 핵심 결정과 기각한 대안

- 진행 상태는 DB까지 한 칸으로 합침. 두 칸을 두고 응답에서만 합치는 안은 두 값이 어긋날 수 있어 기각(사람 결정)
- 공지 읽기는 계획서 읽기와 같은 조건을 함께 씀. 따로 두면 한쪽만 바뀔 수 있음
- 비공개와 계획서 공개를 함께 보내면 조용히 비공개로 저장하지 않고 400(사람 결정)

- 에이전트 결정: 공개 여부는 모집글 작성과 수정 요청으로만 바꾸고 전용 주소는 만들지 않음. 계획서 공개 여부가 같은 방식이고 전용 주소를 요구한 사람이 없음
- 에이전트 결정: 새 칸 이름은 `isPublic` 과 `status`. 기존 `isInstant`, `isPlanPublic` 과 같은 방식이고 `postStatus` 는 지금 앱이 써서 뜻을 바꿀 수 없음
- 에이전트 결정: 관리자 동행 목록 응답은 바꾸지 않음. 이슈가 목록, 상세, 내 동행 목록만 요구함
- 에이전트 결정: 라운지 조회용 인덱스를 더하고 기존 인덱스는 남김. 관리자 목록이 기존 인덱스 순서를 씀
- 에이전트 결정: 진행 상태는 상태 변경 요청으로 바꾸고 수정 요청에는 넣지 않음. 지금 상태 변경 요청이 이미 따로 있음
- 에이전트 결정: 옛 상태 이름으로 정렬할 때만 마지막 기준으로 id를 마지막 정렬과 같은 방향으로 더함. 상태와 출발일이 같은 글의 순서가 페이지마다 달라 빠지거나 두 번 나오는 문제가 구현 전 코드에도 있었고(빨간불 실행에서 관리자 목록 3건 실패), 다른 정렬은 인덱스 순서를 쓰므로 그대로 둠

## 남은 후속 작업

- 앱에 전달: 글쓰기에서 `isPublic` 을 보내기, 진행 상태는 새 `status` 사용. 계획서를 공개한 모집글의 공지는 이제 비멤버에게도 보이므로, 공지 작성 화면에 이 점을 알리는 안내가 필요
- 앱 전환 뒤: `isPublic` 을 필수로 바꾸고 `postStatus` 등 옛 칸 정리
- 링크 초대가 생길 때: 비공개 모집글에 누가 신청할 수 있는지 결정
- 배포 확인: 이전 이미지로의 자동 롤백은 새 DB 구조에서 동작하지 않으므로, 배포 뒤 상태 확인이 필요
- 게이트 경고(기존 테스트 변경)와 이유
  - `PostUpdatePartyCompleteDeadlockDockerTest` , `PartyPostLostUpdateIntegrationTest` , `UpdatePostStatusServiceTest` : 완료된 글의 상태 값이 `COMPLETED` 로 바뀜
  - `PostListRowsExaminedDockerTest` : 비공개 글을 섞어 읽는 행 수 확인
  - `LegacyPartySortTest` : 정렬 필드 이름과 id 기준 추가
  - `PartyNoticeIntegrationTest` : 계획서를 공개한 글의 공지 읽기가 403에서 200으로 바뀜
  - `CompanionExitSeeder` : 완료된 동행을 만드는 순서 조정
  - `PostPartySyncIntegrationTest` : 정렬 재현 테스트 추가
- 게이트 경고(원문): `warning: the tests took 318.1s, 2.2 times the reference of 142.3s (the median of the first 5 passing runs of these gate commands); make them faster (for example, run them in parallel), or accept the new time by adding this to .mortar/project.yaml: gate_reference: seconds: 318.1, gate: [./gradlew, test, build]`
