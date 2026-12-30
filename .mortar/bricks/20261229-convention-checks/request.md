# 컨벤션 위반 정리와 자동 검사 추가

원래 요청(원문): "fable 5.2 + ultracode로 meetjyou backend의 보안 취약점, 성능 누수 지점, 컨벤션 위반을 찾은 뒤 정리해서 아티팩트로 보고해. 근본 원인을 분석하고 수정 계획 수립한 후 수정해줘"

## 시작 전에 합의한 것

- 이슈: dogGetDrunk/meetjyou-backend#418. PR 본문에 `Closes #418`
- 미션: `20261229-security-perf-convention-mission` v1
- 바꿀 곳: 위 정리 대상, `convention` 테스트, `src/dockerTest` 칼럼 폭 검사, `CLAUDE.md`
- 상세 근거(코드 위치, 수정 부작용, 재현 테스트)는 푸시되지 않는 로컬 폴더 `/Users/serendipity/projects/meetjyou-backend/.git/private-audit-20261229` 에 있음. 레포가 공개라 재현 방법은 intent, spec, 커밋, PR, 테스트 이름에 적지 않고 고친 뒤의 동작만 적음
- 고치기 전에 실패하는 테스트로 문제를 먼저 재현함
- DB 마이그레이션은 예정 없음. 필요해지면 사람에게 먼저 확인받음
- 공유 인터페이스는 새로 정하지 않음. `ErrorResponse` 와 `ErrorCode` 는 지금 것을 씀

### 맡은 기준

- G13: 아래 "컨벤션 정리 대상"을 고치고, 칼럼 길이, 유니크 제약 이름, 한국어 주석, 반복문 안 저장소 호출을 자동 검사가 막음. 각 검사는 고친 위반을 되돌리면 실패함

### 지킬 것과 경계

- 정리 대상 목록은 미션 문서의 "컨벤션 정리 대상"
- 엔티티 제약을 더해 잠긴 수용 테스트가 깨지면 고치지 않고 사람 결정으로 올림
