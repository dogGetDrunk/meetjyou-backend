# 부하 개선 루프 보고서: 기준선부터 개선 3까지

> 에픽 `20261207-loadtest-improvement-loop` (규약 v2)의 정리 문서. 출처 태스크 `20261207-loadtest-wrapup`, 작성 2026-12-09.
> 숫자의 정본은 각 회차 태스크의 `result.md` 와 `measurement/` (11절). 공개 레포라 운영 주소, 계정, 비밀값은 쓰지 않음.

## 1. 결론

- 운영 서버가 버티는 실사용 패턴 부하(한계 중앙값, 초당 화면 흐름)가 **기준선 8.86 → 개선 1 뒤 10.86 → 개선 2 뒤 22.03 → 개선 3 뒤 29.07, 기준선 대비 약 3.3배**로 늘어남(약 30 → 95 rps). 같은 잣대로 운영에서 5회씩, 네 번 잼
- 병목은 **채팅(DB VM steal 아래) → DB VM CPU 포화(모집글 목록 전체 정렬) → 채팅 처리 스레드 2개 → DB 연결 대기**로 옮겨 감. 개선 셋은 각각 직전 측정이 가리킨 병목만 고침
- 반복 간 흔들림이 **45.8% → 2.9%**로 줄어, 지금은 한 단계 차이도 효과로 가를 수 있음
- 지금 한계(8단계와 10단계 사이)를 정하는 것은 **커넥션 풀 대기와 DB VM steal**. 10단계에서 API 17개가 동시에 무너지고 풀 대기 초과 일부가 500으로 나감
- 남은 일: DB 연결 대기의 원인 분해, 풀 고갈의 500 응답, 큰 데이터 규모 측정(이번 에픽에서 생략)

## 2. 한눈에 보기

```mermaid
xychart-beta
  title "한계 중앙값 (초당 화면 흐름, 운영 5회)"
  x-axis ["기준선", "개선 1 뒤", "개선 2 뒤", "개선 3 뒤"]
  y-axis "초당 화면 흐름" 0 --> 32
  bar [8.86, 10.86, 22.03, 29.07]
```

| 시점 | 서버 커밋 | 그때까지의 개선 | 한계 중앙값(초당 흐름) | 약 rps | 반복별 한계 단계 | 흔들림 | 처음 무너지는 API(5회 중 3회 이상) | 병목과 근거 |
|---|---|---|---|---|---|---|---|---|
| 기준선 | `89e53a0` | 없음 | 8.86 | 30 | 2.5, 2.5, 3, 2, 2 | 45.8% | 채팅 연결 4/5, 채팅 전송 4/5, 가입 신청 3/5 | 채팅이 먼저 무너짐. 3단계 DB steal 50%, 앱 CPU 15% |
| 개선 1 뒤 | `6de5388` | 채팅 DB 왕복 줄이기(PR #364) | 10.86 (+22.6%) | 36.4 | 3, 2, 3, 3, 3 | 32.9% | 채팅 연결, 가입 신청, 모집글 목록, 모집글 상세 각 4/5 등(시스템 전체) | DB VM CPU 포화. 3.5단계 steal 74~76%, idle 0~2% |
| 개선 2 뒤 | `889574b` | + 모집글 목록 두 단계 조회(PR #370) | 22.03 (+102.9%) | 72.2 | 6, 6, 6, 6, 6 | 4.8% | 채팅 연결 5/5, 채팅 전송 5/5(이 둘만) | 채팅 처리 줄. 8단계 DB idle 24~28%로 DB는 여유 |
| 개선 3 뒤 | `f43714d` | + 채팅 채널 전용 실행기(PR #371) | 29.07 (+32.0%) | 95 | 8, 8, 8, 8, 8 | 2.9% | 같은 API 17개 각 5/5(함께 무너짐) | DB 연결 대기. 10단계 풀 대기 초과 19~34건, steal 52~54% |

- 괄호 안 %는 직전 시점 대비. 기준선 대비 배수는 29.07 ÷ 8.86 = 3.28
- 반복별 한계(초당 흐름): 기준선 9.25, 8.86, 11.26, 7.20, 7.31 / 개선 1 뒤 11.18, 7.61, 10.65, 10.97, 10.86 / 개선 2 뒤 22.38, 22.03, 21.76, 21.42, 22.48 / 개선 3 뒤 29.42, 29.07, 29.07, 29.84, 28.99

## 3. 측정 방법 요약

- 정본: `docs/loadtest/measurement-protocol.md`, 사용자 행동 모델 `docs/loadtest/user-behavior-model.md`, 실행 절차 `docs/ops/loadtest-production-runbook.md`
- 대표 단위: **초당 화면 흐름**(앱 화면 하나의 행동을 끝까지 수행하는 요청 묶음의 도착률). rps는 함께 적음. 호출 수를 줄이는 개선은 같은 사용자 부하를 더 낮은 rps로 만들어 rps 비교가 깨지기 때문
- 판정: API 하나라도 p95 1초나 실패율 1%를 넘으면 그 단계 FAIL. 표본 50개 미만인 API는 판정에서 뺌. 한계 = PASS한 마지막 단계
- 부하 계단: 초당 세션 1, 2, 2.5, 3, 3.5, 4, 5, 6, 8, 10, 13. 단계마다 예열 120초, 유지 180초, 첫 FAIL에서 멈춤
- 반복 5회, 시점 비교는 한계(초당 흐름)의 **중앙값**. 흔들림 = (최댓값 − 최솟값) ÷ 중앙값
- 네 시점 모두 이 규약(v2)으로 쟀음. 1회차가 v2 전에 v1로 잰 3회는 참고 기록이라 비교에 쓰지 않음(8절)
- 환경: 운영(앱 AWS EC2 `t4g.small` 2 vCPU, DB OCI VM의 MySQL 8.0.41). 작은 데이터 규모(가짜 계정 1,872개, 반복마다 파티와 모집글 1,872개씩 준비)
- 가짜 데이터: 카카오 외부 ID가 `loadtest-` 로 시작하는 계정과 그 계정이 소유한 행. 반복마다 정리하고 가짜 행 0건, 실제 행 불변을 확인
- 측정 동안 main 머지 중지(머지 = 운영 배포). 반복 앞뒤로 배포 커밋을 확인

## 4. 회차별 이야기

### 기준선 (1회차, 2026-12-07)

- 먼저 무너진 것: 채팅 연결과 채팅 전송(5회 중 각 4회). 한계 단계 근처에서 채팅 전송 p95 여유가 가장 작았음(3단계 992ms)
- 근거: 앱 CPU는 3단계에서도 15% 안팎인데 DB VM은 3단계 steal 50%, idle 26%. 막히는 곳은 DB VM이 받는 CPU. 채팅 연결(이미 들어간 방에 재입장)과 메시지 전송은 요청 하나가 DB 문을 각각 13개 보내는 경로였음(개선 1에서 SQL 문을 세는 테스트로 실측)
- 사람 결정: DB VM은 고정 조건(2026-10 "증설 불가" 결정과 같은 방향), DB가 하는 일을 줄이는 개선으로
- 개선 1(PR #364): 채팅 연결(이미 들어간 방 재입장)의 DB 문 13 → 6, 메시지 전송 13 → 6, 방 잠금 아래 문 12 → 5. 동작은 테스트로 고정
  - 기각: 연결만 줄이기(전송이 그대로 먼저 무너질 것), 채팅 수신 스레드 늘리기(문 수가 그대로라 DB에 일을 더 몰아줌)

### 개선 1 뒤 (2회차, 2026-12-07)

- 효과: 한계 중앙값 8.86 → 10.86(+22.6%), 3단계 채팅 p95가 약 절반(전송 992 → 412~475ms)
- 먼저 무너진 것: 한 API가 아니라 시스템 전체. 3.5단계에서 API 15개 안팎이 동시에 FAIL, 커넥션 풀 대기 초과 1,100~1,529건
- 근거: 3.5단계 DB steal 74~76%, idle 0~2%로 DB VM이 CPU를 다 씀. 로컬 재현의 쿼리 통계에서 모집글 목록 쿼리 하나가 DB 문장 시간의 55.6%, 호출당 약 5,000행을 읽음
- 원인: 계획 테이블이 비어 있으면(운영 0행) MySQL이 계획 조인을 해시 조인으로 골라 작성 시각 인덱스를 버리고 글 전체를 정렬함
- 개선 2(PR #370): 글 id 한 페이지를 글 테이블만으로 먼저 뽑고, 그 id로 파티, 장소, 작성자, 계획을 조회. 로컬 3단계에서 MySQL CPU 20.3% → 10.9%, 읽은 행 1,329만 → 22만
  - 기각: 계획 조인만 빼기(한 쿼리에 조인 + 정렬 + 자르기 구조가 남음), `FORCE INDEX` 네이티브 쿼리, 계획 테이블에 더미 행(데이터로 옵티마이저를 속임)

### 개선 2 뒤 (3회차, 2026-12-08)

- 효과: 한계 중앙값 10.86 → 22.03(+102.9%), 흔들림 32.9% → 4.8%, 5회 모두 6단계. 같은 3.5단계 DB steal 74.3~76.1% → 1.9~3.1%. 운영 `EXPLAIN` 도 인덱스로 10행만 읽음
- 먼저 무너진 것: 5회 모두 8단계에서 **채팅 연결과 채팅 전송 둘만** FAIL(p95 2,168~3,590ms). 다른 API와 DB는 여유(DB idle 24~28%)
- 원인: 채팅 메시지 처리가 예약 작업용 스레드 2개에서 돌고 있었음. Spring Boot는 앱의 유일한 비동기 실행기 bean을 채팅 채널에 넣는데, 2026-11에 예약 작업을 떼려고 만든 bean이 그것이 됨. 로컬 스레드 덤프와 "스레드 2개 vs 8개" 인과 실험으로 확인
- 개선 3(PR #371): 채팅 수신 채널에 전용 스레드 8개, 송신 채널에 4개. 실행기 배선을 테스트로 고정
  - 기각: 기본 공용 실행기 bean 추가(같은 암묵 규칙에 기대 다음 bean이 생기면 반복), 예약 작업 스레드 수만 늘리기(채팅과 예약 작업이 계속 같은 줄을 씀)
- 로컬 재현 예측: 고친 코드에서 채팅은 1초 이하가 됐으나 다음 병목은 가입 신청(로컬 8단계 p95 691~1,383ms)

### 개선 3 뒤 (마무리 측정, 2026-12-08~09)

- 효과: 한계 중앙값 22.03 → 29.07(+32.0%), 흔들림 2.9%, 5회 모두 8단계. 8단계 채팅 연결 360~463ms, 전송 386~437ms, 실패 0
- 먼저 무너진 것: 5회 모두 10단계에서 같은 API 17개가 FAIL(R4, R5는 표본이 50개를 넘은 파티 생성과 모집글 생성까지 19개). p95 1.7~7.2초, 채팅 연결 실패 7~13%
- 근거: 반복마다 커넥션 풀(50개) 대기 5초 초과 19~34건, 그중 반복당 2~5건이 500(모두 `CannotCreateTransactionException`, 풀에서 연결을 못 받음). 10단계 DB steal 52~54%, idle 17~20%, 앱 CPU 40~41%
- 로컬 예측과의 차이: 8단계에서 여유가 가장 작은 API는 예측대로 가입 신청(p95 715~870ms)이지만, 10단계에서는 가입 신청 하나가 아니라 모든 API가 같은 DB 연결 대기에 걸림

## 5. 병목이 옮겨 간 길

```mermaid
flowchart TD
  A["기준선 8.86<br/>채팅이 먼저 무너짐<br/>3단계 steal 50%"] -->|"개선 1: 채팅 DB 문 13→6"| B["개선 1 뒤 10.86<br/>DB VM CPU 포화<br/>3.5단계 idle 0~2%"]
  B -->|"개선 2: 목록 두 단계 조회"| C["개선 2 뒤 22.03<br/>채팅 처리 줄<br/>예약 작업 스레드 2개"]
  C -->|"개선 3: 채팅 전용 실행기"| D["개선 3 뒤 29.07<br/>DB 연결 대기<br/>풀 대기 초과 19~34건"]
  D -.->|"다음 후보"| E["DB 연결 대기 원인 분해<br/>(이 에픽 밖)"]
```

- 기준선 8.86: 채팅이 먼저 무너짐, 3단계 steal 50% → 개선 1(채팅 DB 문 13 → 6)
- 개선 1 뒤 10.86: DB VM CPU 포화, 3.5단계 idle 0~2% → 개선 2(목록 두 단계 조회)
- 개선 2 뒤 22.03: 채팅 처리 줄, 예약 작업 스레드 2개 → 개선 3(채팅 전용 실행기)
- 개선 3 뒤 29.07: DB 연결 대기, 풀 대기 초과 19~34건 → 다음 후보(이 에픽 밖)
- 실선 = 측정으로 확인한 이동, 점선 = 아직 하지 않은 다음 단계
- 개선 1과 2는 DB가 하는 일을 줄였고, 개선 3은 DB와 무관한 앱 안의 줄(스레드)을 풀었음. 개선 3으로 앱이 더 많은 요청을 DB로 보내자 병목이 다시 DB 쪽으로 돌아옴

## 6. 개선별 기술적 변경

> 세 PR에서 바뀐 코드의 핵심을 줄여 옮김. 코드 조각은 설명용 발췌라 전체는 해당 파일에서 봐야 함. 숫자의 정본은 각 회차 `result.md`.

### 개선 1: 채팅 요청당 DB 왕복 줄이기 (PR #364)

**문제 구조**

- 채팅 연결(CONNECT)과 전송(SEND)이 단계마다 필요한 행을 각자 다시 조회함: 방, 파티 UUID, 보낸 사람, 권한(멤버십), 안 읽은 수 카운트, 접속자별 읽음 처리, 푸시 대상 멤버
- 전송은 방 행 잠금(`ChatRoomRepository.lockByUuid`)을 잡은 뒤 이 조회를 이어서 함. 왕복 하나하나가 잠금 보유 시간과 커넥션 보유 시간을 늘림. DB VM이 CPU를 제때 못 받는 상황(3단계 steal 50%)에서는 왕복 수가 곧 지연이 됨

**바꾼 방식**

- 연결: 방, 파티, 그 사용자의 멤버십을 한 쿼리로 확인(`ChatRoomRepository.findAccess`, 결과는 값 객체 `ChatRoomAccess`). 뒤의 입장 단계는 이 값을 넘겨받아 다시 찾지 않음
- 연결: 참여 기록이 이미 있으면 바로 끝냄. 처음일 때만 멤버십을 다시 확인하고, 방과 사용자는 읽지 않고 id 참조로 저장
- 연결: 읽음 처리는 최신 메시지 id(`max(id)`)만 읽음. 커서 행을 잠그는 쿼리(`ChatReadCursorStore.lockMembership`, `FOR UPDATE`)에서 멤버 상태도 함께 읽어 재확인을 한 번에 끝냄
- 전송: 방 잠금 뒤 JOINED 멤버를 사용자와 함께 한 번만 읽고, 그 목록 하나로 권한 확인, 응답의 안 읽은 수, 읽음 커서, 푸시 대상을 모두 메모리에서 계산

```kotlin
// ChatRoomRepository.findAccess: room, party and the user's membership in one round trip
select cr.id as roomId, p.uuid as partyUuid, u.id as userId,
       up.id as membershipId, up.memberStatus as memberStatus
from ChatRoom cr
join cr.party p
left join User u on u.uuid = :userUuid
left join UserParty up on up.party = p and up.user = u
where cr.uuid = :roomUuid
```

```kotlin
// ChatService (SEND): read the joined members once under the room lock
val members = userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
val party = validateMessageSendPermission(members, room.uuid, senderUuid)
// ...
// unread count from the rows already read, instead of a count query inside the lock
private fun countUnread(members: List<UserParty>, senderUuid: UUID, messageId: Long): Long =
    members.count { member ->
        val cursor = member.lastReadMessageId
        member.user.uuid != senderUuid && (cursor == null || cursor < messageId)
    }.toLong()
```

**전후 (요청 하나의 SQL 문 수, Hibernate `StatementInspector` 로 셈)**

| 경로 | 전 | 후 |
|---|---|---|
| 연결(이미 들어간 방에 재입장) | 13 | 6 |
| 첫 입장 | 16 | 8 |
| 메시지 전송 | 13 | 6 |
| 그중 방 잠금 아래 | 12 | 5 |

- 오프라인 수신자 한 명당 더해지는 문 4개는 그대로
- 안 읽은 수는 같은 트랜잭션에서 커서를 옮기기 전 멤버 행으로 세므로 카운트 쿼리와 결과가 같음

**고정 테스트**: `ChatStompQueryCountIntegrationTest` (문 수와 거부 조건), `ChatParticipantEntryIntegrationTest` (승인 경로 입장). 같은 원칙을 채팅 모듈 규칙 `.claude/rules/chat.md` 에 "요청당 왕복" 규칙으로 남김

**기각**: 연결만 줄이기(전송이 그대로 먼저 무너질 것), 채팅 수신 스레드 늘리기(문 수가 그대로라 DB에 일을 더 몰아줌), 접근 확인을 별도 bean으로(detekt 함수 수와 생성자 인자 수 상한 초과)

### 개선 2: 모집글 목록을 두 단계로 조회 (PR #370)

**문제 구조**

- 목록은 한 JPQL에 글, 파티, 장소, 작성자, 계획을 `JOIN FETCH` 하고 페이지 정렬과 자르기(`ORDER BY created_at DESC LIMIT 10`)를 붙인 형태
- 계획 테이블이 비어 있으면(운영 0행) MySQL 8.0 옵티마이저가 계획 조인을 해시 조인으로 고르고 작성 시각 인덱스를 버림. 결과 10행을 위해 글 전체를 읽고 임시 테이블에서 정렬("Using temporary; Using filesort")
- 로컬 재현에서 이 쿼리 하나가 DB 문장 시간의 55.6%, 호출당 약 5,000행을 읽음

**바꾼 방식**

- 1단계: 글 테이블만으로 정렬하고 잘라 id 한 페이지를 뽑음(`PostListQueries.findPageIds`). 조인이 없으니 옵티마이저가 `idx_post_created_at` 역순 스캔을 고름
- 2단계: 그 id들만 연관과 함께 `JOIN FETCH` 로 읽음(`PostListQueries.findAllWithAuthorByIdIn`). 순서는 1단계 페이지 순서를 그대로 씀
- 연관 경로 정렬(예: `plan.title`)이 오면 조인을 포함한 id 쿼리(`findPageIdsSortedByAssociation`)로 바꿔, 계획 없는 글이 내부 조인으로 빠지지 않게 함

```kotlin
// before: join + sort + limit in one query (pageable adds ORDER BY and LIMIT)
SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place
LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan

// after, step 1: the post table alone
@Query(value = "SELECT p.id FROM Post p", countQuery = "SELECT COUNT(p) FROM Post p")
fun findPageIds(pageable: Pageable): Page<Long>

// after, step 2: only the ids of that page
SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place
LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan WHERE p.id IN :ids
```

```kotlin
// PostService: keep step 1's order while filling in step 2's rows
private fun resolvePostPage(ids: Page<Long>): Page<Post> {
    if (ids.content.isEmpty()) return PageImpl(emptyList(), ids.pageable, ids.totalElements)
    val byId = postRepository.findAllWithAuthorByIdIn(ids.content).associateBy { it.id }
    val posts = ids.content.map { id -> byId[id] ?: error("post $id of the page not loaded") }
    return PageImpl(posts, ids.pageable, ids.totalElements)
}
```

**전후**

| 항목 | 전 | 후 |
|---|---|---|
| 운영 `EXPLAIN` (글 1,873개, 계획 0행) | 글 전체 1,873행, 임시 테이블 정렬, 계획은 해시 조인 | `idx_post_created_at` 역순 스캔 10행 |
| 테스트 MySQL 한 페이지가 읽는 행(글 315개) | 955 | 40 |
| 로컬 재현 3단계 MySQL CPU | 20.3% | 10.9% |
| 로컬 재현 3단계 읽은 행 합 | 1,329만 | 22만 |

- 쿼리는 하나에서 둘이 되지만, 둘 다 인덱스로 몇십 행만 읽음

**고정 테스트**: `PostListRowsExaminedDockerTest` (실제 MySQL, 계획 0행에서 전체 목록 한 페이지가 읽는 행을 60 이하로 묶음. 개선 전 코드는 955행으로 실패), `GetAllPostsPlanResolutionTest`

**기각**: 계획 조인만 빼기("조인 + 정렬 + 자르기를 한 쿼리에" 구조가 남아 다른 작은 테이블이 같은 문제를 다시 낼 수 있음), `FORCE INDEX` 네이티브 쿼리(클라이언트 정렬 처리가 어렵고 JPQL을 벗어남), 계획 테이블에 더미 행(데이터로 옵티마이저를 속임), 계획이 쌓이기를 기다리기(통계가 바뀌면 다시 나빠짐)

### 개선 3: 채팅 채널 전용 실행기 (PR #371)

**문제 구조**

- STOMP 수신 채널(`clientInboundChannel`)과 송신 채널(`clientOutboundChannel`)에 실행기를 따로 지정하지 않으면, Spring Boot 자동 설정이 앱의 **유일한** `AsyncTaskExecutor` bean을 두 채널에 넣음(유일한 것이 없으면 `applicationTaskExecutor`)
- 2026-11에 `@Scheduled` 를 브로커 스케줄러에서 떼려고 만든 `scheduledTaskScheduler`(스레드 2개)가 그 유일한 bean이 됨. 결과적으로 채팅 메시지 처리 전부가 예약 작업용 스레드 2개 위에서 돌았음
- 전송 하나가 방 잠금 아래 DB 왕복 여러 번을 하므로, 스레드 2개면 동시에 두 건만 진행되고 나머지는 큐에서 기다림. 3회차 운영 8단계에서 채팅 둘만 p95 2초를 넘음
- 확인: 로컬 스레드 덤프와 "스레드 2개 vs 8개" 인과 실험

**바꾼 방식**

- 수신 채널에 고정 8개, 송신 채널에 고정 4개 스레드의 `ThreadPoolTaskExecutor` 를 bean으로 선언하고 `registration.executor()` 로 명시 연결. 실행기 bean이 여럿이 되어 Boot가 "유일한 bean"을 고르는 암묵 규칙이 더는 끼어들지 않음
- 수신 8개의 근거: 채팅 전송 하나가 커넥션 하나를 쥐므로, 채팅은 Hikari 풀 50개 중 최대 8개만 쓰고 나머지는 HTTP에 남김. 로컬(DB 왕복 30ms 지연)에서 8단계 채팅 통과
- 송신 4개: 송신은 세션에 프레임을 쓰기만 함(DB 없음). 운영 2 vCPU에서 Spring 기본값(CPU 수 × 2)과 같음
- 큐는 무제한(채널 기본값): 상한을 두면 몰릴 때 채팅 프레임을 버리고, 무제한이면 밀림이 지연으로만 드러남
- 예약 작업은 전용 2개 그대로(2026-11 결정 유지)

```kotlin
// WebSocketConfig
override fun configureClientInboundChannel(registration: ChannelRegistration) {
    registration.interceptors(chatStompInterceptor)
    registration.executor(chatInboundChannelExecutor())
}

override fun configureClientOutboundChannel(registration: ChannelRegistration) {
    registration.executor(chatOutboundChannelExecutor())
}

@Bean
fun chatInboundChannelExecutor(): ThreadPoolTaskExecutor = fixedExecutor(INBOUND_THREADS, INBOUND_THREAD_PREFIX)   // 8

@Bean
fun chatOutboundChannelExecutor(): ThreadPoolTaskExecutor = fixedExecutor(OUTBOUND_THREADS, OUTBOUND_THREAD_PREFIX) // 4
```

**전후**

| 항목 | 전 | 후 |
|---|---|---|
| 채팅 처리 스레드 | 예약 작업용 2개를 함께 씀 | 수신 8개, 송신 4개 전용 |
| 운영 8단계 채팅 전송(SEND echo) p95 | 2,168~3,527ms | 386~437ms |
| 운영 8단계 채팅 연결(CONNECT) p95 | 2,480~3,590ms | 360~463ms |
| 운영 8단계 판정 | 5회 모두 FAIL | 5회 모두 PASS |

**고정 테스트**: `ChatChannelExecutorIntegrationTest` (두 채널의 실행기가 `scheduledTaskScheduler` 가 아니고 각자 전용 bean이며, 크기 8과 4, 스레드 이름 접두사까지 확인)

**기각**: 공용 `applicationTaskExecutor` bean 추가(설정은 가장 적지만 같은 암묵 규칙에 기대므로 다음 실행기 bean이 생기면 같은 일이 반복될 수 있음), 예약 작업 스레드 수만 늘리기(채팅과 예약 작업이 계속 같은 줄을 쓰고 "예약 작업 전용 2개" 결정을 바꿈)

### 세 변경의 공통점

- 개선 1과 2는 DB가 하는 일(왕복 수, 읽는 행)을 줄였고, 개선 3은 앱 안의 줄(스레드)을 풀었음. 개선 3 뒤 앱이 더 많은 요청을 DB로 보내 병목이 DB 연결 대기로 돌아옴(5절)
- 세 변경 모두 바뀐 성질(문 수, 읽는 행, 실행기 배선)을 테스트로 고정해, 되돌아가면 빌드가 깨짐

## 7. 같은 부하에서의 변화

같은 3단계(초당 세션 3, 네 시점의 초당 흐름 10.5~11.3)에서 DB VM의 steal(다른 입주자에게 뺏긴 CPU 비율, 유지 구간 평균)을 비교함. 값은 3단계까지 간 반복 중 최댓값이고, 앞 시점은 3단계 전에 FAIL한 반복이 있어 반복 수가 다름(표).

```mermaid
xychart-beta
  title "3단계 DB VM steal % (3단계까지 간 반복 중 최댓값)"
  x-axis ["기준선", "개선 1 뒤", "개선 2 뒤", "개선 3 뒤"]
  y-axis "steal %" 0 --> 60
  bar [50.2, 39.4, 2.9, 3.0]
```

| 시점 | 3단계 DB steal 범위 | 반복 수 |
|---|---|---|
| 기준선 | 49.6~50.2% | 3(R1~R3, R4와 R5는 2.5단계에서 FAIL) |
| 개선 1 뒤 | 35.7~39.4% | 4(R2는 2.5단계에서 FAIL) |
| 개선 2 뒤 | 2.0~2.9% | 5 |
| 개선 3 뒤 | 1.7~3.0% | 5 |

- 개선 2가 같은 부하에서 DB VM의 CPU 압박을 거의 없앰. 해석: steal은 VM이 CPU를 원했는데 받지 못한 시간이라, DB가 할 일이 줄면 원하는 CPU도 줄어 steal이 함께 내려감(추정)

## 8. 규약 변경 이력

- v1(2026-12-07 첫 측정): 단계 1, 2, 3, 5, 8, 10, 13, 3회 반복. 한계가 초당 흐름 11.11, 7.44, 7.28(단계 3, 2, 2)로 흔들림 51%, 단계 2와 3 사이 간격(50%)과 같아서 한 칸을 못 넘는 개선은 "효과 없음"과 구분되지 않음
- 같은 부하에서 병목 API p95가 반복마다 2~3배 달랐음(3단계 채팅 연결 939, 2,258, 2,910ms). 흔들림의 주원인은 단계 간격이 아니라 같은 부하에서의 잡음(DB VM steal 변동으로 추정)
- v2(같은 날 사람 결정): 한계 근처 단계를 촘촘히(2, 2.5, 3, 3.5, 4, 5, 6), 반복 5회, 중앙값 비교. v1 3회는 참고 기록으로만 둠

## 9. 측정의 한계

- **단계 해상도**: 규약에 7, 9단계가 없음. 개선 2 뒤 한계는 6과 8 사이, 개선 3 뒤는 8과 10 사이라 개선 3의 +32%는 단계 단위 값이고 실제 폭은 이 범위 안 어디쯤
- **DB VM steal 잡음**: 다른 입주자의 부하에 따라 바뀜. 기준선과 개선 1 뒤의 흔들림(46%, 33%)이 큰 이유로 추정. 개선 2 이후에는 DB가 여유로워 흔들림이 5% 아래로 내려감
- **작은 데이터 규모만**: 큰 데이터 단계(버퍼 풀을 넘는 규모)는 1회차 사람 결정으로 생략함. 에픽 기준 G2의 "데이터 두 단계"는 못 채움. 버퍼 풀 미스는 모든 측정에서 0%
- **로컬 재현과 운영의 차이**: 원인 찾기는 로컬 재현(CPU 제한, DB 왕복 지연 추가)으로 했고, 효과는 운영에서만 판정함. 3회차 로컬 예측("다음은 가입 신청")은 운영에서 "모든 API가 함께 DB 연결 대기"로 나타남
- **첫 FAIL에서 멈춤**: 잡음 섞인 FAIL 한 번에 한계가 낮게 치우칠 수 있음. 모든 시점이 같은 규칙이라 비교는 공정함
- **화면 체감 시간과 푸시 발송 경로는 재지 않음**(에픽 범위 밖)

## 10. 남은 병목과 후속

- **DB 연결 대기(지금 한계)**: 10단계에서 풀 대기 초과 19~34건, DB steal 52~54%, idle 17~20%. DB VM이 아직 idle을 남기고 있어, 연결을 오래 쥐는 경로(채팅 전송의 방 잠금 아래 왕복 등)와 DB CPU 중 어느 쪽이 먼저인지 나눠 봐야 함
- **풀 고갈이 500으로 나감**: 일시적 과부하를 503으로 돌려줄지 검토(2회차부터 넘어온 후속)
- **가입 신청 원인 조사**(3회차 사람 결정으로 넘긴 태스크): 운영 8단계에서도 여유가 가장 작은 API(p95 715~870ms)라 근거는 있음. 다만 10단계에서는 모든 API가 함께 무너져, 가입 신청 하나만 고쳐서는 한계가 오르지 않을 가능성이 큼(추정)
- **DB VM**: 2026-10 "DB VM 증설 불가" 결정 아래에서 개선했음. DB 일을 더 줄이지 못하면 다음 한계는 다시 DB VM CPU
- **큰 데이터 규모 측정**: 이번 에픽에서 생략
- **측정용 DB 계정 정리**: 에픽 종료 때 측정 계정 삭제(1회차 후속)

## 11. 원자료

| 시점 | 태스크 폴더(`.pipeline/tasks/` 아래) | 주요 원자료 |
|---|---|---|
| 기준선 | `20261207-loadtest-round-1` | `result.md` "운영 기준선". 원자료 JSON은 커밋하지 않음(그 회차 결정) |
| 개선 1 뒤 | `20261207-loadtest-round-2` | `result.md`, `measurement/` (단계별 결과 JSON, `analysis.md`, 로컬 재현) |
| 개선 2 뒤 | `20261207-loadtest-round-3` | `result.md`, `measurement/` (결과 JSON, `analysis.md`, `EXPLAIN`, 로컬 스레드 덤프와 인과 실험) |
| 개선 3 뒤 | `20261207-loadtest-wrapup` | `result.md`, `measurement/` (결과 JSON, `analysis.md`, 반복별 서버 로그 건수, 실행 스크립트) |

- 각 `measurement/` 의 `R<반복>-<단계>.json` 이 Gatling 결과를 판정한 원본, `summary-R*.md` 가 반복별 요약표, `analysis.md` 가 단계별 서버 자원 평균
- 서버 원본 로그는 공개 레포라 커밋하지 않고 건수만 남김

## 12. 부록

### 시점별 반복 5회의 한계

| 시점 | R1 | R2 | R3 | R4 | R5 |
|---|---|---|---|---|---|
| 기준선 | 9.25 (2.5, 30.69 rps) | 8.86 (2.5, 30.31) | 11.26 (3, 35.76) | 7.20 (2, 24.12) | 7.31 (2, 24.15) |
| 개선 1 뒤 | 11.18 (3, 36.53) | 7.61 (2, 24.78) | 10.65 (3, 36.06) | 10.97 (3, 35.97) | 10.86 (3, 36.42) |
| 개선 2 뒤 | 22.38 (6, 72.17) | 22.03 (6, 72.22) | 21.76 (6, 71.14) | 21.42 (6, 70.93) | 22.48 (6, 72.43) |
| 개선 3 뒤 | 29.42 (8, 95.81) | 29.07 (8, 95.17) | 29.07 (8, 94.61) | 29.84 (8, 95.89) | 28.99 (8, 93.89) |

- 칸 = 초당 흐름 (한계 단계, rps). 같은 R 번호라도 시점마다 별개의 반복

### 개선 3 뒤 단계별 서버 자원 (유지 구간 평균, 5회 범위)

| 단계 | 초당 흐름 | DB steal | DB idle | 앱 us+sy |
|---|---|---|---|---|
| 1 | 3.42~3.88 | 0.7~1.8% | 92.1~94.2% | 5.5~8.5% |
| 2 | 7.11~7.53 | 1.1~2.4% | 89.2~90.8% | 9.7~12.0% |
| 2.5 | 9.06~9.48 | 1.3~4.0% | 85.2~89.1% | 11.8~12.6% |
| 3 | 10.74~10.97 | 1.7~3.0% | 85.3~87.0% | 14.0~14.4% |
| 3.5 | 12.62~13.33 | 2.1~3.8% | 82.3~84.9% | 15.9~16.8% |
| 4 | 13.91~14.76 | 3.1~4.4% | 80.7~82.1% | 17.4~18.5% |
| 5 | 18.14~18.68 | 7.6~8.5% | 73.2~74.0% | 22.3~22.9% |
| 6 | 21.52~22.28 | 14.5~17.9% | 60.4~64.9% | 25.8~26.5% |
| 8 | 28.99~29.84 | 45.3~50.1% | 23.1~28.3% | 32.8~33.4% |
| 10 | 33.07~34.06 | 52.2~54.3% | 16.9~19.8% | 39.7~41.4% |

- 출처: `.pipeline/tasks/20261207-loadtest-wrapup/measurement/analysis.md`. 버퍼 풀 미스는 모든 단계 0%
- 6단계에서 8단계로 갈 때 steal이 약 3배로 뜀(14.5~17.9% → 45.3~50.1%). DB VM이 받는 CPU가 이 구간에서 빠듯해지기 시작함
