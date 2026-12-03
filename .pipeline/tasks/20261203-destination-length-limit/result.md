# 결과

## 결과 요약

- 파티 생성과 정보 수정, 계획서 생성과 수정에서 51자 이상 여행지가 저장 단계 500 대신 요청 검증 400 `INVALID_INPUT_VALUE`
- 계획서 중심 좌표 범위 밖(위도 ±90, 경도 ±180 초과)도 500 대신 400
- 저장 칸(`VARCHAR(50)`, `DECIMAL(10,8)`, `DECIMAL(11,8)`)은 그대로

## 변경 내용

- `TravelDestination.NAME_MAX_LENGTH = 50` 추가(여행지 자유 입력 길이 한도의 유일한 정의)
- `CreatePartyRequest`, `UpdatePartyInfoRequest`: `location` 에 `@Size(max = NAME_MAX_LENGTH)`(기존 제한 없음)
- `CreatePlanRequest`, `UpdatePlanRequest`: `location` 의 `@Size(max = 100)` → `NAME_MAX_LENGTH`, `centerLat`, `centerLng` 에 마커와 같은 `@DecimalMin`, `@DecimalMax`(`CreateMarkerRequest` 상수 재사용)
- `TravelDestinationApiIntegrationTest` 에 AT-001(파티 2개 API, 계획서 2개 API 각각 50자 저장, 51자 400), AT-002(계획서 생성과 수정의 좌표 경계 통과, 경계 밖 4가지 400) 추가
- 새 테스트 3개 모두 수정 전 코드(상수만 둔 상태)에서 실패, 수정 후 통과 확인
- 테스트 수(base와 비교, 없으면 0): 추가 3, 고침 0, 합침 0, 삭제 0

## 비평 결정

- S 태스크라 비평 생략

## 구현 후 검증

- S 태스크라 구현 후 검증 생략

## gate 근거

- 최종: gate run `20261203T140702Z-8c69d54f`, 2026-12-03T14:07:02Z 시작, 118.1초, commit `42d9f194e710b191de502a369f02fbb7c5b2dd05`(base `3133d96` 병합 후), 재사용 아님, exit 0. `./gradlew test build` 1076개 테스트, 실패 0, 건너뜀 0, detekt 통과
- 이전 run(모두 exit 0, 다른 레인 머지로 base가 움직여 병합 후 다시 실행): `20261203T132857Z-11937456`(base `967d208`, 1073개), `20261203T134500Z-e1a55e3a`(base `ca038cd`, 1074개), `20261203T135901Z-ba55ce13`(base `879f86f`, 문서만 바뀌어 Gradle up-to-date). 첫 run `20261203T132432Z-423fb383` 은 테스트 통과 후 base 이동으로 거절
- PR CI `build-and-test` 통과

## 핵심 결정과 기각한 대안

- 저장 칸을 늘리지 않고 요청을 50자로 맞춤(사용자 결정). 기각: `VARCHAR` 확장 마이그레이션(근거가 되는 길이 정책이 없고 여행지는 검색 결과에서 고르는 값)
- 계획서 한도를 100 → 50으로 좁힘: 51~100자는 이미 500으로 실패하던 입력이라 정상 동작하던 요청 중 새로 막히는 것은 없음
- 좌표 범위는 저장 칸 한계(±99, ±999)가 아니라 지리 범위(±90, ±180). 마커와 같은 기준
- `Party.destination`, `Plan.destination` 에 `@Column(length = NAME_MAX_LENGTH)` 를 붙여 H2 테스트 스키마를 MySQL과 맞추려 했으나 철회. `Plan` 생성자의 detekt `LongParameterList` 기존 발견이 baseline에 생성자 원문으로 고정돼 있어 새 발견으로 잡힘. 기각: baseline 항목 수정(고정 baseline 변경), 생성자 재구성(범위 이탈)
- 미매핑 `DataIntegrityViolationException` 을 일괄 400으로 바꾸지 않음: 입력 탓과 서버 탓을 구분 못 함

## 남은 후속 작업

- H2 테스트 스키마의 `destination` 은 여전히 `VARCHAR(255)`: 앞으로 요청 검증과 저장 칸이 다시 어긋나도 H2 테스트로는 잡히지 않음(MySQL `dockerTest` 에서만). 필요하면 `Plan` 생성자 정리와 함께 별도 작업
- 앱(클라이언트) 쪽 여행지 입력에 50자 제한이 없다면 맞춰 두면 좋음(서버는 이제 400으로 알려 줌)
