# 노션 작업 250: 배포 설정 파일의 비밀값 처리 보완 (#303)

사용자 요청(2026-12-03): "새로 확인한 것들 중에 수정이 필요한 사안은 보드 태스크로 만들어줘. 50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자. 병렬 작업 준비해줘" — 노션 스프린트 보드의 아래 작업을 병렬 레인으로 진행
- 노션: https://app.notion.com/p/42156d9a97d981148785cdd4d9d266e2
- 이슈: https://github.com/dogGetDrunk/meetjyou-backend/issues/303

## 노션 작업 내용
- deploy.yml이 따옴표 없는 heredoc으로 .env를 써서 비밀값의 $, backtick, \ 가 원격 셸에서 해석됨 → 값이 깨지면 새 컨테이너 기동 실패, 롤백도 같은 .env를 써서 전체 중단, backtick이면 호스트에서 명령 실행
- 여러 줄 비밀값도 .env를 깨뜨림 (애플 .p8 키는 한 줄로 등록해야 함)
- 수정 방향(이슈): 비밀값을 step env로 넘기고 printf '%s\n' 로 기록
- 지금 등록된 값은 정상 배포 중

## Agreed before launch
- 레인 1, 20261203-chat-connect-test-race 다음 순서. 운영 배포는 사람이 수행
