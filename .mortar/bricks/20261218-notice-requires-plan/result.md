# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 파티 공지가 파티가 아니라 파티 계획서 사본에 딸리게 됨. 83주차 회의(12/7) 10번 결정 "공지는 계획서 안에서 보여 주므로 계획서가 없는 파티는 공지가 없음"을 서버 구조로 반영(이슈 #387)
- 계획서가 없는 파티는 공지 읽기와 쓰기가 모두 404. 계획서를 떼거나 바꾸면 공지도 함께 사라지고, 같은 계획서를 유지하거나 파티장이 위임되면 공지가 그대로 남음. 이 동작은 공지 전용 정리 코드 없이 저장 위치만으로 생김
- 엔드포인트는 `GET`/`PUT /parties/{partyUuid}/plan/notice`, 옛 `/parties/{partyUuid}/notice` 는 삭제(병행 없음, 사람 결정)
- 운영 DB 공지 0건 확인(12/18), 데이터 이전 없음

## 변경 내용

- 저장 위치: `PartyPlan.notice` 추가(`V61__party_plan_notice.sql`, `party_plan.notice TEXT NULL`), `Party.notice` 매핑 삭제. 옛 `party.notice` 칸은 이미지 롤백 대비로 남김(확장 단계), 삭제는 이슈 #388
- 서비스: `party/plan/PartyPlanNoticeService` 신설. 쓰기는 파티 계획서 쓰기 잠금(`PartyPlanWriteLock`: 파티 행 → 현재 파티장 → 종료 409 → 계획서 행, 없으면 404)을 그대로 씀. 읽기는 파티 → 계획서(404) → JOINED 파티원(403) 순서로, 파티 계획서 조회(`PartyService.getPartyPlan`)와 같은 순서
- 공개 범위: 공지는 계획서 조회 응답(`GetPlanResponse`)과 모집글 응답에 싣지 않음. 계획을 공개한 모집글 열람자도 공지는 403
- 삭제: `PartyService.getPartyNotice`, `updatePartyNotice` 와 옛 라우트 두 개
- 문서: `ApiErrorDocs` 의 종료된 파티 409 목록에 공지 저장 추가, 컨트롤러 설명 갱신, `.claude/rules/party.md`(공지 줄 재작성, 옛 칸 줄과 "삭제 뒤 이 줄도 지울 것" 지시, 종료된 파티 차단 경로와 잠금 사용처), `.claude/rules/post-plan.md`(파티 계획서 쓰기 경로)
- 자체 리뷰 grep(비평 C-r1-02): `grep -rn -E "\bnotice\s*=" src/main` 에서 `PartyPlan.notice` 에 값을 넣는 곳은 `PartyPlanNoticeService.updateNotice` 하나뿐(그 밖의 일치는 관리자 공지 `NoticeBroadcaster` 의 지역 변수)
- 테스트 수(base와 비교, 없으면 0): 추가 16, 고침 22, 합침 9, 삭제 0
  - 추가 16: H2 스키마의 공지 칸 위치 1(`PartyOwnedPlanIntegrationTest`), 계획서 없는 파티 404와 계획 공개 모집글 403 및 응답 누출 없음과 옛 경로 404 3(`PartyNoticeIntegrationTest`), MySQL 옛 칸 존재 1(`PartyNoticeColumnDockerTest`), 계획서 없는 파티 읽기 404 두 경우 2(`GetPartyNoticeTest`), 공지 쓰기 9(`PartyPlanServiceTest` 의 요청 표 5와 저장 1과 빈 값 3)
  - 고침 22: `PartyOwnedPlanIntegrationTest` 4(계획서 교체, 유지, 해제와 계획서 수정 및 장소 교체), `PartyNoticeIntegrationTest` 3(경로), `PartyNoticeColumnDockerTest` 1(계획서 쪽 칸), `GetPartyNoticeTest` 8(새 서비스), `PartyPlanServiceTest` 4(기존 403과 409 경우에 공지 불변 확인), `PartyExitIntegrationTest` 1(위임 뒤 공지 유지), `CompletedPartyWriteIntegrationTest` 1(경로 분류)
  - 합침 9: `UpdatePartyNoticeTest` 전부를 `PartyPlanServiceTest` 의 요청 표로 옮김. 옛 "잠그기 전 읽은 파티는 진행 중, 잠금 행은 종료" 경우는 쓰기 잠금이 파티를 잠금으로만 읽으므로 표의 종료 경우와 같은 검사

## 비평 결정

- 1라운드 4건 모두 수용(`decisions.md`)
  - C-r1-01 읽기 판정 순서(계획서 없음 404가 권한 403보다 먼저)를 고정하는 테스트 추가
  - C-r1-02 검사할 수 없던 "공지 전용 코드 없음" 문장을 저장 위치 근거와 자체 리뷰 grep으로 바꿈
  - C-r1-03 규칙 파일의 파티 계획서 쓰기 경로와 잠금 사용처 세 곳 갱신
  - C-r1-04 백엔드 정리 이슈를 사람 결정 범위인 `party.notice` 하나로 좁힘(V60 옛 칸 3개는 넣지 않음)
- 비평 모델은 같은 벤더(Claude Opus 5.5)로 실행됨(`same_vendor: true`)

## 구현 후 검증

- 1라운드: 커밋 `99a0522` 까지, `No defects found.` 후속 메모 3건(규칙 파일 TBD, 외부 기록, grep 결과)은 아래 남은 일과 이 문서에 반영
- 2라운드: 규칙 파일에 이슈 #388을 채운 커밋 `8025fa3` 을 검증, `No defects found.` 후속 메모 1건(외부 기록 링크)은 아래에 반영
- 실행 실패와 재시도 없음

## gate 근거

- 최종: gate run `20261218T132423Z-109fa207`, 2026-12-18 13:24:23Z, 4.9초, HEAD `aa47e44`, exit 0. Gradle이 `./gradlew test build` 의 모든 작업을 up-to-date로 판정(입력이 아래 전체 실행과 같음)
- 전체 테스트를 실제로 돈 실행: gate run `20261218T130346Z-0205a1eb`, 2026-12-18 13:03:46Z, 약 151초, 테스트 통과(그 뒤 바뀐 것은 규칙 파일 한 줄과 브릭 폴더뿐)
- 첫 실행 `20261218T130052Z-28739438` 은 detekt `ThrowsCount`(공지 읽기 함수의 throw 3개)로 실패, 헬퍼 분리 후 통과
- MySQL: `./gradlew dockerTest --tests com.dogGetDrunk.meetjyou.party.PartyNoticeColumnDockerTest` 2개 통과(gate 명령에는 dockerTest가 없어 따로 실행)

## 핵심 결정과 기각한 대안

- 공지를 파티 계획서 사본의 칸으로 옮김(사람 선택 A안)
  - 기각 B(파티 칸을 두고 규칙 추가): 마이그레이션이 없어 가장 빠르지만 공지의 주인이 여전히 파티라 계획서를 지우는 새 경로마다 공지 정리를 기억해야 하고, 목표("공지는 실제로 계획서에 딸려 있음")와 어긋남
  - 기각 C(공지 전용 테이블): 작성자와 이력을 붙이기 쉬워 공지 변경 알림(#368)으로 넓히기 좋지만, #368은 디자이너 결정 전이고 칸 하나로 충분해 과설계
- 옛 칸은 같은 마이그레이션에서 지우지 않음(반박 R1, 사람 승인): 바로 지우면 이전 이미지로 롤백할 때 옛 코드가 파티 조회부터 실패함. 프로젝트의 확장 후 정리 관례(V60, V37)를 따름
- 공지를 계획서 조회 응답에 싣지 않고 별도 경로로 둠: 계획서 조회는 계획 공개 모집글 열람자도 보므로, 응답에 실으면 파티 밖으로 공지가 샘. 모집글 열람자에게 보일지는 팀 안건
- 공지 쓰기는 새 잠금을 만들지 않고 파티 계획서 쓰기 잠금을 그대로 씀: 종료 처리, 계획서 교체와 같은 파티 행 잠금을 먼저 잡아 종료된 파티나 교체 중인 사본에 쓰지 않음

## 외부 기록 (성공 기준 9)

- 팀 결정 안건: 노션 태스크 [파티 여행 계획서를 파티 전용 사본으로 바꾸기](https://app.notion.com/p/42f56d9a97d981a6aa2eea87d1979be0) "💬 팀과 프론트 확인" 절에 "계획을 공개한 모집글 열람자에게 파티 계획서 공지를 보여줄지" 추가(12/18)
- iOS 전달: dogGetDrunk/Meetjyou_iOS#16
- 옛 칸 삭제 추적: dogGetDrunk/meetjyou-backend#388, 노션 268 [앱 전환 뒤 서버 옛 필드 정리](https://app.notion.com/p/42e56d9a97d981af8bd1cb36f179ccc2) 할 일에 연결

## 남은 후속 작업

- 머지 = 운영 배포 + Flyway V61 실행. 머지 전 사람 확인 필요(db/migration 포함)
- 앱이 새 경로로 바뀌기 전까지 지금 앱의 공지 기능은 404(사람 결정 "지금 바꿔"). iOS #16
- 옛 `party.notice` 칸 삭제: #388(롤백할 일이 없어진 뒤), 끝나면 `.claude/rules/party.md` 의 해당 줄 삭제
- 팀 안건: 모집글 열람자에게 공지를 보일지
- 공지 변경 알림(#368): 디자이너 결정 뒤
- 노션 태스크 페이지의 "파티 공지는 ... #387로 따로 진행" 체크 항목은 머지 뒤 완료 표시 필요
