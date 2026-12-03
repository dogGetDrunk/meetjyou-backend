# Intent

> 메인 설계 에이전트가 사람과 대화로 작성.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 완료(COMPLETED) 파티에 대한 쓰기 요청이 팀 규칙(현재 상태 때문에 거부 → 409)과 다른 상태 코드로 거부됨
- 400 `INVALID_INPUT_VALUE`(`InvalidInputException`): 파티 공지 수정, 멤버 강퇴, 파티 정보 수정, 게시글 작성, 게시글 수정, 게시글 모집 상태 변경, 게시글 삭제
- 403 `PartyUpdateAccessDenied`: 파티 삭제, 파티 이름 변경, 파티 이미지 확정, 파티 이미지 업로드 URL 발급, 파티 이미지 삭제(`PartyService.verifyPartyHost` 가 COMPLETED를 "호스트 아님"으로 취급)
- 클라이언트는 400과 403만으로 "입력 오류" 또는 "권한 없음"과 "이미 종료된 파티"를 구분할 수 없음

## 근본 원인과 구조적 선택지

- 근본 원인: "완료 파티는 쓰기 거부"라는 한 규칙이 전용 에러 코드 없이 다섯 곳에 따로 구현됨(`PartyService.validatePartyWritable`, `PartyInfoService.validateWritable`, `PostService.validatePostWritable`, `PostService.validatePartyNotCompleted`, `PartyService.verifyPartyHost`), 각 복사본이 가까이 있던 예외(`InvalidInputException`, `PartyUpdateAccessDeniedException`)를 골라 씀
- 방향(S): 전용 코드 `PARTY_COMPLETED`(409)와 예외 하나를 만들고, 완료 판정과 예외 발생을 한 곳으로 모아 다섯 곳 모두 그것을 호출. `verifyPartyHost` 는 호스트 여부만 판정
- 403 경로 포함 여부는 사람 결정(아래 "요청 원문과 다른 점" 2)

## 의도

- 완료 파티 쓰기 거부를 어느 경로든 409 `PARTY_COMPLETED` 한 가지로 응답
- 판정 순서는 "파티 존재(404) → 현재 호스트(403) → 완료 여부(409)"로 통일: 호스트가 아닌 사용자에게는 완료 여부보다 권한 없음이 먼저

## 포함 범위

- `ErrorCode.PARTY_COMPLETED(HttpStatus.CONFLICT, ...)`, `PartyCompletedException` 추가, `ErrorCodeStatusTest` 표에 행 추가
- 완료 판정 공용화와 위 다섯 곳의 교체
- `verifyPartyHost` 에서 COMPLETED 판정 제거, 이를 쓰는 쓰기 경로(파티 삭제, 이름 변경, 이미지 확정, `assertCurrentUserIsHost` 를 쓰는 이미지 업로드 URL 발급과 이미지 삭제)는 호스트 확인 뒤 완료 판정으로 409
- `banMember` 의 판정 순서를 호스트 확인 → 완료 판정으로 변경(지금은 완료 판정이 먼저라 비호스트도 완료 응답을 받음)
- 기존 테스트 기대값 갱신과 409 회귀 테스트, `.claude/rules/party.md` 와 `.claude/rules/post-plan.md` 의 완료 파티 서술 갱신(코드가 다르게 말하게 되는 줄만)

## 제외 범위

- 완료 파티 탈퇴(현재 허용, 변경 없음)와 완료 파티 조회 경로
- 채팅 메시지 전송 거부(`ChatService`, STOMP 경로의 `ChatRoomAccessDeniedException`)
- 완료 파티의 다른 409 판정(가입 신청의 `PARTY_RECRUITMENT_CLOSED` 등) 통합
- 프론트엔드 수정과 확인(이 저장소 밖)

## 성공 기준

- 완료 파티에 현재 호스트(게시글 작성은 파티 호스트)가 보낸 아래 요청이 모두 409와 `PARTY_COMPLETED` 코드로 거부되고 아무것도 바뀌지 않음: 공지 수정, 강퇴, 파티 정보 수정, 파티 이름 변경, 파티 삭제, 이미지 확정, 이미지 업로드 URL 발급, 이미지 삭제, 게시글 작성, 게시글 수정, 게시글 모집 상태 변경, 게시글 삭제
- 같은 요청을 호스트가 아닌 사용자가 보내면 기존 403 그대로(강퇴 포함)
- 완료 파티 상태 때문에 `InvalidInputException` 또는 `PartyUpdateAccessDeniedException` 을 던지는 코드가 남지 않음, 완료 판정은 한 곳
- 완료 파티 탈퇴와 조회 동작은 기존 테스트 그대로 통과
- `ErrorCodeStatusTest` 가 `PARTY_COMPLETED` → 409를 고정
- `agent-pipeline gate`(`./gradlew build` 포함) 통과

## 요청 원문과 다른 점

1. 탈퇴: 요청은 "완료 파티 탈퇴 → 400"이라 적었지만 실제로 완료 파티 탈퇴는 허용(성공)이라 바꿀 것이 없음, 범위 제외
2. 403 경로 추가: 요청은 400 경로만 언급, 파티 삭제와 이름 변경과 이미지 경로는 403이었음. 사람 결정 "포함"(2026-12-03 질문 응답)
3. `banMember` 판정 순서 변경: 요청에 없음, 판정 순서 통일을 위해 포함(비호스트의 완료 파티 강퇴 요청은 400에서 409가 아니라 403)
4. 프론트 확인: 요청은 "프론트가 이 400을 따로 처리하는지 확인 필요", 이 저장소에서 확인할 수 없어 `result.md` 남은 후속 작업(사람 확인)으로 넘김

## 작업 크기

S — 에러 코드 하나 추가와 기존 판정 다섯 곳 교체, 동작 변화는 응답 코드뿐

## 출처

- 노션 태스크: https://app.notion.com/p/42156d9a97d981f78107f12a66005fd9 (작업 248의 2번)
- GitHub 이슈: dogGetDrunk/meetjyou-backend#301
