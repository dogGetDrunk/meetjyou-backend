# 결과

## 결과 요약

- 모집글 생성(`POST /posts`)과 수정(`PUT /posts/{postUuid}`) 응답에 `partyName`(그 모집글 파티의 이름)이 들어가, 조회 응답과 같은 대표 이름을 앱이 바로 쓸 수 있음
- 필드 추가만이라 기존 앱 호환 깨짐 없음, 마이그레이션 없음

## 변경 내용

- `post/dto/CreatePostResponse.kt`, `post/dto/UpdatePostResponse.kt`: `partyName: String` (= `post.party.name`) 추가, 위치는 조회 응답과 같은 `companionSpec` 뒤
- 생성 응답은 새 생성과 같은 `Idempotency-Key` 재요청(이미 만든 모집글 반환) 모두 `CreatePostResponse.of` 를 거쳐 함께 적용
- 테스트: 생성 단위 테스트(`CreatePostOnPartyTest` AT-002-1)와 수정 단위 테스트(`PostHostAuthorizationTest` AT-004-1)에 `partyName` 확인 추가
- 테스트 수(base와 비교, 없으면 0): 추가 0, 고침 2, 합침 0, 삭제 0

## 비평 결정

- S 태스크라 비평 생략(선택 사항)

## 구현 후 검증

- S 태스크라 생략(선택 사항)

## gate 근거

- 통과: gate run `20261205T165323Z-49272275` (2026-12-05T16:53:23Z UTC, 25.5초, 커밋 `63dcc065f6`), exit 0. Gradle 빌드 캐시가 같은 입력의 테스트 결과를 재사용해 짧음
- 캐시 없이 다시 실행한 `./gradlew test --rerun`(같은 커밋, 5분 8초): 1162개 통과, 실패 0, 건너뜀 0
- 앞선 실패 3건(같은 커밋)
  - `20261205T164550Z-7a21cb2f`, `20261205T164603Z-7e81380e`: 샌드박스 안 실행이라 Kotlin 컴파일러 임시 파일 쓰기 거부(`Operation not permitted`), 두 번째는 그 샌드박스에서 뜬 Gradle 데몬 재사용. 데몬 중지 후 샌드박스 밖 실행으로 해소
  - `20261205T164610Z-d346562f`(128.9초, 테스트 실패): 출력을 필터링해 원인 테스트를 남기지 못함. 같은 커밋에서 이후 전체 실행 2회(`./gradlew test`, `./gradlew test --rerun`)가 모두 1162개 통과라 간헐 실패로 추정(미확인)

## 에픽 기준 결과

- 에픽 `20261206-sprint103-fe-feedback` 버전 1
- G5 (전부 담당): 확인됨. 생성 응답 `response.partyName shouldBe party.name`, 수정 응답 `response.partyName shouldBe post.party.name` 단위 테스트 통과(위 gate 근거)

## 핵심 결정과 기각한 대안

- 두 DTO에 필드만 추가. 기각: 생성, 수정, 조회 응답 DTO 통합(근본 원인은 같은 필드를 세 DTO가 따로 나열하는 구조지만, S 범위를 넘고 응답마다 다른 필드가 있어 통합 이득이 작음)
- 테스트는 새로 만들지 않고 기존 생성, 수정 응답 테스트 두 곳에 확인 추가. 같은 키 재요청 경로는 같은 팩토리라 별도 테스트 없음

## 남은 후속 작업

- 프론트 공유 문서와 노션(에픽 메인 세션): FE-20 `수정 예정` 표시를 지우고 "`POST /posts`, `PUT /posts/{postUuid}` 응답에도 조회 응답과 같은 `partyName`(파티 이름, string, null 아님)이 들어감"으로 고쳐 씀
- 간헐 실패 1건(gate run `20261205T164610Z-d346562f`)의 원인 테스트 미확인. 기존 관측 중인 간헐 실패(채팅 통합 테스트 등)와 같은지 재발 시 확인
