# 약관 게시 경로 정리 (노션 251 #304, 노션 240 #231)

사용자 요청(2026-12-05): "노션에서 내 태스크 가져와서 병렬로 만들어줘" → 노션 내 할 일 중 남은 코드 작업인 리뷰 잔여 체크리스트(노션 251 = 이슈 #304, 노션 240 = 이슈 #231)를 원인별 6개 태스크로 묶어 병렬 등록하는 안에 "6개로 등록" 선택

## 항목 (2026-12-05 재확인, 모두 남아 있음)
- 게시된 본문 덮어쓰기: `TermsService.createContentUploadPar`(`TermsService.kt:171-174`)가 `existsByTypeAndVersion` 확인 없이 업로드 PAR 발급 → 이미 게시된 약관 본문을 ADMIN이 덮어쓸 수 있음. 다운로드(`getTermsContentUrl`, 50-75)는 `contentHash` 미검증 (#304)
- 동시 게시: `publishTerms`(177-208) 잠금 없이 확인 → 저장 → 이전 버전 대체. 유니크는 `uk_terms_type_version` 뿐이라 버전이 다른 동시 게시 두 건이면 ACTIVE 2행 → `findByTypeAndStatus`(`TermsRepository.kt:49`, 단건 반환) IncorrectResultSize → `recordConsentChange`(158) 전부 500 (#231)
- OCI 호출 중 트랜잭션 유지: `publishTerms` 의 `verifyContent`(186, OCI 호출)가 트랜잭션 안에서 실행 (#231)

## Agreed before launch
- 리뷰 잔여 16개 항목을 원인별 6개 태스크로 나눔(사용자 선택 "6개로 등록", 2026-12-05). 이 태스크는 아래 항목만 맡음, 다른 5개 태스크의 항목은 범위 밖
- 에픽 없이 독립 태스크(12/3 방식). 새 GitHub 이슈는 만들지 않고 체크리스트 이슈와 노션 작업만 연결
- 항목 상태는 2026-12-05 main(3175248)에서 재확인한 것. 착수 시 최신 base에서 한 번 더 확인
- 범위에서 뺀 항목(다른 태스크도 안 맡음): 탈퇴 정리 단일 트랜잭션 전원 롤백(실패 알림으로 빈도 확인 후 결정), 알림센터 받은 신청 읽음 범위(기획 확인 대기), 게시글 작성 중 계획서 삭제 500(이미 해결, PlanService detachPlan + 파티 행 잠금)
- 외부 호출은 트랜잭션 밖이 팀 결정(2026-11-25 OSIV, 외부 호출 결정)
- 운영 DB migration이 필요해지면 intent에 명시(머지가 운영 배포와 Flyway 적용)
