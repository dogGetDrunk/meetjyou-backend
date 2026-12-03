# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 완료(COMPLETED) 파티에 대한 쓰기 거부가 400(`INVALID_INPUT_VALUE`)과 403(`PartyUpdateAccessDenied`)으로 갈려 있던 것을 409 `PARTY_COMPLETED` 하나로 통일
- 완료 판정 복사본 다섯 곳을 `Party.requireNotCompleted()` 한 곳으로 모음
- 판정 순서 통일: 파티 조회(404) → 현재 호스트(403) → 완료(409)

## 변경 내용

- `ErrorCode.PARTY_COMPLETED`(409), `PartyCompletedException` 추가
- `Party.requireNotCompleted()` 추가, `PartyService.validatePartyWritable`, `PartyInfoService.validateWritable`, `PostService.validatePostWritable`, `PostService.validatePartyNotCompleted` 삭제
- `PartyService.verifyPartyHost`: COMPLETED 판정과 파티 조회 제거, 멤버십만 조회(파티가 없으면 false → 기존 403 유지)
- 409로 바뀐 경로(현재 호스트 기준)
  - 400 → 409: 공지 수정, 강퇴, 파티 정보 수정, 게시글 작성, 게시글 수정, 게시글 모집 상태 변경, 게시글 삭제
  - 403 → 409: 파티 삭제, 파티 이름 변경, 파티 이미지 확정, 이미지 업로드 URL 발급과 이미지 삭제(`assertCurrentUserIsHost`)
- `banMember`: 완료 판정이 호스트 확인보다 먼저였던 것을 뒤로, 비호스트의 완료 파티 강퇴는 400 → 403
- 문서: `.claude/rules/party.md`, `docs/spec/feature-gap.md` 의 `validatePartyWritable` 언급 갱신
- AT-004 확인: `src/main` 에서 `PartyProgressStatus.COMPLETED` 로 예외를 던지는 곳은 `Party.kt:85` 하나. 나머지 판정은 스냅샷 조회(`PartyService.kt:115`, `PostService.kt:352`), `completeParty` 재시도 멱등(`PartyService.kt:599`), 채팅(제외 범위), 탈퇴 분류(`PartyExitProcessor.kt:91`)
- 테스트 수(base와 비교): 추가 7, 고침 15, 합침 0, 삭제 0
  - 추가: `BanMemberTest` 2(호스트 409, 비호스트 403), `PostHostAuthorizationTest` 1(게시글 삭제 409), `PartyImageAndPlanTest` 3(이미지 확정 409, `assertCurrentUserIsHost` 호스트 409와 비호스트 403), `UpdatePartyNameTest` 1(비호스트 403)
  - 고침: `ErrorCodeStatusTest` 2(공유 표에 행 추가), `CreatePostOnPartyTest` 1, `PostHostAuthorizationTest` 1, `UpdatePostStatusServiceTest` 1, `PostPartySyncIntegrationTest` 1, `UpdatePartyNoticeTest` 2, `PartyNoticeIntegrationTest` 1(HTTP 409와 `errorCode` 본문), `UpdatePartyInfoTest` 1, `UpdatePartyNameTest` 2(완료 409, 잠금 전 비잠금 조회 검증을 "파티 비잠금 조회 0회"로 강화), `DeletePartyTest` 1, `PartyPostLostUpdateIntegrationTest` 1, `PostUpdatePartyCompleteDeadlockDockerTest` 1

## 비평 결정

- S 태스크, 비평 생략(선택)

## 구현 후 검증

- S 태스크, 구현 후 검증 생략(선택)

## gate 근거

- `agent-pipeline gate` run `20261203T132856Z-eac7656e`, 2026-12-03T13:28:56Z 시작, 308초, commit `84824feacd826c124f16f53dcfe7974712b06b5c`, tests passed, exit 0 (`./gradlew test build`, detekt와 Konsist 포함)
- base 병합 후 최종: run `20261203T134553Z-6a9f8b80`, 2026-12-03T13:45:53Z 시작, 248초, commit `9e6ec4b49ae59a2a47f7dd3300e3b8b87f1c0f05`, tests passed, exit 0 (PR 생성 뒤 base가 `ca038cd` 로 이동해 병합, user 모듈 변경만 들어옴)
- 두 번째 base 병합(`879f86f`, 문서만 변경) 후: run `20261203T140043Z-1faec813`, 2026-12-03T14:00:43Z 시작, 4초(src 변경이 없어 Gradle 작업이 최신 상태로 판정), commit `9f9cec3a2f9a94415c442d7a984cfa0d7c4efd77`, tests passed, exit 0
- 세 번째 base 병합(`3133d96`, 배포 워크플로 테스트 추가) 후: run `20261203T141059Z-a8cb2e7a`, 2026-12-03T14:10:59Z 시작, 120초, commit `caefabeafc9ff697c2379875ea38e94ce02233af`, tests passed, exit 0
- 네 번째 base 병합(`d48856b`, 여행지 길이 제한 #321) 후: run `20261203T142141Z-d1880e0c`, 2026-12-03T14:21:41Z 시작, 120초, commit `33127797b5d7158bb37638b7ecd27f0bf55806c0`, tests passed, exit 0
- 그 전 실행: 1차 3개 실패(기대값 갱신 누락 2, 새 테스트의 `imageState` 기본값 가정 오류 1) → 수정 커밋 후 통과, base 이동으로 한 번 더 병합 후 위 run 통과
- `PostUpdatePartyCompleteDeadlockDockerTest`: Docker 데몬이 꺼져 있어 실행 못 함, `./gradlew compileDockerTestKotlin` 컴파일만 확인. 변경은 기대 예외 타입을 `InvalidInputException` 에서 그 하위 타입 `PartyCompletedException` 으로 좁힌 것

## 핵심 결정과 기각한 대안

- 완료 판정 위치 = 엔티티 메서드 `Party.requireNotCompleted()`
  - 기각: 별도 Spring bean(판정 한 줄에 주입 비용, 과설계)
  - 기각: private 복사본은 두고 예외만 교체(근본 원인인 복사본 다섯 개가 남아 다음 경로가 또 다른 예외를 고를 수 있음)
- `PartyCompletedException` 은 `InvalidInputException` 하위(기존 `PartyFullException` 과 같은 형태). 상태는 `ErrorCode` 가 정하므로 기반 클래스는 상태와 무관
- `verifyPartyHost` 는 파티를 읽지 않고 멤버십만 확인: 완료 판정을 호출부로 옮기면서 쓸모없는 비잠금 파티 조회도 사라져 `updatePartyName` 의 "잠금 전 비잠금 조회" 위험 자체가 없어짐
- 403 경로 포함과 `banMember` 순서 변경은 intent 승인 범위(사람 결정 "포함")

## 남은 후속 작업

- (사람 확인) 프론트엔드가 완료 파티 요청의 400 또는 403을 따로 처리하는지 확인하고 409 `PARTY_COMPLETED` 로 맞출 것. 바뀐 엔드포인트는 "변경 내용"의 12개
- (사람 확인) Docker가 켜진 환경에서 `./gradlew dockerTest --tests "*PostUpdatePartyCompleteDeadlockDockerTest"` 실행
- `20261203-party-image-cleanup` 이 이 태스크 다음 순서로 대기 중(파티와 게시글 삭제 경로 공유)
