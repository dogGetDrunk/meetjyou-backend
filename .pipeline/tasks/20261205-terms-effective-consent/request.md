# 시행 전 약관 버전에 동의가 기록되는 문제

사용자 결정(2026-12-05, 20261205-terms-publish 태스크 세션): 미래 시행일 게시 시 시행 전까지 동의 변경이 사용자가 본 적 없는 새 버전에 기록되는 결함을 "별도 태스크로 등록" 선택

## 문제 (2026-12-05 main 3175248 기준)
- 미래 `effectiveAt` 로 게시하면 `publishTerms` 가 이전 버전을 즉시 INACTIVE로 바꾸고 새 버전은 ACTIVE + 미래 시행일
- 시행 전까지 `getAllActiveTerms` 는 그 타입을 목록에서 빼고(`effectiveAt <= now`), `recordConsentChange`(`TermsService.kt:158`)는 시행일을 보지 않고 ACTIVE 행에 동의를 기록 → 사용자가 본 적 없는 버전에 동의한 기록이 남음
- 필수 약관 검증도 그 기간에 해당 타입을 건너뜀(`.claude/rules/terms.md` 미해결 이슈)

## Agreed before launch
- 20261205-terms-publish 이후 착수: 그 태스크가 "타입당 ACTIVE 1건" DB 유니크 제약(운영 migration)을 추가함. 이 태스크는 새 버전을 ACTIVE 2건이 아니라 예약 같은 별도 상태로 두는 방향으로 그 제약과 충돌하지 않게 설계
- 에픽 없이 독립 태스크, 새 GitHub 이슈는 만들지 않음
