# Spec

## 공통 규칙: 현재 버전

- 타입 T의 현재 버전(시각 now) = `type = T AND effectiveAt <= now` 인 행 중 `effectiveAt` 최대, 같으면 `id` 최대
- 시행 예정 버전 = `effectiveAt > now`
- 밀려난 버전 = `effectiveAt <= now` 이면서 현재 버전이 아닌 것
- 조회는 `status` 를 조건으로 쓰지 않음. `status` 는 롤백 호환을 위한 쓰기 전용 값(게시가 이전 ACTIVE 행을 INACTIVE로, 새 행을 ACTIVE로 저장). `DRAFT` 는 코드가 쓰지 않는 값으로, 열거형은 행 로딩 호환을 위해 유지
- 전제(미확인, 머지 전 사람 확인): 운영 `terms` 에 `DRAFT` 행이 없고, 타입마다 위 규칙의 현재 버전이 지금 ACTIVE 행이거나 그 ACTIVE 행이 시행 예정인 경우의 직전 버전임(수동으로 내린 INACTIVE 행이나 이른 시행일로 게시돼 밀린 행이 현재 버전으로 되살아나지 않음)
  - 확인 SQL(읽기 전용, 사람이 운영 DB에서 실행):
    ```sql
    SELECT COUNT(*) AS draft_rows FROM terms WHERE status = 'DRAFT';
    SELECT t.type, t.id, t.version, t.status, t.effective_at
    FROM terms t
    WHERE t.effective_at <= NOW()
      AND NOT EXISTS (SELECT 1 FROM terms t2 WHERE t2.type = t.type AND t2.effective_at <= NOW()
                      AND (t2.effective_at > t.effective_at OR (t2.effective_at = t.effective_at AND t2.id > t.id)));
    SELECT type, id, version, status, effective_at FROM terms WHERE status = 'ACTIVE';
    ```
    통과 = `draft_rows = 0`, 두 번째 결과(새 규칙의 현재 버전)의 각 행이 세 번째 결과의 ACTIVE 행이거나, 그 타입의 ACTIVE 행이 미래 시행일일 때 그 직전 행
  - 기록: 결과 요약을 `result.md` 에
  - 실패 시: 데이터 보정은 intent 범위 밖(마이그레이션 없음)이므로 머지를 멈추고 사람 결정 게이트

## 요구사항

### REQ-001 시행 전 기간에는 이전 버전이 현재

- 요구사항: 미래 시행일 버전을 게시한 뒤 시행 전까지 약관 목록, 가입 필수 동의 검증, 마케팅 동의 변경 기록이 이전 버전을 가리킴
- 수용 기준
  - `GET /api/v1/terms/active` 응답에 그 타입의 이전 버전 uuid가 있고 새 버전 uuid는 없음
  - 가입 검증: 이전 버전 uuid로 동의하면 통과, 새 버전 uuid로 동의하면 `InvalidTermsAgreementException`, 그 타입이 필수인데 빠지면 `MissingRequiredTermsAgreementException`
  - `recordConsentChange` 가 이전 버전 행에 `user_terms` 를 기록
- 수용 테스트 ID: AT-001
- 테스트: 새 테스트 `TermsEffectiveVersionIntegrationTest`(SpringBootTest + H2). 게시 API(본문 생성기는 MockBean)로 미래 시행일 버전을 게시한 뒤 실제 DB 상태(이전 행 INACTIVE, 새 행 ACTIVE + 미래 시행일)에서 세 경로를 확인. 기존 테스트는 목록, 가입 검증, 동의 기록을 DB와 시각 조건으로 확인하지 않음(`TermsControllerTest` 는 서비스 mock, `TermsServiceTest` 에는 목록과 가입 검증 테스트가 없고 동의 기록은 저장소 mock)
- 같은 클래스에 tie-break 테스트 추가(C-r1-03): 한 타입에 시행일이 같은 과거 두 행이면 목록은 id 큰 쪽만, 가입 검증은 그 uuid만 통과(작은 쪽은 `InvalidTermsAgreementException`), 동의 기록도 그 행에
- 고침(C-r1-02): `TermsServiceTest` 의 `recordConsentChange` when 2건("이전 동의 이력이 없고", "ACTIVE 약관이 존재하지 않으면")은 `findByTypeAndStatus` stub을 현재 버전 조회 stub으로 교체, 검사 내용은 그대로

### REQ-002 시행 시각이 지나면 작업 없이 새 버전으로 전환

- 요구사항: 별도 작업 없이 시행 시각 이후 조회부터 새 버전이 현재
- 수용 기준: REQ-001과 같은 게시 후 새 버전의 `effective_at` 을 과거로 옮기면(시간 경과 모사) 목록, 가입 검증, 동의 기록이 새 버전을 가리킴
- 수용 테스트 ID: AT-002
- 테스트: AT-001과 같은 새 클래스의 별도 테스트(기존 테스트로 확인 불가한 이유는 AT-001과 같음)

### REQ-003 조회가 status를 조건으로 쓰지 않음

- 요구사항: 프로덕션 코드의 약관 조회는 status를 쓰지 않음. 예외: 게시가 INACTIVE로 바꿀 이전 ACTIVE 행을 찾는 조회(`findByTypeAndStatus`)
- 수용 기준
  - `TermsRepository.findActiveTerms`, `findRequiredActiveTerms`, `existsByTypeAndStatus` 삭제, 새 조회는 status 인자 없음
  - `findByTypeAndStatus` 호출처는 `TermsService.recordPublishedTerms` 하나
  - AT-001에서 이전 버전 행의 status가 INACTIVE인데도 현재 버전으로 쓰임(status를 읽으면 실패)
- 수용 테스트 ID: AT-003
- 테스트: AT-001 그대로(status와 시행일이 어긋나는 상태를 만듦) + 구현 후 자체 리뷰에서 아래 grep 결과를 `result.md` 에 기록(C-r1-04)
  - 패턴: `grep -rnE "TermsStatus|\.status\b|t\.status|status =" src/main/java` 중 약관(`terms` 패키지, `TermsReconsentBroadcaster`)과 약관을 다루는 다른 모듈
  - 허용 예외: `TermsStatus` 선언, `Terms.status` 필드 선언, `TermsService.recordPublishedTerms` 와 그 private 헬퍼의 이전 ACTIVE 행 조회와 INACTIVE 쓰기
  - 그 밖의 약관 status 참조가 0건이어야 통과

### REQ-004 현재 버전보다 이른 시행일 게시 거부

- 요구사항: 요청에 명시한 `effectiveAt` 이(생략한 즉시 게시는 검사 안 함, spec-changelog 참고) 그 타입 현재 버전의 `effectiveAt` 보다 이르면 400 `TERMS_EFFECTIVE_AT_BEFORE_CURRENT`, 약관 저장과 재동의 이벤트 없음. 같으면 허용(같은 시각이면 나중 저장이 현재)
- 비교 대상은 현재 버전만(시행 예정 버전보다 이른 것은 허용. Mastodon과 같음). 즉시 게시가 시행 예정 버전 때문에 막히지 않게 함
- 검사 위치(사람 결정 C-r1-06, "OCI 복사도 막기"): OCI 본문 읽기와 복사 전에 짧은 읽기 전용 트랜잭션으로 현재 버전을 조회해 검사 → 거부 시 OCI 호출, DB 저장, 재동의 이벤트 모두 없음. 경합(검사와 쓰기 사이 다른 게시) 대비 쓰기 트랜잭션 안에서 같은 검사를 한 번 더 함(그 경우만 사본이 남음)
- 그 DB 접근 때문에 `POST /api/v1/terms` 를 open-in-view에서 제외(`OpenInViewConfig.EXCLUDED_PATHS` 에 `/terms` 추가). 제외하지 않으면 검사 조회가 잡은 커넥션을 요청 끝까지 들고 OCI 호출을 함. `/terms` 패턴은 다른 약관 경로(`/terms/active`, `/terms/{uuid}/...`)와 겹치지 않음
- 수용 테스트 ID: AT-004
- 테스트
  - `TermsServiceTest` 의 `publishTerms` given에 when 2개 추가(이르면 예외, OCI 호출 없음, 저장 없음, 재동의 이벤트 없음 / 같으면 저장). 새 when이 필요한 이유: 기존 when은 시행일을 비교하지 않음
  - `ErrorCodeStatusTest` 표에 새 코드 400 추가(고침)
  - `TermsPublishConnectionIntegrationTest` 그대로: 검사 조회가 생긴 뒤에도 OCI 호출 중 트랜잭션 없음, 활성 커넥션 0을 확인(커넥션이 남으면 실패)
  - `OpenInViewExclusionTest`: 제외 경로 목록을 고정하는 테스트면 `/terms` 추가(고침)

### REQ-005 본문 URL: 현재와 예정은 발급, 밀려난 버전은 400

- 요구사항: `getTermsContentUrl` 이 status 대신 공통 규칙으로 판단. 시행 예정 또는 현재 버전이면 발급, 밀려난 버전이면 `InactiveTermsAccessException`(400 `INACTIVE_TERMS_ACCESS`, 기존 코드 유지)
- 수용 테스트 ID: AT-005
- 테스트: `TermsServiceTest` 에 `getTermsContentUrl` given 추가(현재 발급, 예정 발급, 밀려난 버전 예외). 기존 테스트에 이 메서드의 서비스 단위 테스트가 없음

### REQ-006 재발송 자격

- 요구사항: `TermsReconsentBroadcaster.validateResendable` 이 status 대신 공통 규칙으로 판단. 잠근 행이 지금(clock 기준) 그 타입의 현재 버전이고, 같은 타입에 그보다 이전 버전(다른 id, `effectiveAt <= 잠근 행의 effectiveAt`)이 있어야 함. 아니면 409 `TERMS_RECONSENT_NOT_APPLICABLE`
- 불변식(C-r1-01): `resend` 의 REQUIRES_NEW 트랜잭션에서 첫 조회는 `findByUuidForUpdate`, 현재 버전 조회와 이전 버전 조회는 그 뒤. InnoDB REPEATABLE READ의 스냅샷은 첫 비잠금 조회 때 생기므로, 잠금을 기다리는 동안 커밋된 게시를 현재 버전 조회가 봄. 코드 주석으로 남김
- 수용 테스트 ID: AT-006
- 테스트: `TermsReconsentBroadcastApiIntegrationTest`
  - "AT-005-2 resend uses current recipients and rejects duplicates": 그대로
  - "AT-005-2 each ineligible state is rejected": 고침. status 기반 사례(DRAFT, 같은 시각 INACTIVE)를 시각 기반 사례로 교체: 밀려난 버전(더 늦은 시행 버전이 있음), 시행 예정 버전(이전 버전 있음), 이전 버전 없는 현재 버전 2개(기존 AGE_OVER_14, MARKETING_SNS 유지). 시각 기반 밀려난 버전 사례가 기존 INACTIVE 사례의 검사를 대신함
  - "AT-005-2 fixed clock accepts equality and rejects one nanosecond later after lock": 고침. mock 저장소의 `existsByTypeAndStatus` 기대를 새 조회 메서드(현재 버전 조회, 이전 버전 존재 조회)로 교체, 경계(같은 시각 허용, 1ns 뒤 거부)는 유지, `verifyOrder` 는 잠금 → 현재 버전 조회 → 이전 버전 조회 → dedup 순서로 고정(C-r1-01 불변식)
  - `BroadcastConcurrencyDockerTest`: 그대로(같은 시각 old/new에서 new가 id로 현재)

### REQ-007 롤백 호환 유지

- 요구사항: 마이그레이션 추가 없음. 게시의 status 쓰기(이전 ACTIVE를 INACTIVE로 flush 후 새 ACTIVE 저장)와 동시 게시 409 유지
- 수용 테스트 ID: AT-007
- 테스트: `TermsServiceTest` "동일 타입의 기존 활성 약관이 있으면" 그대로, `TermsReconsentBroadcastApiIntegrationTest` "original publication sends even when effective in future" 그대로(이전 INACTIVE, 새 ACTIVE 확인), `TermsPublishConcurrencyDockerTest` 그대로, `git diff origin/main --stat -- src/main/resources/db/migration` 이 비어 있음을 `result.md` 에 기록

### REQ-008 빌드와 Docker 테스트

- 수용 기준: `agent-pipeline gate`(`./gradlew test build`) 통과, `./gradlew dockerTest` 통과(gate에 없으므로 직접 실행하고 출력 요약을 `result.md` 에)
- 수용 테스트 ID: AT-008

## 확정 인터페이스

### API 시그니처·DTO

- 엔드포인트와 DTO 변경 없음
- 새 `ErrorCode.TERMS_EFFECTIVE_AT_BEFORE_CURRENT(HttpStatus.BAD_REQUEST, "Terms effective date must not precede the current version")`, 예외 `TermsEffectiveAtBeforeCurrentException : InvalidInputException`
- 게시 API 설명(`@Operation`)에 "현재 시행 버전보다 이른 시행일은 400", 시행 예정 버전은 시행일에 자동으로 현재가 됨을 추가

### 저장소

- `TermsRepository`
  - 추가 `findCurrentTerms(now: Instant): List<Terms>`: 타입별 현재 버전, `ORDER BY required DESC, id ASC`(기존 목록 순서). JPQL `NOT EXISTS` 로 같은 타입의 더 늦은(시행일, 같으면 id) 시행 버전이 없는 행
  - 추가 `findFirstByTypeAndEffectiveAtLessThanEqualOrderByEffectiveAtDescIdDesc(type, now): Terms?`
  - 추가 `existsByTypeAndIdNotAndEffectiveAtLessThanEqual(type, id, effectiveAt): Boolean`
  - 삭제 `findActiveTerms`, `findRequiredActiveTerms`, `existsByTypeAndStatus`
- `TermsService`
  - `getAllActiveTerms`: `findCurrentTerms(now)`
  - `validateRequiredTermsAgreement`: `findCurrentTerms(now)` 한 번으로 "동의한 약관이 모두 현재 버전"과 "필수 현재 버전 누락 없음"을 검사(동의 uuid 조회 1회 + 현재 버전 조회 1회)
  - `recordConsentChange`: 현재 버전 조회, 없으면 `TermsNotFoundException`(기존과 같음)
  - `getTermsContentUrl`: REQ-005
  - `publishTerms`: OCI 호출 전 읽기 전용 트랜잭션으로 REQ-004 검사
  - `recordPublishedTerms`: REQ-004 재검사 추가, 나머지 그대로
- `OpenInViewConfig.EXCLUDED_PATHS`: `/terms` 추가

### DB 스키마

- 변경 없음

## 마일스톤

1. 저장소 조회와 서비스 전환(REQ-001~003, 005)
2. 게시 검증(REQ-004)
3. 재발송 자격(REQ-006)
4. `.claude/rules/terms.md` 갱신, 테스트, gate, dockerTest
5. `result.md` 남은 후속 작업에 2단계 기록(C-r1-07): status 쓰기 중단과 `status`, `active_type`, `uk_terms_active_type` 삭제 마이그레이션, 1단계 운영 안정 확인 뒤 착수, 그 배포의 롤백은 앞으로 고친 배포만 가능, 재발송 잠금 직렬화가 게시의 UPDATE에 기대는 부분 재검토. 운영 데이터 전제 확인 결과도 기록
