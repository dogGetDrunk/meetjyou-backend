# Spec

## 고정 인터페이스

- `TravelDestination.NAME_MAX_LENGTH = 50`(`place/TravelDestinationResolver.kt` 의 `TravelDestination` companion): 여행지 자유 입력 문자열(`party.destination`, `plan.destination`)의 최대 길이. 저장 칸 `VARCHAR(50)`(V1)과 같은 값
- 중심 좌표 범위는 마커와 같은 `CreateMarkerRequest.MIN_LAT`, `MAX_LAT`, `MIN_LNG`, `MAX_LNG` 재사용
- API 응답 형식 변화 없음. 거절은 기존 `MethodArgumentNotValidException` 경로의 400 `INVALID_INPUT_VALUE`

## 변경 파일

- `place/TravelDestinationResolver.kt`: `NAME_MAX_LENGTH` 추가
- `party/dto/CreatePartyRequest.kt`, `party/dto/UpdatePartyInfoRequest.kt`: `location` 에 `@Size(max = TravelDestination.NAME_MAX_LENGTH)`
- `plan/dto/CreatePlanRequest.kt`, `plan/dto/UpdatePlanRequest.kt`: `location` 의 `@Size(max = 100)` → 같은 상수, `centerLat`, `centerLng` 에 `@DecimalMin`, `@DecimalMax`
- `plan/dto/CreateMarkerRequest.kt`: 좌표 상수 주석에 계획서 중심 좌표도 쓴다는 점 추가
- `party/Party.kt`, `plan/Plan.kt`: `destination` 에 `@Column(length = TravelDestination.NAME_MAX_LENGTH)`. 운영은 `ddl-auto: none` 이라 영향 없고, H2 테스트 스키마(어노테이션으로 생성)가 MySQL과 같은 길이가 되어 저장 칸과 요청 검증이 어긋나면 테스트에서 드러남(근본 원인 대응)

## 요구사항

### REQ-001 여행지 50자 제한

- 요구사항: 파티 생성, 파티 정보 수정, 계획서 생성, 계획서 수정의 `location` 최대 50자. 한도는 상수 하나
- 수용 기준: 네 API에서 50자는 2xx이고 50자 그대로 저장, 51자는 400 `INVALID_INPUT_VALUE`. 코드에 여행지 길이 숫자는 `TravelDestination.NAME_MAX_LENGTH` 한 곳뿐
- 수용 테스트 ID: AT-001
- 테스트: `TravelDestinationApiIntegrationTest` 에 새 테스트 `AT-001` 추가. 이 클래스가 이미 네 API의 요청 본문(`partyBody`, `planBody`)과 호출 헬퍼를 갖고 있어 같은 클래스에 둠. 새로 만드는 이유: 기존 테스트 중 50자 넘는 여행지를 보내는 것이 없고, 기존 `then` 에 섞으면 무관한 동작(지역 참조)과 한 테스트가 됨. 기존 코드에서 실패함(H2에서 51자가 2xx 또는 500)

### REQ-002 계획서 중심 좌표 범위

- 요구사항: 계획서 생성과 수정의 `centerLat` -90 이상 90 이하, `centerLng` -180 이상 180 이하
- 수용 기준: 생성과 수정 각각 `centerLat` ±90, `centerLng` ±180 은 2xx, `centerLat` 90.000001 과 -90.000001, `centerLng` 180.000001 과 -180.000001 은 400 `INVALID_INPUT_VALUE`
- 수용 테스트 ID: AT-002
- 테스트: `TravelDestinationApiIntegrationTest` 에 새 테스트 `AT-002` 추가. 이유: 계획서 중심 좌표의 범위를 확인하는 기존 테스트 없음(`MarkerRequestValidationTest`, `MarkerInputValidationIntegrationTest` 는 마커 좌표만). 기존 코드에서 실패함(범위 밖이 2xx)

### REQ-003 기존 동작 유지

- 수용 기준: `./gradlew test` 전체 통과(기존 여행지와 좌표 사용 테스트 포함)
- 수용 테스트 ID: AT-003
- 테스트: 기존 테스트 그대로(`agent-pipeline gate`)
