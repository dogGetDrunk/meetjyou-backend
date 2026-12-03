# Intent

> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 저장 칸 `party.destination`, `plan.destination` 은 `VARCHAR(50)`(V1)
- 파티 생성(`CreatePartyRequest.location`)과 파티 정보 수정(`UpdatePartyInfoRequest.location`)은 길이 제한 없음, 계획서 생성과 수정(`CreatePlanRequest`, `UpdatePlanRequest` 의 `location`)은 `@Size(max = 100)`
- 50자를 넘는 여행지는 검증을 통과한 뒤 저장에서 `DataIntegrityViolationException` → `GlobalExceptionHandler` 의 미매핑 경로 → 500
- 계획서 지도 중심 좌표 `centerLat`, `centerLng` 도 범위 검사 없음. 저장 칸은 `DECIMAL(10,8)`, `DECIMAL(11,8)` 이라 절댓값 100(위도), 1000(경도) 이상이면 같은 500
- 잘못된 입력이 500으로 나가 클라이언트가 고칠 수 있는 오류인지 알 수 없고, 서버 오류 알림도 잘못 울림

## 근본 원인과 구조적 선택지

- 근본 원인: 요청 검증의 한도가 저장 칸 크기에서 나오지 않고 DTO마다 따로 적혀 있음(파티 2곳은 빠짐, 계획서 2곳은 100). 저장 칸과 어긋나도 잡아 주는 곳이 없음
- S 크기라 선택지 비교 생략. 여행지 길이 한도를 상수 하나로 두고 네 DTO가 같이 쓰게 하며, 좌표는 마커 좌표가 이미 쓰는 범위 상수를 공유

## 의도

- 여행지 50자 초과와 범위 밖 중심 좌표를 요청 검증에서 400으로 거절. 저장 칸은 그대로 둠

## 포함 범위

- `CreatePartyRequest`, `UpdatePartyInfoRequest`, `CreatePlanRequest`, `UpdatePlanRequest` 의 `location` 에 최대 50자 제한(상수 하나 공유)
- `CreatePlanRequest`, `UpdatePlanRequest` 의 `centerLat` 을 -90 이상 90 이하, `centerLng` 를 -180 이상 180 이하로 제한(마커 `CreateMarkerRequest` 와 같은 범위 상수)
- 경계값 테스트(50자 통과, 51자 거절, 좌표 경계 통과와 초과 거절) 및 API 수준에서 400 확인

## 제외 범위

- 저장 칸 길이 변경(마이그레이션 없음). 사용자 결정: 50자를 넘는 여행지는 없다고 보고 문제가 생기면 그때 수정
- `itin_*` TIMESTAMP 의 2038년 문제(저장 형식 변경)
- 모집글 `location`(V51에서 삭제되어 해당 없음)
- 미매핑 `DataIntegrityViolationException` 을 400으로 바꾸는 일반 처리(원인이 입력인지 서버인지 구분 못 함, 500 유지)
- 기존 저장 데이터 정리(저장 칸이 50이라 50자 초과 데이터는 존재할 수 없음)

## 성공 기준

- 네 API(파티 생성, 파티 정보 수정, 계획서 생성, 계획서 수정)에서 여행지 50자는 통과, 51자는 400
- 계획서 생성과 수정에서 `centerLat` -90, 90 과 `centerLng` -180, 180 은 통과, 그 범위를 넘으면 400
- 여행지 길이 한도가 코드에 한 곳(상수)만 존재
- `./gradlew test` 전체 통과(`agent-pipeline gate`)

## 요청 원문과 다른 점

- 없음

## 작업 크기

S — 요청 DTO 4개의 검증 어노테이션과 상수 추가, 동작 변화는 500 → 400 뿐

## 출처

- 노션 태스크: https://app.notion.com/p/42b56d9a97d98106938ce532f136b815
- GitHub 이슈: dogGetDrunk/meetjyou-backend#300
