# 노션 작업 267: 파티와 여행 계획서의 여행지가 50자를 넘으면 서버 오류(500)가 나는 문제 (#300)

사용자 요청(2026-12-03): "새로 확인한 것들 중에 수정이 필요한 사안은 보드 태스크로 만들어줘. 50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자. 병렬 작업 준비해줘" — 노션 스프린트 보드의 아래 작업을 병렬 레인으로 진행
- 노션: https://app.notion.com/p/42b56d9a97d98106938ce532f136b815
- 이슈: https://github.com/dogGetDrunk/meetjyou-backend/issues/300

## 노션 작업 내용
- 저장 칸 party.destination, plan.destination은 VARCHAR(50)
- 파티 생성(CreatePartyRequest.location), 파티 정보 수정(UpdatePartyInfoRequest.location): 길이 제한 없음
- 계획서 생성, 수정(CreatePlanRequest, UpdatePlanRequest .location): @Size(max = 100)
- 초과 시 DataIntegrityViolationException → 500. 400이어야 함
- 지도 중심 좌표(centerLat, centerLng)도 범위 검사 없음(DECIMAL(10,8))
- 모집글 location 칸은 V51에서 삭제되어 해당 없음 (#300 본문은 그 전 기준)

## Agreed before launch
- 12/3 사용자 결정: 저장 칸을 늘리지 않고 요청을 50자로 맞춤. 근거: 기능 정의서와 회의록에 여행지 길이 정책이 없고, 여행지는 검색 결과에서 고르는 값이며 지역 이름은 최대 15자. 사용자 말: "50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자"
- 범위 밖: itin_* TIMESTAMP의 2038년 문제(저장 형식 변경)
- 레인 4. 선행 없음(동시 실행 4개 상한으로 빈 자리가 나면 시작)
