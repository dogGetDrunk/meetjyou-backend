# Spec

## 요구사항

### REQ-001

- 요구사항: 이슈 #397의 결정 13개를 아래 위치 한 곳씩에 추가. 기존 문장은 유지(`notification.md` 의 description 한 줄만 새 범위에 맞춤)
- 수용 기준: intent AC1~AC6
- 테스트: 기존 `RulePathsAcceptanceTest` , `LineReferenceConventionTest` 그대로. 새 테스트 없음(문서 내용의 정확성은 코드 대조로 확인)

| 이슈 항목 | 위치 |
|---|---|
| 예약 작업 스케줄러, FCM 타임아웃 | `.claude/rules/notification.md` Scheduled jobs |
| 공지와 약관 발송 | `.claude/rules/notification.md` Notice and terms broadcasts |
| 유니크 경합 | `CLAUDE.md` Concurrency bugs |
| 교체 저장의 bulk delete | `CLAUDE.md` Replacing a collection (마커 예외의 이유는 `.claude/rules/post-plan.md` ) |
| `@Column(length)` | `CLAUDE.md` Column length |
| 입력 형식 오류 | `CLAUDE.md` Error responses |
| 소셜 제공자 원인, 정렬 필드 | `.claude/rules/auth.md` , `CLAUDE.md` Error responses |
| 앱 버전 쓰기 | `.claude/rules/version.md` |
| 여행지 범위 | `.claude/rules/place.md` Scope |
| CI와 테스트 | `CLAUDE.md` Testing |
| 모집 마감 뒤 수락과 거절 | `.claude/rules/party.md` |
| 채팅방 누락 404 | `.claude/rules/party.md` |
| 마커와 계획서 입력 제한 | `.claude/rules/post-plan.md` |

## 확정 인터페이스

없음(코드 변경 없음)
