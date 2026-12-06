#350 진행했으니 확인해보고, 병렬 작업 준비해. 의도적으로 보류한 이슈들도 포함시켜

(GitHub 이슈 dogGetDrunk/meetjyou-backend#338 "docs: 기능 격차 문서의 밀린 줄 번호 참조와 낡은 서술, 탈퇴 정리 서비스 주석 정리", 노션 240 코드 리뷰 후속 정리)

## 실행 전 합의

- 범위는 이슈 본문의 할 일 3개와 범위 밖 그대로
- 같은 시각 병렬로 #344(신청과 멤버십 분리), #181(세션 단위 토큰 폐기) 태스크가 돌아가고, 둘 다 탈퇴 정리 코드(`WithdrawnUserPurgeService`, `WithdrawnUserActivityPurger`)를 바꿀 수 있음. 이 태스크는 `WithdrawnUserPurgeService` 의 클래스 주석만 고치고 코드는 건드리지 않음. PR 전에 origin/main 이 움직였으면 반영
