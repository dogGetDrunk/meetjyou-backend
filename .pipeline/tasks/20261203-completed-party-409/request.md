# 노션 작업 248: 완료된 파티 요청의 오류 응답을 409로 (#301)

사용자 요청(2026-12-03): "새로 확인한 것들 중에 수정이 필요한 사안은 보드 태스크로 만들어줘. 50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자. 병렬 작업 준비해줘" — 노션 스프린트 보드의 아래 작업을 병렬 레인으로 진행
- 노션: https://app.notion.com/p/42156d9a97d981f78107f12a66005fd9
- 이슈: https://github.com/dogGetDrunk/meetjyou-backend/issues/301

## 노션 작업 내용
- validatePartyWritable(PartyService, PostService)이 InvalidInputException(INVALID_INPUT_VALUE, 400)을 던짐. 팀 규칙상 현재 상태 때문에 거부는 409
- COMPLETED 파티에 강퇴, 탈퇴, 게시글 수정, 상태 변경, 삭제 요청 → 400
- 수정 방향(이슈): PARTY_COMPLETED(409) 코드와 예외 추가, ErrorCodeStatusTest 표 갱신
- 프론트가 이 400을 따로 처리하는지 확인 필요(응답 코드 변경)

## Agreed before launch
- 이 작업은 248의 2번(#301)만. 1번(#300 장소 이름 길이)은 노션 267로 분리됨
- 레인 3, 20261203-delegation-host-read-reset 다음 순서
