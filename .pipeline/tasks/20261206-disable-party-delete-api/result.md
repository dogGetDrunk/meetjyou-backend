# 결과

## 결과 요약

- 파티장이 파티원이 있는 파티를 알림 없이 통째로 지울 수 있던 직접 삭제 API(`DELETE /parties/{partyUuid}`)와 그 서비스 메서드를 없앰. 이제 그 요청은 405이고 아무것도 지우지 않음
- 파티를 지우는 경로는 혼자 남은 파티장의 나가기와 회원 탈퇴(`PartyBulkDeleter`) 하나로 줄었고, "삭제 순서를 두 곳에서 맞춘다"는 규칙 부담이 사라짐
- 코드 52줄 추가, 315줄 삭제(태스크 폴더 제외, 13파일)

## 변경 내용

- 운영 코드
  - `PartyController.deleteParty`, `PartyService.deleteParty` 제거
  - 직접 삭제만 부르던 메서드 4개 제거: 채팅방 하나의 데이터 정리(`ChatParticipantService.purgeRoomData`), 그것이 쓰던 저장소 쿼리 2개(`ChatMessageRepository.deleteAllByRoomUuid`, `ChatParticipantRepository.deleteAllByRoomUuid`), 멤버십 일괄 삭제(`UserPartyRepository.deleteAllByParty_Uuid`)
  - `PartyBulkDeleter` KDoc: 삭제 순서를 스스로 설명하고 유일한 파티 삭제 코드임을 적음
- 테스트
  - 제거된 API 확인(AT-001): `com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageCleanupIntegrationTest` "AT-001 제거된 파티 삭제 API로 요청하면 / 파티원이 있는 파티도 405이고 파티, 채팅방, 모집글, 멤버십과 이미지가 모두 남는다". 원래 "파티 삭제 API가 이미지를 지운다"를 확인하던 케이스를 고침. base 코드에서는 204와 삭제로 실패
  - 같은 파일의 "OCI 삭제가 막혀 있을 때" 케이스는 혼자 남은 파티장의 나가기 API로 옮김. 응답이 OCI를 기다리지 않음, 막힌 동안 쥔 커넥션 없음, 풀린 뒤 이미지 삭제라는 검사는 그대로
  - 직접 삭제를 상대로 한 테스트 삭제: 단위 테스트 `DeletePartyTest` 5개, 교착 재현 `PartyAggregateDeadlockDockerTest` "나가기 중 삭제" 1개, `PostUpdatePartyCompleteDeadlockDockerTest` 의 "완료가 잠금을 쥔 동안 파티 삭제가 기다림"(작성자 목록의 파티 삭제) 1개와 "파티 삭제가 잠금을 쥔 동안 완료가 기다림" 1개. 남은 삭제 경로(모집글 삭제, 자동 삭제)의 교착 시나리오는 그대로
  - 자동 삭제 테스트(`PartyExitIntegrationTest`, `WithdrawalPartyExitIntegrationTest`, `PartyExitEventsTest`, 이미지 정리 테스트의 나가기와 탈퇴 케이스)는 고치지 않고 통과
- 문서와 주석: `.claude/rules/party.md` 네 곳(잠금 목록, 교착 메모, 이미지 정리 이벤트 발행자, 삭제 순서. 직접 삭제 API가 없다는 문장과 새 삭제 경로는 `PartyBulkDeleter` 를 재사용하고 파티원 알림을 정해야 한다는 문장 추가), 두 교착 테스트의 주석, `FullApiScenarioSimulation.java` 주석
- 테스트 수(base와 비교): 추가 0, 고침 2, 합침 0, 삭제 8

### 수용 기준 확인 (grep, 머지된 base `9a0795e` 위 HEAD)

- 식별자: `git grep -nwE 'deleteParty|purgeRoomData|deleteAllByParty_Uuid|deleteAllByRoomUuid' -- .claude src docs` → 결과 없음(exit 1). `git grep -nF 'DELETE /parties/{partyUuid}' -- .claude src docs` → 결과 없음
- 파티 하드 삭제: `git grep -nE 'partyRepository\.delete|delete from Party|DELETE FROM party' -- src/main` → `PartyBulkDeleter.kt:50` `partyRepository.deleteAllByIdIn(partyIds)` 하나뿐
- 산문: `git grep -niE '파티 삭제|party delet|delete party|direct delet' -- .claude/rules src/main src/test src/dockerTest src/gatling` 의 남은 결과와 분류
  - `.claude/rules/party.md:29` 직접 삭제 API가 없다는 새 규칙 문장
  - `PartyTemplates.kt:61`, `PartyExitIntegrationTest.kt:258` `PARTY_DELETED` 알림 제목 "[파티 삭제]"
  - `DeletedImageCleanupIntegrationTest.kt` 클래스 KDoc과 AT-001 케이스 이름
  - `PartyExitSeeder.kt:113`, `WithdrawalPartyExitIntegrationTest.kt:251`, `WithdrawalPartyExitFreshReadDockerTest.kt:169` 자동 삭제(탈퇴) 서술

## 비평 결정

- 1라운드 4건 모두 수용
  - 직접 삭제를 지우면 호출자가 사라지는 메서드 4개를 함께 지움(C-r1-01)
  - "삭제 경로는 하나뿐"을 메서드 이름이 아니라 파티 하드 삭제 grep으로 확인(C-r1-02)
  - grep 패턴 오류를 고치고 산문 서술 검사와 테스트 파일 주석 정리를 추가(C-r1-03)
  - 405 확인 케이스를 "삭제가 커밋되면" 제목 아래가 아닌 별도 묶음으로 분리(C-r1-04)
- 비평은 다른 벤더 모델을 쓸 수 없어 같은 벤더(Claude)로 실행됨

## 구현 후 검증

- 1라운드, 검증 커밋 `9ba881a`: `No defects found.` 결정할 항목 없음
- 후속 1건은 아래 남은 후속 작업으로 옮김

## gate 근거

- 최종 gate: 실행 `20261205T175034Z-52f9c101`, 2026-12-06 02:50:34~02:50:43 KST(9초), 커밋 `9ba881a`(base `9a0795e` 머지 포함), `./gradlew test build` exit 0. 엔진의 통과 재사용이 아니라 실제 실행이며, Gradle이 같은 입력의 직전 실행 결과를 up-to-date로 씀
  - 그 직전 실행: `20261205T174331Z-57c1883a`, 2026-12-06 02:43:31~02:48:46 KST(5분 12초), 테스트 전체 통과. 줄 길이 수정을 커밋하기 전 같은 코드로 실행
- 구현 중 sandbox 안에서는 mockk 에이전트(ByteBuddy)가 붙지 못해 테스트가 실패했고, sandbox 밖에서 실행함(코드 문제 아님)
- `./gradlew dockerTest`: 로컬 Docker Desktop이 꺼져 있어(소켓 없음, `Could not find a valid Docker environment`) 로컬에서 돌리지 못함. 바뀐 교착 테스트의 컴파일은 로컬 `compileDockerTestKotlin` 에서 확인했고, 실행은 PR CI와 merge queue CI의 `./gradlew build dockerTest` 로 확인

## 핵심 결정과 기각한 대안

- 엔드포인트와 서비스 메서드를 함께 제거(사람 결정, 2026-12-06)
  - 기각: 엔드포인트만 제거. 아무도 부르지 않는 메서드가 삭제 순서 동기화 부담을 계속 짐. 팀이 파티원 있는 파티 삭제를 허용(FE-37)해도 파티원 알림 같은 다른 규칙이 필요해 이 메서드를 그대로 쓰지 못하고, git 기록으로 되살릴 수 있음
  - 기각: 엔드포인트를 두고 조건 추가(혼자일 때만, 관리자 전용). 혼자 남은 파티장의 삭제는 이미 나가기가 해 주어 같은 기능이 두 개가 되고, 에픽 기준과 다름
- 앱이 이 API를 쓰지 않는다는 프론트 확인을 머지 조건으로 두지 않음(사람 결정). 현행 정의서에 기능이 없고, 앱이 부르고 있어도 증상은 405 오류이며 revert로 되돌릴 수 있음
- 응답은 404가 아니라 405: 같은 주소에 GET, PUT, PATCH가 남아 Spring이 "메서드 불허"로 답함. 별도 처리 없이 기존 `GlobalExceptionHandler` 가 처리

## 에픽 기준 결과

- 에픽 `20261206-sprint103-fe-feedback` v1
- G2, 이 태스크의 몫 전부: 확인 대기
  - `DELETE /parties/{partyUuid}` 가 405이고 파티와 딸린 데이터, 이미지가 남는 것은 로컬 gate의 통합 테스트로 확인
  - 혼자 남은 파티장의 나가기와 회원 탈퇴 자동 삭제는 기존 테스트를 고치지 않고 통과
  - 바뀐 교착 테스트(`dockerTest`)의 실행 결과는 PR과 merge queue CI에서 확인 예정이라 그때까지 확인 대기

## 남은 후속 작업

- 프론트 공유 문서(메인 세션이 고침): `DELETE /parties/{partyUuid}` 는 제거되어 이제 405. 파티는 혼자 남은 파티장이 나가거나 탈퇴할 때만 자동으로 삭제됨(대기 신청자에게 `PARTY_DELETED` 알림). 파티원이 있는 파티의 삭제 기능 여부는 팀 결정(FE-37)
- `config/detekt/baseline.xml` 에 지운 `UserPartyRepository.deleteAllByParty_Uuid` 의 `FunctionNaming` 항목이 남음. 아무것과도 맞지 않아 해는 없지만 죽은 항목(검증 후속)
- 앱이 이 API를 부르고 있었다면 배포 즉시 삭제 버튼이 405로 깨짐. 프론트 문서의 "쓰고 있으면 알려 달라" 요청에 대한 답 확인
