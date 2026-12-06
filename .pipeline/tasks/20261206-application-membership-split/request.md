#350 진행했으니 확인해보고, 병렬 작업 준비해. 의도적으로 보류한 이슈들도 포함시켜

(GitHub 이슈 dogGetDrunk/meetjyou-backend#344 "가입 신청과 멤버십 분리 검토 (user_party.joined_at 의미 혼재)")

## 실행 전 합의

- 2026-12-06 "지금은 분리하지 않고 기록만 함" 결정을 사용자가 풀었음. 확인 질문에 대한 답: "둘 다 태스크로. 병렬 작업에 넣어"(2026-12-06, damiannlee)
- 보류를 푼 것이지 분리 방식을 정한 것은 아님. 구조 점검에서 이슈 본문의 더 싼 대안(`approved_at` 칸 추가 먼저)과 전체 분리를 같은 기준으로 비교해 사람에게 방향을 물음. 운영 데이터 이전이 따르므로 pre-mortem 포함
- 함께 볼 것: #353(옛 응답 키 `requestedAt`, `joinedAt` 은 앱 전환까지 유지), `.claude/rules/party.md` 의 잠금과 상태 규칙, 기존 행 이전, 탈퇴 정리(`WithdrawnUserActivityPurger`)가 지울 대상
- 같은 시각 병렬로 #181 태스크도 Flyway migration을 추가할 수 있음(현재 최신 V54). 나중에 머지되는 쪽이 번호를 바꿈. #338 태스크는 `WithdrawnUserPurgeService` 클래스 주석만 고침
