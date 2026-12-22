<!-- mortar:mission 20261222-dongheng v3 -->

# 미션: 파티 개념 제거와 동행(모집글 + 채팅) 이관 (3판)

- 미션 키: `20261222-dongheng`
- 오케스트레이터 브릭: `20261221-dongheng-migration`
- 출처: 12/21 주간 회의 결정, GitHub #390, #369, #368, #388, 노션 280, 278, 277. 목표 질문의 답은 같은 폴더의 `intent.md` 초안 `## 목표` 에 있음

## 3판에서 바뀐 것 (2판 → 3판)

- 운영 배포를 모으는 방법만 바뀜: 자동 배포를 끄는 대신 브릭의 PR을 main이 아니라 통합 브랜치 `integration/dongheng` 에 머지함 (사람 결정, 2026-12-22, 민석: "자동 배포 피하려면 main에 푸시 안 하면 되잖아")
- 기준, 브릭, 순서, 주인은 그대로

## 2판에서 바뀐 것 (1판 → 2판)

- 이유: 운영에 옮길 데이터가 없음. 2026-12-22 운영 조회(민석 실행)에서 파티 1개, 대기 신청 1건, 계획서 사본 0, 메시지 0이고, 이 파티에 모집글이 없고 `post.party_id` 가 NOT NULL이라 모집글도 0. 아직 운영 상태가 아님(사람 말: "지금은 운영 상태가 아니기 때문에 파티 관련 데이터 있는지 확인해보고 그냥 지우면 될 것 같아"). 옛 파티 경로는 프론트를 배려해 남긴 껍데기라 껍데기만을 위한 데이터 칸을 새로 만들지 않음(예외 하나: 옛 경로가 모집글을 찾는 옛 파티 uuid 칸, G10)
- 바뀐 기준: G1, G2, G3, G10. 그대로: G4~G9, 기준 id와 주인 브릭, 브릭 5개와 그 키
- data-move는 데이터를 복사하지 않고 옛 테이블과 칸을 바로 지움(#388 포함). contract에는 옛 파티 이미지 정리만 남음
- 운영 배포를 모음: 브릭마다 배포하지 않고 미션의 브릭이 모두 머지된 뒤 한 번에 배포 (사람 결정, 2026-12-22: "운영 배포는 모아서 이 미션이 끝나고 난 다음 진행해")
- 변경안: 멤버 브릭 `20261222-companion-data-move` 의 `mission-v2-proposal.md`, 승인 2026-12-22 민석

## 해결할 문제

- 배경: 12/21 회의에서 '파티'를 없애고 모집글을 메인 개념으로 하기로 함. 모집글과 그 채팅방을 묶어 '동행'이라 부르고, 동행은 이름일 뿐 테이블이 없음
- 지금 동작: 서버의 뿌리는 파티. 멤버십(`user_party`), 신청(`party_application`), 계획서 사본(`party_plan`, 공지 포함), 채팅방(`chat_room.room_id` 가 곧 파티 id), 일정, 정원, 여행지, 완료 상태가 모두 파티에 붙음. 모집글(`post`)은 파티 하나에 최대 하나 붙는 글이고, 앱은 파티를 먼저 만들고(`POST /parties`) 모집글을 붙임(`POST /posts` 에 `partyUuid`)
- 어긋남: 결정은 "모집글 삭제 = 채팅방 삭제, 동행 완료 = 모집글과 채팅 쓰기 금지"인데 지금은 모집글을 지워도 파티와 채팅방이 남고, 모집글 없는 파티도 만들 수 있음. 확인된 사용자 피해는 없음, 결정과 구조가 다른 상태
- 예시: 호스트가 모집글을 지우면 지금은 파티와 채팅방이 남아 멤버가 계속 채팅함. 결정대로면 채팅방도 함께 사라져야 함

## 근본 원인과 방향

- 근본 원인: 동행의 뿌리(aggregate root)가 파티. 뿌리를 모집글로 옮기는 것이 미션의 본체
- 선택지
  - 한 브릭에 전부(스키마, 코드, API, 옛 테이블 삭제): 배포 한 번으로 끝나지만 옛 테이블을 같은 배포에서 지우면 이전 이미지로 되돌릴 수 없고, PR 하나가 수백 파일
  - `party` 테이블은 속에 두고 API와 삭제 규칙만 바꾸기: 가장 작지만 "데이터 구조까지 이관", 이름 변경 결정(사람 답)에 어긋남
  - 구조 이관과 API 변경을 브릭으로 나눔(고름): 구조 이관은 API를 그대로 둔 채 하고, 새 API, 검색, 공지 시각, 옛 파티 이미지 정리를 따로 검증. 2판부터 옛 테이블 삭제는 구조 이관에 포함(옮길 데이터가 없어 롤백용으로 남길 이유가 없음)
- 고른 사람과 이유: 1판은 오케스트레이터(되돌릴 수 있는 기간을 둠), 2판의 바로 삭제는 사람 결정

## 사람 결정 (목표 질문)

- 모집글 없는 파티: 이관 때 삭제 (사람 답: "지워"). 2판: 옛 파티 데이터는 전부 옮기지 않고 삭제, 계정과 개인 계획서는 남김 (사람 말: "계정은 지우지 말고, 파티 데이터만 지우자")
- 옛 `/parties/...` 경로: 앱 전환 동안 함께 둠 (사람 답: "둬")
- 이름: 동행 기준, 영어 `companion`. `user_party` → `companion_member`, `party_application` → `companion_application`, `party_plan`/`party_plan_marker` → `companion_plan`/`companion_plan_marker`, 채팅방은 `post_id` 로 모집글을 가리킴, 패키지 `party`, `userparty`, `partyapplication` → `companion` 아래. 모집글은 `post` (사람 답: "응")
- 파티 이름과 파티 이미지는 없어짐. 모집글이 유일한 출처, 채팅방에는 연결된 모집글로 이동하는 기능 (사람 답: "둘 다 이제 없어. 모집글이 싱글 소스고, 채팅방에는 연결된 모집글로 이동하는 기능을 둘 거야")
- 대응 원칙: 옛 파티 동작을 흡수하는 모집글 동작은 그 파티 동작의 관문과 부수 효과를 전부 물려받음 (사람 답)
- 모집글 삭제 = 옛 파티 삭제. 호스트 말고 JOINED 멤버가 있으면 거절 (사람 답: "거절해")
- 라운지 필터 = 글 유형(번개동행), 성별, 나이, 성격, 여행 스타일, 식사습관, 기타. 식사습관 '기타', 기타 '비흡연자' 값 추가 (사람 답)
- 모집 마감과 동행 완료의 전이는 지금 규칙 그대로(요청에서 읽음, intent 초안)
- 운영 오브젝트 스토리지의 옛 파티 이미지 객체(`image/party/`) 삭제 (사람 결정, 2026-12-22, 민석: "동의"). 2판: data-move 뒤 매일 도는 고아 이미지 정리가 지우고 contract가 확인
- 미션 문서와 브릭 5개 분할 승인 (1판, 2026-12-22, 민석: "승인")
- 2판 변경 승인 (2026-12-22, 민석: "미션 20261222-dongheng 를 v2로 저장해줘. 변경안은 내가 승인했고"), 반박 뒤 G1, G3 문구 보완 승인 (민석: "승인")
- 운영 배포는 미션의 브릭이 모두 머지된 뒤 한 번에 (2026-12-22, 민석)

## 목표와 성공 기준

목표 문장: 12/21 결정대로 서버의 동행 뿌리를 모집글로 옮겨 데이터 구조와 API가 모집글 기준이 되고, 라운지 필터와 검색, 공지 점 배지용 수정 시각을 그 구조 위에 제공함

| id | 기준 | 주인 브릭 |
|---|---|---|
| G1 | 운영 DB에서 멤버십, 신청, 계획서 사본(공지 포함), 채팅방이 모집글을 가리키고, 일정, 정원, 여행지, 인원 수, 완료 상태가 모집글에 있음. 옛 파티 데이터는 옮기지 않고 지우되, 사용자 계정과 개인 계획서는 그대로 남음(사람 말: "계정은 지우지 말고, 파티 데이터만 지우자"). 빈 DB와 옛 파티 데이터가 있는 DB 모두에서 migration이 끝까지 돌고, 그 뒤 사용자 계정, 개인 계획서와 그 마커 행은 그대로이며 옛 파티, 모집글, 신청, 멤버십, 채팅 행이 없음을 MySQL 컨테이너 테스트로 확인 | `20261222-companion-data-move` |
| G2 | 테이블과 패키지가 동행 이름(companion_*, companion 패키지)이고, 서비스 코드에 party 엔티티와 저장소가 남지 않음. 옛 테이블(party, user_party, party_application, party_plan, party_plan_marker)과 옛 칸(post.party_id, 계획서 옛 연결 칸)이 운영 DB에서 지워짐. .claude/rules/ 의 모듈 규칙 파일은 새 패키지 경로(paths:)로 계속 불러와짐 | `20261222-companion-data-move` |
| G3 | 옛 /parties/... 경로와 옛 응답 키가 이관 뒤에도 지금과 같게 동작함(이관 뒤 옛 앱이 받은 파티 uuid로 들어와도 같은 결과. 이관 때 지운 파티의 uuid는 404). 기존 API 테스트의 HTTP 요청과 응답 확인은 의도된 차이 말고는 바꾸지 않고 통과함(데이터 준비 코드는 바뀔 수 있음). 의도된 차이는 넷: (1) 파티 이름 자리는 모집글 제목(옛 이름 변경은 모집글 제목을 바꿈, 두 단계 생성에서 모집글을 붙이면 이름 자리가 모집글 제목이 됨), (2) 모집 상태 자리와 신청 가능 여부는 모집글 상태를 따름, (3) 생성과 수정 시각 자리는 모집글의 시각, (4) 옛 파티 이미지 경로는 모집글 이미지를 읽고 쓰고 지움. 이미지 상태 자리(imageState)는 늘 INHERITED이고, 이미지를 지운 뒤 읽으면 204가 아니라 지금 모집글 이미지처럼 응답함. 숨은 모집글은 지금처럼 204. 기대값이 바뀐 테스트는 목록으로 result에 남김 | `20261222-companion-data-move` |
| G4 | 옛 파티 동작마다 대응하는 모집글 기준 경로가 있고, 그 파티 동작의 관문(권한, 상태 검사, 잠금)과 부수 효과(알림, 채팅 반영, 대기 신청 처리)를 그대로 가짐. 대응표의 행마다 테스트가 있음 | `20261222-companion-api` |
| G5 | 모집글 삭제는 옛 파티 삭제의 관문(현재 호스트, 완료 전, 호스트 말고 JOINED 멤버 없음)을 거치고, 통과하면 채팅 데이터, 채팅방, 신청, 멤버십, 계획서 사본을 함께 지우고, 대기 신청자에게 `PARTY_DELETED` 알림, 이미지 정리 이벤트(`DeletedImageOwnersEvent`)를 냄. 멤버가 있으면 409 | `20261222-companion-api` |
| G6 | 동행 완료 뒤 모집글 쓰기는 409(`PARTY_COMPLETED` 자리), 채팅 보내기는 지금처럼 거절(`CHATROOM_ACCESS_DENIED`, 오류 큐)되고, 완료 상태는 모집글에 있음 | `20261222-companion-data-move`(옛 동작 유지), `20261222-companion-api`(새 경로에서도 같음) |
| G7 | 새 응답에 파티 이름과 파티 이미지가 없고, 채팅방 응답에 연결된 모집글 uuid가 있음. 푸시와 알림 센터 문구가 파티 이름 대신 모집글 제목을 쓰고 '파티'라는 말을 '동행'으로 바꿈 | `20261222-companion-api` |
| G8 | 라운지 목록과 검색 API가 같은 필터(글 유형, 성별, 나이, 성격, 여행 스타일, 식사습관, 기타)와 정렬을 받고, 검색은 모집글 제목, 내용, 여행지를 대상으로 함. 추가된 선호 값이 가입, 프로필 수정, 모집글 동행자 조건에서 저장됨 | `20261222-lounge-filter-search` |
| G9 | 공지 조회 응답과 채팅방 쪽 응답에 공지 마지막 수정 시각이 있고, 공지 변경에 푸시와 `NotificationEvent` 가 없음 | `20261222-notice-updated-at` |
| G10 | 옛 파티 이미지 객체(image/party/)가 남아 있지 않고, 그것을 훑는 정리 작업이 없어짐. 옛 경로용 옛 파티 uuid는 남음 | `20261222-companion-contract` |

## 브릭

| 브릭 | 목표 | 크기 | 선행 | 예상 변경 |
|---|---|---|---|---|
| `20261222-companion-data-move` | API를 바꾸지 않고 뿌리를 모집글로 옮김(구조 migration, 이름 변경, 잠금을 모집글 행으로). 데이터는 복사하지 않고 옛 테이블과 칸을 지움(#388 포함) | L | 없음 | `db/migration`, `party`, `userparty`, `partyapplication` → `companion`, `post`, `chat`, `notification`, `notificationcenter`, `image`, `user`(탈퇴), `.claude/rules/party.md`, `post-plan.md`, `chat.md`, `notification.md`, `user.md`(규칙 파일의 `paths:` 포함) |
| `20261222-companion-api` | 모집글 기준 새 경로(`/posts/{postUuid}/...`)와 새 응답, 모집글 삭제 관문 | L | data-move | `companion`, `post`, `chat`, `notification`(문구), `notificationcenter`, `user`(내 신청 목록, 탈퇴), `config/SecurityConfig` 확인, API 문서, `.claude/rules/party.md`, `post-plan.md`(삭제 의미 변경) |
| `20261222-lounge-filter-search` | 라운지 목록 필터와 검색(#369), 선호 값 추가 | M | companion-api | `post`(목록 질의, 검색), `preference`, `db/migration`(선호 값 행) |
| `20261222-notice-updated-at` | 공지 수정 시각(#368) | S | companion-api | `companion`(계획서 공지), `chat`(채팅방 응답), `db/migration`(칸 추가) |
| `20261222-companion-contract` | 옛 파티 이미지 객체가 없어진 것을 확인하고 정리 작업의 파티 부분 제거. 이름 형식이 달라 정리가 건너뛴 객체는 사람 확인 뒤 따로 지움 | S | data-move. 객체를 지우는 시점과 방법은 U4 | `image/cleanup`, `.claude/rules/party.md` 의 이미지 정리 줄 |

- 나눈 이유
  - data-move를 따로 둔 이유: API를 바꾸지 않으므로 기존 API 테스트의 HTTP 요청과 응답 확인이 그대로 통과하는 것이 이관의 증거가 됨(데이터 준비 코드는 77개 파일이 파티 저장소를 써서 함께 바뀜, 의도된 차이는 G3의 넷). 머지하면 앱은 그대로 동작(무해)하고 이후 브릭의 바탕이 됨(유용)
  - companion-api: 앱이 쓸 새 계약. data-move 결과 위에서만 의미가 있어 뒤에 옴
  - lounge-filter-search, notice-updated-at: 각자 따로 확인 가능하고 머지해도 무해. 둘 다 모집글 목록 응답과 채팅방 응답을 건드리므로 그 응답 모양을 정하는 companion-api 뒤. 서로는 독립(같이 진행 가능)
  - contract: 정리 코드의 파티 부분은 `image/party/` 객체가 없어져야 필요 없어짐. 배포를 미션 뒤로 모으므로 객체 삭제와 코드 제거의 순서는 U4에서 정함
- 비용: 브릭마다 intent 승인 1회와 PR 1개, M/L(data-move, companion-api, lounge-filter-search)은 spec 비평과 구현 뒤 검증까지. migration이 든 PR(data-move, lounge-filter-search, notice-updated-at)은 배포 때 운영 DB를 바꾸므로 머지 전 사람 확인

```mermaid
flowchart TD
  A["data-move"] --> B["companion-api"]
  A --> E["contract"]
  B --> C["lounge-filter-search"]
  B --> D["notice-updated-at"]
```

## 운영 배포

- main 머지가 곧 운영 배포와 Flyway 실행이므로(`.github/workflows/deploy.yml`), 이 미션의 브릭은 main에 머지하지 않고 통합 브랜치 `integration/dongheng` 에 머지함. 자동 배포는 켜 둔 채이고, 다른 작업의 main 머지와 운영 배포는 평소대로 진행됨
- 통합 브랜치의 설정 차이 둘: `.mortar/project.yaml` 의 base_ref가 `origin/integration/dongheng` 이고 ci가 `required`(머지 큐는 main에만 있음), `.github/workflows/ci.yml` 의 PR 검사 대상에 통합 브랜치 추가
- main에 다른 작업이 머지되면 통합 브랜치에 합침. Flyway 번호가 겹치면 통합 브랜치 쪽 번호를 올림
- 모든 브릭이 머지된 뒤 순서: 운영 DB 조회를 다시 함(새 파티 데이터가 있으면 멈추고 사람에게 물음) → 백업 확인 → 설정 차이 둘을 되돌린 통합 PR을 사람 확인 뒤 main에 머지(= 배포) → G1, G2, G10의 운영 확인
- 운영에서만 확인되는 기준(G1, G2, G10의 운영 DB와 스토리지 부분)은 브릭의 result에 `확인 대기` 로 남고, 미션 판정은 배포 확인 뒤에 받음
- 배포 워크플로의 헬스체크 실패 시 자동 롤백은 옛 테이블을 지운 뒤에는 이전 이미지로 서비스를 되살리지 못함

## 공유 인터페이스

- 옛 경로 식별자: 옛 `/parties/{partyUuid}` 경로는 옛 파티 uuid로 들어옴. data-move가 모집글에 옛 파티 uuid를 남기고(칸 이름은 data-move가 정함) 옛 경로는 그것으로 모집글을 찾음. 옛 경로를 지울 때까지 유지(contract가 지우지 않음)
- 옛 두 단계 생성: 옛 `POST /parties` 는 목록에 안 보이는 초안 모집글을 만들고, 옛 `POST /posts`(`partyUuid`)가 그 초안을 채워 공개함. 초안의 표시 방식과 칸은 data-move가 정함. 새 `POST /posts` 는 한 요청으로 만듦(companion-api)
- 채팅방: `chat_room` 에 `post_id` 가 생기고 파티 FK는 없어짐. 옛 파티의 채팅방, 참여자, 메시지 행은 옛 파티 데이터이므로 이관 때 함께 지움. 새 채팅방의 uuid와 메시지 계약은 앱에서 지금과 같음
- 새 경로의 뿌리: 동행 동작은 모두 `/posts/{postUuid}/...` 아래. 세부 이름은 companion-api가 정함
- 알림: 옛 알림 유형(`PARTY_*`)과 푸시 데이터 키(`partyUuid`)는 옛 앱을 위해 유지, 새 키(`postUuid`) 추가는 companion-api
- Flyway 버전: 같이 진행되는 브릭(companion-api, lounge-filter-search, notice-updated-at)이 같은 번호를 고를 수 있음. 각 브릭은 base를 합칠 때 base의 마지막 번호 다음으로 번호를 다시 매기고, 머지 직전 base 합치기(엔진의 머지 전 검사)에서 겹치면 늦게 머지하는 쪽이 번호를 올림
- 옛 파티 이미지: data-move 뒤 옛 파티 이미지 경로는 모집글 이미지를 가리킴(읽기, 쓰기, 지우기). `image/party/` 객체는 주인이 없어져 매일 도는 고아 이미지 정리(`OrphanImageSweepScheduler`)가 지움. 새 API에는 파티 이미지가 없음. contract는 객체가 없어진 것을 확인하고 정리 작업의 그 부분을 제거
- 잠금 순서: 지금의 "파티 행 → 신청 → 멤버십 → 모집글" 순서는 "모집글 행 → 신청 → 멤버십"으로 바뀜(뿌리가 하나). data-move가 기존 경합 dockerTest를 그 순서로 옮겨 통과시킴

## 옛 파티 동작 → 모집글 동작 대응표 (companion-api가 행마다 검증)

| 옛 동작 | 새 동작 | 물려받는 관문과 효과 |
|---|---|---|
| `POST /parties` + `POST /posts` | 새 `POST /posts` 한 번 | 파티 생성의 일정, 정원(최대 10), 시작 시각 검사, 계획서 사본 생성, 호스트 멤버십, 채팅방 생성, 멱등키 |
| `GET /parties/{uuid}`, `GET /posts/{uuid}` | `GET /posts/{uuid}` | 계획서 공개 여부에 따른 계획서 노출 |
| `PUT /parties/{uuid}`(정보) + `PUT /posts/{uuid}` | `PUT /posts/{uuid}` | 현재 호스트, 완료 전, 시작 시각, 정원 ≥ 인원, 계획서 교체 규칙 |
| `PATCH /parties/{uuid}`(이름) | 없음(이름 없음) | 옛 경로는 data-move가 모집글 값으로 대응 |
| 파티 이미지 경로 | 모집글 이미지 경로 | 현재 호스트, 완료 전 |
| `POST /parties/{uuid}/complete` | 모집글 기준 완료 | 대기 신청 자동 거절과 알림, 모집 마감으로 변경, 채팅 반영 |
| `PATCH /posts/{uuid}/status` | 그대로 | 완료 전만, 모집 상태 동기화 |
| 참여 신청, 취소, 승인, 거절, 대기 목록 | 모집글 아래 같은 동작 | 완료 409, 24시간 재신청, 정원 검사, 잠금 순서, 알림 dedupKey |
| 멤버 목록, 강퇴, 나가기 | 모집글 아래 같은 동작 | 호스트 위임(가장 먼저 합류), 혼자 남은 호스트 나가기 = 모집글 삭제 |
| 계획서, 마커, 공지 | 모집글 아래 같은 동작 | 공지는 JOINED 멤버만 읽기, 계획서 없으면 404 |
| `DELETE /posts/{uuid}` | 그대로, 의미가 옛 파티 삭제로 바뀜 | G5(관문, 삭제 범위, `PARTY_DELETED` 알림, 이미지 정리 이벤트) |
| `GET /users/me/parties`, `/parties/user/{uuid}` | 모집글 기준 목록 | 내 멤버십 기준 |
| 관리자 `GET /parties`, `GET /parties/plan/{planUuid}` | 모집글 기준 같은 조회 | 관리자 권한 |
| `GET /users/me/applications`, 알림 센터 받은 신청과 보낸 신청 | 그대로, 이름 자리는 모집글 제목 | 탈퇴, 강퇴 뒤 숨김 규칙 |
| 호스트 기준 모집글 목록 `/posts/author/{uuid}`, `/users/me/posts`, `/users/{uuid}/advanced-info` | 그대로 | 현재 호스트 기준, 호스트 없는 완료 동행은 대표자 null |
| 채팅 CONNECT, SEND 접근 확인(`ChatRoomRepository.findAccess`) | 모집글과 멤버십 기준 | JOINED만, 완료 뒤 보내기 거절 |
| 회원 탈퇴의 동행 나가기(`exitAllParties`), 탈퇴 회원 정리(`WithdrawnUserActivityPurger`) | 같은 동작, 혼자 남은 호스트 탈퇴 = 모집글 삭제 | 잠금 순서, 위임, 대기 신청자 `PARTY_DELETED` |
| 채팅방 목록, 알림 센터의 파티 이름 | 모집글 제목과 모집글 uuid | |

## 요청 원문과 다른 점

- 요청 "묶을 만한 태스크들 모아서 미션으로 묶어봐"에서 묶지 않은 것: #352, #353(노션 268, 앱 배포가 선행 조건이고 파티와 무관), 옛 `/parties` 경로 제거(앱 전환 확인이 선행 조건, 미션 뒤 별도 브릭)
- 요청에 없던 것을 더함: 선호 값 추가(사람 답으로 범위에 들어옴), 옛 파티 이미지 객체 삭제(파티 이미지 폐지 결정의 결과)

## 범위 밖

- 옛 `/parties/...` 경로와 옛 응답 키, 옛 알림 키 제거: 앱 전환 확인이 선행 조건. 이 미션이 끝난 뒤 별도 브릭
- #352(계획서 메모 칸), #353(신청 시각 옛 키): 앱 배포가 선행 조건인 별개 정리
- iOS, 안드로이드 변경(앱 레포 이슈), 노션 147(다른 팀원 담당), 노션 쓰기
- 팀 미정: 계획을 공개한 모집글의 비멤버 열람자에게 공지를 보여줄지, 개편 디자인 피그마 업로드 시점
- 채팅방 호스트 표시나 호스트 전용 기능
- 기능 정의서와 서버가 다른 기존 동작(정의서: 완료 뒤에도 호스트가 계획서 편집 가능 등): 지금 서버 동작 유지

## 미정 (각 브릭의 intent에서 사람에게 물음)

- U1(lounge-filter-search): 새 필터 디자인에만 있는 선호 값(성격 6개, '음주를 하지 않아요') 추가 여부와 '무관' 유지 여부. 디자이너 결정 대기
- U2(lounge-filter-search): 필터가 모집글 동행자 조건과 맞추는지 작성자 성향과 맞추는지. 기능 정의서에 없음
- U3(notice-updated-at): 수정 시각을 넣을 채팅방 쪽 응답(채팅방 목록, 계획서 요약 중). 프론트 확인
- U4(companion-contract): 배포가 미션 뒤라 매일 정리가 `image/party/` 객체를 지운 것을 미션 안에서 확인할 수 없음. 배포 뒤 객체를 한 번에 지우고 정리 코드는 먼저 뺄지, contract만 배포와 정리 확인 뒤로 미룰지

## 확인한 전제

- 전제 1: 지금 iOS 앱은 파티를 먼저 만들고 이름 변경도 쓰므로 옛 두 단계 생성과 이름 변경 경로를 받아야 함
  - 명령: `gh api -H "Accept: application/vnd.github.raw" repos/dogGetDrunk/Meetjyou_iOS/contents/Meetjyou_iOS/Backend/API/Party/PartyWriteAPI.swift`
  - 결과: `createParty` 가 `POST /api/v1/parties`(Idempotency-Key), `updatePartyName` 이 `PATCH /api/v1/parties/{uuid}`, `updatePartyInfo` 가 `PUT /api/v1/parties/{uuid}`. 서버 `CreatePostRequest` 는 `partyUuid` 필수. 참: 옛 경로 유지에 초안 모집글과 이름 대응이 필요
- 전제 2: 채팅방 기본 키가 파티 id이고 메시지와 참여자가 그 키를 가리키므로, 채팅방 키를 바꾸지 않고 `post_id` 칸을 다는 방식이 가능함
  - 명령: `grep -n -E 'room_id INT PRIMARY KEY|REFERENCES party \(id\)|REFERENCES chat_room' src/main/resources/db/migration/V1__initial_schema.sql`
  - 결과: `chat_room.room_id INT PRIMARY KEY`(62행), `ADD FOREIGN KEY (room_id) REFERENCES party (id)`(255행), 두 테이블이 `REFERENCES chat_room (room_id)`(257, 263행). 참: 파티 FK만 끊고 `room_id` 는 채팅방 자체 키로 남길 수 있음. 새 채팅방은 파티 id가 아닌 자체 id가 필요하므로 data-move가 키 발급 방식을 정함
- 전제 3: 기존 테스트가 옛 파티 경로를 HTTP로 부르므로 "기존 API 테스트가 그대로 통과"가 G3의 의미 있는 증거가 됨
  - 명령: `grep -rhoE '"/parties[^"]*"' src/test src/dockerTest --include='*.kt' | sort -u`, `grep -rlE '"/users/me/parties|/parties/user/' src/test src/dockerTest --include='*.kt' | wc -l`
  - 결과: `"/parties` 문자열을 가진 테스트 파일 16개(`/parties` 가 어디든 나오는 파일 21개), 생성, 조회, 정보 수정, 완료, 이미지, 신청, 승인, 거절, 취소, 나가기, 멤버, 계획서, 마커, 공지 경로가 모두 나옴. 강퇴는 `CompletedPartyWriteIntegrationTest` 의 경로 분류에 있음(반박에서 정정). 내 파티 목록과 사용자별 목록은 2개 파일. 참. 다만 테스트 77개 파일이 `PartyRepository`/`UserPartyRepository` 로 데이터를 준비하므로 data-move에서 준비 코드는 바뀜(반박 지적 2)

- 전제 4(2판): `image/party/` 객체는 파티 행이 없어지면 매일 도는 정리가 지움
  - 명령: `cat src/main/java/com/dogGetDrunk/meetjyou/image/cleanup/OrphanImageSweepScheduler.kt`, `ImageOwnerRepository.kt`
  - 결과: 파티 이미지 이름의 uuid를 `findExistingPartyUuids` 로 찾고 행이 없으면 삭제. 참. 단 이 질의가 `Party` 엔티티를 쓰므로 data-move가 파티 부분을 "주인 없음"으로 바꿔 남겨야 하고, 이름 형식이 다른 파일은 건너뛰므로 contract가 남은 객체를 따로 확인해야 함

## 확인 못 한 가정

- (1판의 "운영 DB의 행 수가 작음"은 2026-12-22 조회로 확인됨) 운영 배포 직전에 같은 조회를 다시 하고, 새 데이터가 있으면 멈추고 사람에게 물음
- 앱 서버 배포는 한 대 교체라 이관 migration 동안 옛 이미지와 새 이미지가 같은 DB를 동시에 쓰지 않음
- 안드로이드 앱도 iOS처럼 `/parties` 경로를 씀(안드로이드 레포 안 읽음)

## 감수하는 위험

- 롤백 불가: 운영 배포 순간부터 이전 이미지로 롤백할 수 없음(배포 워크플로의 자동 롤백 포함). 장애는 수정 배포로만 해결
- 옛 앱의 파티 이미지: 옛 앱에서 파티 이미지를 바꾸거나 지우면 라운지의 모집글 이미지도 바뀌거나 지워짐
- 알림 없는 삭제: 이관 때 지워지는 대기 신청 1건의 신청자에게 `PARTY_DELETED` 알림이 가지 않음 (사람 답: "감수")
- 선호 값 추가 뒤 옛 앱: 새 값이 든 모집글이나 프로필을 옛 앱이 해석하지 못할 가능성(iOS enum이 모르는 값을 받지 않음). 새 앱 출시 때 앱 버전 확인의 최소 버전을 올리는 것은 팀 결정, lounge-filter-search의 위험으로 다시 물음
- 옛 파티 이미지 객체 삭제: 운영 오브젝트 스토리지의 `image/party/` 객체는 data-move 배포 뒤 매일 정리가 지움. 되돌릴 수 없음(사람 동의)
- 모집글 삭제 거절: 지금은 멤버가 있어도 모집글만 지울 수 있는데, companion-api 배포 뒤엔 409. 옛 앱도 같은 경로를 쓰므로 바로 영향. 사람 결정으로 감수

## 반박 결과

### 1판 (아래 처리 내용은 1판 기준, 2판과 다르면 2판이 우선)

- 반박 1회(읽기 전용 에이전트, 이 대화 모름, 2026-12-22). 지적 10건, 전부 처리
  - 1(전제 틀림): 완료된 동행의 채팅 보내기는 409가 아니라 `CHATROOM_ACCESS_DENIED`(403, 오류 큐)(근거 `ChatService.validateMessageSendPermission`, `ErrorCode.CHATROOM_ACCESS_DENIED`). 수용: G6을 지금 동작대로 고침
  - 2(모순): 이름 변경 테스트가 이름 저장과 채팅방 목록의 파티 이름을 확인하므로 "기대값 불변"과 "파티 이름 없음"이 충돌, 테스트 77개 파일이 파티 저장소로 데이터를 준비함. 수용: G3을 "HTTP 요청과 응답 확인 불변, 의도된 차이는 이름 자리 = 모집글 제목 하나, 바뀐 기대값 목록을 result에"로 고치고, 옛 이름 변경 = 모집글 제목 변경으로 대응. data-move를 따로 둔 이유 문장도 고침. 브릭 수 다시 판단: 이 증거가 여전히 API 변경과 분리할 이유라 5개 유지
  - 3(기준 구멍): G5에 사람이 말한 `PARTY_DELETED` 알림과 이미지 정리 이벤트가 없음. 수용: G5에 추가
  - 4(빠진 경우): 대응표에 관리자 조회, 내 신청 목록과 알림 센터, 호스트 기준 모집글 목록, 채팅 접근 확인, 회원 탈퇴와 탈퇴 회원 정리가 없음. 수용: 대응표에 행 추가, 혼자 남은 호스트 탈퇴 = 모집글 삭제
  - 5(빠진 경우): 옛 파티 이미지 객체와 매일 정리 작업의 주인이 없음(`ImageOwnerRepository.findExistingPartyUuids` 가 파티 엔티티를 씀). 수용: 공유 인터페이스에 "data-move 뒤에도 옛 경로와 객체 유지, 정리 작업이 지우지 않음", G10에 객체와 정리 작업 삭제(contract) 추가, 운영 삭제라 감수 위험과 승인 요청에 따로 둠
  - 6(빠진 경우): `post.party_id`(NOT NULL, V11)와 채팅방의 파티 FK가 남으면 새 모집글을 만들 수 없고 `party` 를 지울 수 없음. 수용: G2에 "파티를 가리키던 FK를 끊음", G10에 `post.party_id` 삭제 추가
  - 7(빠진 경우): 푸시 문구가 파티 이름과 '파티'라는 말을 씀(`PartyTemplates`). 수용: G7에 문구 추가(companion-api), 이름 자리는 data-move부터 모집글 제목
  - 8(나누기): 같이 진행되는 브릭이 같은 Flyway 번호를 고를 수 있음. 수용: 공유 인터페이스에 번호 규칙 추가
  - 9(규칙 충돌): companion-api가 규칙 문서의 "모집글 삭제는 파티를 지우지 않음", "파티 삭제 API 없음"을 바꾸는데 규칙 파일을 예상 변경에 안 적음, 규칙 파일의 `paths:` 가 새 패키지와 안 맞게 됨. 수용: 두 브릭의 예상 변경에 규칙 파일 추가, G2에 규칙 파일이 새 경로로 불러와짐 추가
  - 10(전제 일부 틀림): 테스트 파일 수와 강퇴 경로 누락 주장이 틀림. 수용: 전제 3의 결과를 정정

### 2판 변경 (읽기 전용 에이전트, 이 대화 모름, 2026-12-22). 지적 7건, 전부 처리

- 1(빠진 경우): 옛 파티의 채팅방과 참여자 행의 처리가 없고 1판 문장은 남긴다고 읽힘. 수용: 채팅방 인터페이스를 고침
- 2(약한 기준): G1의 검사가 계정과 개인 계획서 보존을 확인하지 않음. 수용: G1 문구 보완(사람 승인)
- 3(모순): "껍데기만을 위한 칸을 만들지 않음"과 옛 파티 uuid 칸이 충돌. 수용: 유일한 예외로 적음
- 4(성립 안 함): 지워진 파티의 uuid는 같은 결과가 될 수 없음. 수용: G3 문구 보완(사람 승인)
- 5(빠진 차이): 파티 이미지 상태와 204 응답이 의도된 차이에 없음. 수용: G3 문구 보완(사람 승인)
- 6(G10): 정리 작업이 이름 형식이 다른 객체를 건너뜀. 수용: contract가 사람 확인 뒤 따로 지움, 시점은 U4
- 7(잔재): 1판 반박 기록이 현재처럼 읽힘. 수용: 1판 표시
