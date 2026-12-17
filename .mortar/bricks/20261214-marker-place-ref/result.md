# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 여행계획서 마커가 가게(소상공인)나 관광지(관광공사)를 가리킬 수 있게 됨. 앱은 마커 응답의 가게 요약(`placeDetail`)으로 동행 일정의 각 여행지 행에 도로명 주소와 영업 여부를 보여줄 수 있음
- 마커를 돌려주는 10개 경로(계획서 조회, 마커 조회, 생성, 같은 키 재요청, 교체, 관리자 목록, 파티 계획서, 모집글 상세, 파티 상세 스냅샷, 종료 스냅샷)가 모두 같은 장소 정보를 줌을 HTTP 통합 테스트로 확인
- 사람 결정대로 모집글 목록 4곳(전체, 파티장별, 내 모집글, 프로필)은 마커를 빈 목록으로 줌
- 마커 수가 늘어도 가게 조회 쿼리가 늘지 않음을 읽기, 쓰기, 위임, 종료 경로에서 SQL 문 수로 확인

## 변경 내용

- 스키마: 마커에 `place_id`(가게 FK)와 `tour_content_id` 추가, 둘 중 하나만(CHECK, V58). 종료 스냅샷 칸 `party.plan_snapshot` 을 `TEXT` 에서 `MEDIUMTEXT` 로(V59, 마커 200개와 가게 요약이 64KB를 넘어 종료가 500이 되던 문제)
- 요청: `CreateMarkerRequest` 에 선택 칸 `placeId`, `tourContentId`. 대표 여행지와 같은 검증(둘 다, 없는 가게, 형식이 틀린 관광지 id는 400), 지역 검사 없음. 목록 전체의 가게를 한 쿼리로 읽음(`TravelDestinationResolver.resolveRefs`, `MarkerFactory`). 교체는 검증을 삭제보다 먼저 해 거절 시 기존 마커가 그대로
- 응답: `MarkerResponse` 에 `placeDetail`(가게 요약), `tourContentId`. 이 변경 전 모양으로 저장된 스냅샷도 기본값으로 읽힘
- 위임 사본: 새 파티장 사본의 마커가 같은 가게와 관광지를 가리킴(`PlanCopy.forNewHost` 의 `placeOf`, `placeRepository::getReferenceById`)
- 모집글 목록: 마커 조회(`findAllByPlan_UuidIn`)를 없애고 목록 응답의 `plan.markers` 를 빈 목록으로
- 문서: ADR-0004 개정(관광공사 id만 저장하는 대상에 마커 추가, 테이블 목록, 개정 이력), `.claude/rules/place.md`(마커 절), `.claude/rules/post-plan.md`(목록 마커 규칙, 스냅샷 칸), Swagger 설명
- 줄 번호 참조 검사(`LineReferenceConventionTest`)가 시점 기록인 브릭 폴더 `.mortar/bricks/` 를 예외로 둠(사람 결정)
- 테스트 수(base와 비교, 없으면 0): 추가 7, 고침 12, 합침 0, 삭제 0
  - 추가: `MarkerPlaceRefIntegrationTest` 4(10개 경로와 목록, 쓰기 문 수, 읽기 문 수, 위임과 종료 문 수), `PlanSnapshotSizeDockerTest` 1, `PlanCopyTest` 1(사본 장소 참조), `LineReferenceConventionTest` 1(브릭 폴더 예외 예시)
  - 고침: `PlanPartyWindowIntegrationTest` 2(목록 문 수의 마커 단언을 빈 목록으로, 옛 스냅샷의 새 칸 null), `GetAllPostsPlanResolutionTest` 2(목록 마커 빈 목록, 종료 파티 목록), `MarkerInputValidationIntegrationTest` 2(생성과 교체 거절에 장소 참조 위반 4종), `TourContentRefSchemaDockerTest` 5(검사 표에 `marker` 추가), `LineReferenceConventionTest` 1(예외 목록)
  - 생성자 인자만 맞춘 테스트(검사 변화 없음, 수에 넣지 않음): `MarkerServiceTest`, `MarkerReplaceLockDockerTest`, `WithdrawalPartyExitFreshReadDockerTest`, `WithdrawalApproveRaceDockerTest`
- 테스트가 결함을 잡는지 변형으로 확인: 위임 사본에서 장소 참조를 빼면 `PlanCopyTest` 와 위임 통합 테스트가 실패, V59를 빼면 `PlanSnapshotSizeDockerTest` 가 "Data too long for column 'plan_snapshot'"으로 실패

## 비평 결정

- 1라운드, 6건: 수용 5, 기각-오판 1
  - 쓰기 경로 측정을 "SQL 문 수 차이 = 마커 행 쓰기 수 차이"로 정의(C-r1-01), 시험 데이터를 마커마다 다른 가게로(C-r1-02)
  - 종료 스냅샷 칸이 마커 200개를 못 담는 문제: 사람 결정으로 `MEDIUMTEXT` 로 넓힘(C-r1-03, 민석 "그렇게 진행해")
  - 마커 잠금 쿼리가 가게를 잠근다는 지적은 기각-오판: 잠금은 계획서 행 하나뿐(C-r1-04)
  - 알림 3건 요구사항(C-r1-05), ADR 바꿀 문장 체크리스트(C-r1-06)

## 구현 후 검증

- 1라운드(커밋 `4aaf074`): 1건 수용. 위임 사본이 spec과 다른 방식으로 가게를 찾고 기록이 없었음(동작 차이 없음). 코드를 spec대로 되돌리고, 같은 종류로 spec의 낡은 문장 2곳도 고침(V-r1-01)
- 2라운드(커밋 `e644307`): V-r1-01 종결, `No defects found.`
- 3라운드(커밋 `27d5ea7`, 줄 번호 검사 예외 변경 뒤): `No defects found.`
- 실행 실패와 재시도: 없음. 검증자는 같은 벤더(claude-opus-5-5)

## gate 근거

- 최종 gate 통과: 실행 `20261214T062848Z-24bbc478`, 2026-12-14T06:28:48Z 시작, 156.6초, 커밋 `be2824a`(`./gradlew test build`, 테스트 1,307개 실패 0, detekt와 컨벤션 검사 통과). 재사용 아님(테스트 실행)
- PR CI 1차 실패 뒤 최종 gate 통과: 실행 `20261214T064909Z-275f1716`, 2026-12-14T06:49:09Z 시작, 20.4초, 커밋 `2eeae5c`(바뀐 것은 dockerTest 소스뿐이라 `test`, `build` 작업은 최신 상태로 통과). 검증 상한 뒤 코드 변경은 사람 승인(민석, "승인, 푸시해서 CI로 확인 (추천)")
- PR CI 1차 실패: 새 스펙 `PlanSnapshotSizeDockerTest` 가 앱 기본 커넥션 풀(유휴 50개)로 Spring 컨텍스트를 하나 더 띄워 공유 MySQL(max_connections 500)이 모자람. 뒤쪽 스펙 19개가 Flyway 연결 단계에서 `SQLNonTransientConnectionException` 으로 실패(단언 실패 없음). 다른 dockerTest 스펙처럼 풀을 2로 제한해 고침. 같은 종류 점검: 이 브릭이 새로 띄운 dockerTest 컨텍스트는 이것 하나
- 로컬 dockerTest 재실행은 근거로 못 씀: 다른 세션의 측정용 MySQL 컨테이너가 같은 4GB Docker VM에 있어 실행 중간에 공유 MySQL이 내려감(`Connection refused`). PR CI가 확인 수단
- 중간 실패와 원인(모두 해결)
  - detekt: 기준선에 얼린 항목(`Marker` 생성자 인자 수, 밑줄 메서드 이름)의 서명이 바뀌어 새 위반. 기준선 추가 금지라 설계를 바꿈(아래 핵심 결정)
  - 컴파일: JPA 엔티티 속성은 열려 있어 `private set` 불가 → `protected set`
  - 줄 번호 참조 검사: 브릭 폴더의 검증 보고서(`path:line` 인용, 수정 불가)를 검사 → 사람 결정으로 브릭 폴더 예외
- MySQL 테스트(dockerTest, gate 밖)는 직접 실행: `PlanSnapshotSizeDockerTest`, `TourContentRefSchemaDockerTest`(8), `MarkerReplaceLockDockerTest`, `WithdrawalPartyExitFreshReadDockerTest`(3), `WithdrawalApproveRaceDockerTest`(2) 통과

## 핵심 결정과 기각한 대안

- 참조 방식: 대표 여행지와 같은 구조(가게 FK + 관광공사 id, 둘 중 하나) 채택. 기각: 출처와 외부 id 한 쌍으로 통일(가게 FK 무결성과 기존 배치 로딩을 잃음), 앱이 받은 주소를 마커에 저장(관광공사 결과 저장 금지, ADR-0004)
- 가게 조회: 별도 `MarkerPlaceResolver` 대신 `TravelDestinationResolver.resolveRefs` + 상태 없는 `MarkerFactory`. 근거: `PlanService` 생성자에 의존성을 더하면 기준선의 인자 수 항목이 바뀜, 검증 규칙이 이미 그 클래스에 있음
- 마커 읽기의 가게 조인(`@EntityGraph`) 대신 전역 배치 페치(`default_batch_fetch_size: 100`)에 맡김. 근거: 조인을 붙이면 기준선의 메서드 이름 항목 서명이 바뀌고, 이름을 바꾸면 호출 29곳(15개 파일)이 바뀜. 비용은 가게 100개당 쿼리 1개, 마커 수에 따라 늘지 않음을 변형 시험으로 확인
- 목록 마커 제거: 사람 결정(목록에는 마커를 보이지 않고 계획서 화면에서만). 기각: 목록에도 가게 요약을 붙임(목록 응답이 커지고 앱은 목록의 계획서를 탭 표시 여부에만 씀)

## 남은 후속 작업

- iOS: 요청에 장소 id 싣기, 동행 일정 행에 주소와 영업 여부 표시, 목록의 빈 마커 확인 → [Meetjyou_iOS#12](https://github.com/dogGetDrunk/Meetjyou_iOS/issues/12)
- 팀 안건 2개(노션 작업 270 "팀과 프론트 확인"에 추가): 관광지 마커 주소 표시 방법, 모집글 목록에 마커를 다시 보일지
- 머지 = 운영 배포 + Flyway V58, V59 적용. 운영 마커 0건, 종료 파티 0건(12/14 확인)이라 이관 없음. V59는 `party` 테이블 복사(행이 적음)
- 이 변경 전부터 있던 위험: 마커 메모를 채운 큰 계획서는 TEXT 칸에서도 종료가 실패할 수 있었음. V59로 함께 해소
