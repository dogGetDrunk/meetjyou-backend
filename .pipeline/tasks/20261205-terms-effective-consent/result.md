# 결과

## 결과 요약

- 미래 시행일로 약관을 게시하면 시행 전까지 동의 변경이 사용자가 본 적 없는 새 버전에 기록되고, 목록과 가입 필수 검증에서 그 타입이 사라지던 결함을 고침
- 원인: `status = ACTIVE` 가 "최근 게시"와 "시행 중" 두 뜻으로 쓰였음 → 현재 버전을 시행일 하나로 계산하고 status는 조회에 쓰지 않음(status 삭제 1단계)
- 마이그레이션 없음, 게시의 status 쓰기 유지 → 이 배포는 이전 이미지로 롤백해도 안전

## 변경 내용

- 현재 버전 = 타입별 `effectiveAt <= now` 중 시행일이 가장 늦은 행(같으면 id가 큰 행), 시행일이 되면 작업 없이 전환
  - 저장소: `findCurrentTerms(now)`(JPQL `NOT EXISTS`), 타입별 현재 버전 조회, 이전 버전 존재 조회 추가 / status 기반 조회 3개 삭제
  - 약관 목록, 가입 필수 동의 검증, 마케팅 동의 변경 기록, 본문 URL(현재와 시행 예정은 발급, 밀려난 버전은 400), 재동의 재발송 자격(현재 시행 중이고 이전 버전이 있을 때만)을 이 규칙으로 전환
- 게시: 명시한 `effectiveAt` 이 현재 버전보다 이르면 400 `TERMS_EFFECTIVE_AT_BEFORE_CURRENT`
  - OCI 본문 복사 전 짧은 읽기 전용 트랜잭션에서 검사(거부 시 OCI 사본, DB 저장, 재동의 이벤트 모두 없음), 경합 대비 쓰기 트랜잭션에서 한 번 더
  - 그 조회가 OCI 호출 동안 커넥션을 잡지 않게 `POST /api/v1/terms` 를 open-in-view에서 제외
  - 시행일을 생략한 즉시 게시는 검사하지 않음(정의상 현재 버전보다 이를 수 없음, 초 단위 절삭 때문에 같은 초의 현재 버전보다 몇 ms 이르게 보여 400이 나던 것을 구현 중 발견)
- 재발송 자격 판단은 행 잠금이 트랜잭션의 첫 조회라는 불변식에 기댐(코드 주석, 순서 테스트로 고정)
- `.claude/rules/terms.md` 갱신: 현재 버전 규칙, status 조회 금지(쓰기는 롤백 호환용), 2단계 후속
- 테스트 수(base와 비교): 추가 8, 고침 6, 합침 0, 삭제 0
  - 추가: `TermsEffectiveVersionIntegrationTest` 3(시행 전 이전 버전 유지, 시행 후 자동 전환, 같은 시행일 tie-break), `TermsServiceTest` 5(이른 시행일 거부, 같은 시행일 허용, 본문 URL 현재/예정/밀려난 버전)
  - 고침: `TermsServiceTest` 동의 기록 2(stub 교체), `TermsReconsentBroadcastApiIntegrationTest` 2(부적격 사례를 시각 기반으로, 고정 시각 테스트의 조회 순서), `OpenInViewExclusionTest` 1(제외 경로에 약관 게시), `ErrorCodeStatusTest` 1(새 코드 400)
- red 확인: 새 통합 테스트를 base 코드에서 돌리면 "시행 전 이전 버전 유지"와 "같은 시행일 tie-break"가 실패, 새 코드에서 통과("시행 후 자동 전환"은 결함 재현이 아닌 동작 고정이라 base에서도 통과)
- REQ-003 확인(`grep -rnE "TermsStatus|\.status\b|t\.status|status =" src/main/java/.../terms`, 재발송, `UserService`): 남은 참조는 `TermsStatus` 선언, `Terms.status` 필드, 게시의 이전 ACTIVE 행 조회와 INACTIVE 쓰기(`TermsService.kt:222`, `:277`, `TermsRepository.findByTypeAndStatus`)뿐. 재발송의 `.status` 1건은 사용자 상태. `terms` 밖에서 `TermsStatus` 를 참조하는 프로덕션 코드 없음
- 마이그레이션: `git diff origin/main --stat -- src/main/resources/db/migration` 비어 있음

## 비평 결정

- 1라운드(같은 vendor Claude 모델, 다른 vendor 없음), 7건 모두 수용
  - C-r1-01 재발송 판단의 스냅샷 신선도: 잠금이 첫 조회라는 불변식 명시, 순서 테스트로 고정(Docker 경합 테스트는 추가 안 함)
  - C-r1-02 삭제 메서드를 쓰던 기존 테스트를 "고침"으로 명시
  - C-r1-03 같은 시행일 tie-break 테스트 추가
  - C-r1-04 status 참조 grep 패턴과 예외 명시
  - C-r1-05 운영 데이터 전제 확인 SQL과 실패 시 머지 중단 분기
  - C-r1-06 성공 기준 4 "아무것도 저장되지 않음"에 OCI 사본 포함(사람 결정 "OCI 복사도 막기") → 검사를 OCI 복사 앞으로
  - C-r1-07 2단계 후속 기록

## 구현 후 검증

- 1라운드(`b60db8d`): 1건 V-r1-01 수용. 새 에러 메시지가 확정 인터페이스 문구와 다름(줄 길이 정리 중 줄임) → 문구 복구와 메시지 고정 테스트
- 2라운드(`c812730`): V-r1-01 종결, No defects found.
- 실행 실패와 재시도: 없음. 2라운드 dispatch가 한 번 거부됨(실수로 커밋한 `.kotlin/sessions/*.salive` 가 작업 트리에서 지워진 상태) → 그 파일을 커밋에서 제거하고 재실행

## gate 근거

- 최종 gate `20261205T064939Z-0c7df350`: 2026-12-05T06:49:39Z, 3.8초, 커밋 `c812730`, `./gradlew test build`, 종료 0, 재사용 아님
  - Gradle이 직전 실행과 소스가 같아 테스트 태스크를 up-to-date로 건너뜀. 실제 테스트 실행은 직전 gate `20261205T064617Z-fc769f8c`(06:46:17Z, 145.2초, 커밋 `346db10`, 통과). 두 커밋 차이는 잘못 커밋된 `.kotlin` 세션 파일 제거뿐
- `./gradlew dockerTest`(gate 밖, 직접 실행): 커밋 `b60db8d`, BUILD SUCCESSFUL 5분 6초, 205개 테스트 통과, 스킵 0, 실패 0(`TermsPublishConcurrencyDockerTest`, `BroadcastConcurrencyDockerTest` 포함). 이후 코드 변경은 에러 메시지 문구뿐

## 운영 데이터 전제 확인

- 전제: 운영 `terms` 에 `DRAFT` 행이 없고, 새 규칙의 타입별 현재 버전이 지금 ACTIVE 행(그 ACTIVE가 미래 시행일이면 그 직전 행)과 같음
- 확인: 통과(2026-12-05, damiannlee가 운영 DB에서 실행)
  - 새 규칙의 현재 버전 5행 = ACTIVE 5행(id 1~5, 타입별 v1.0, 시행 2026-04-11 11:14:43)
  - `SELECT COUNT(*) FROM terms` = 5 → ACTIVE 외 행(DRAFT, INACTIVE, 미래 시행일)이 없음. spec의 DRAFT 개수 쿼리는 이 전체 개수로 대신함

## 핵심 결정과 기각한 대안

- 현재 버전을 시행일로 계산(Mastodon 방식)하고 status를 2단계로 제거
  - 기각: 예약 상태 + 매분 승격 작업(상태와 작업이 늘고 최대 1분 지연), 예약 상태 + 조회 때 계산(상태가 두 뜻으로 남음), 미래 시행일 금지(시행 7일/30일 전 사전 고지 흐름을 잃음)
  - 기각: status 한 번에 삭제(롤백하면 옛 코드가 status 칼럼을 읽어 가입까지 500), 3단계 삭제(롤백은 늘 안전하지만 PR 3개와 마이그레이션 2개는 과함)
- 이른 시행일 검사를 OCI 복사 앞으로(사람 결정): 거부된 게시가 사본을 남기지 않게. 대가로 게시 경로가 open-in-view 제외 목록에 들어감
- 현재 버전 비교는 id가 아니라 uuid(저장 전 엔티티는 id가 모두 0)

## 남은 후속 작업

- 2단계 태스크(1단계 운영 안정 확인 뒤): 게시의 status 쓰기 중단, `status` 칼럼, 생성 칼럼 `active_type`, 유니크 인덱스 `uk_terms_active_type` 삭제 마이그레이션. 그 배포의 롤백은 앞으로 고친 배포만 가능. 그때 재발송 판단이 게시의 이전 행 UPDATE로도 직렬화되던 부분이 사라지므로 잠금 순서 불변식만으로 충분한지 다시 확인. 동시 게시 409도 함께 사라짐(두 게시가 순서대로 두 번 게시한 것과 같아짐)
- (검증 Follow-up) `TermsPublishConnectionIntegrationTest` 는 시행일 없이 게시하므로 현재 버전 조회가 실행되지 않음. 읽기 전용 트랜잭션은 열리므로 open-in-view 제외는 여전히 고정되지만, 시행일을 명시한 게시의 커넥션은 측정하는 테스트가 없음
- `.kotlin/` 이 `.gitignore` 에 없어 컴파일러 세션 파일이 `git add -A` 에 잡힘
