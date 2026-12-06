# 기능 정의서 ↔ 백엔드 갭

- 기준: Notion 기능 정의서 2026-05-13판 (현행 문서: 온보딩·Home(라운지)·채팅·여행·마이페이지 + 약관), 코드 `913726a`(2026-12-06 대조)
- 코드 위치는 파일 경로와 심볼 이름(함수, 클래스, 상수)으로 가리킴. 줄 번호는 주변 수정으로 밀려 조용히 틀려지므로 쓰지 않음(빌드 검사 `LineReferenceConventionTest`)
- 1-4(회원 탈퇴)는 구현돼 부록 A로 옮김. 다른 항목의 번호는 유지
- 범위: **구현 완료 기능은 제외** — 미구현·불일치·보류 항목만 기재 (완료 판정 근거는 부록 A)
- `(미사용)`·`(기존)` 표기 정의서 4종은 폐기본이라 제외
- 정의서 자체 모순은 디자이너 확인 대기 — 해당 항목은 **선행 조건**에 명시
- 범례: ⚠️ 불일치(코드가 정의서와 다르게 동작) / ❌ 미구현 / ⏸ 보류 / 🖥️ 서버 범위 밖

## 1. 불일치 — 정의서 기준 수정 명세

### 1-1. ⚠️ 파티 신청 취소 후 7일 재신청 제한
- 정의서 (Home › 신청 내역 보기): "상태 업데이트 전 취소 한다면 해당 파티에 대한 재신청 불가 (7일 간)"
- 현재 코드: `party/PartyService.kt` 의 `cancelJoinRequest` — 취소 시 `UserParty` 행 삭제 → 즉시 재신청 가능
- 목표 동작
  - 취소 시 행 삭제 대신 `MemberStatus.CANCELED` 전환 + `statusChangedAt` 기록
  - 신청 상태 분기(`party/PartyService.kt` 의 `applyJoinRequestState`, `requestJoinParty` 가 호출)에 `CANCELED` 추가: 7일 이내면 쿨다운 예외, 경과 시 `pending()` 재사용 (REJECTED 24h 분기와 동일 패턴)
  - 7일·24h를 상수로 추출
- 영향 모듈: party, userparty (`MemberStatus`), notificationcenter (보낸 신청 목록에서 `CANCELED` 제외 확인)
- 테스트 포인트: 취소 직후 재신청 거절 / 7일 경과 후 재신청 성공 / 취소 건이 받은·보낸 신청 목록에 미노출
- 선행 조건: 없음

### 1-2. ⚠️ 파티장 탈퇴 시 채팅방 파티장 변경 이벤트
- 정의서 (채팅 › 파티장 탈퇴 정책): 파티장도 탈퇴 가능, 남은 파티원 중 **가장 먼저 들어온 1명**에게 자동 위임
- 위임 자체는 완료(부록 A). 남은 것: 채팅방에 파티장 변경 이벤트 브로드캐스트 (`ChatRoomEventBroadcaster`) — 지금은 `MEMBER_LEFT` 만, 새 파티장은 `PARTY_HOST_DELEGATED` 푸시로 앎
- 영향 모듈: party, chat(event)
- 선행 조건: 없음

### 1-3. ⚠️ 파티 종료는 파티원이 없을 때만
- 정의서 (채팅 › 파티장 탈퇴 정책): "파티원이 없는 경우에 한해, 파티장은 '파티 종료'를 통해 파티를 종료할 수 있음"
- 현재 코드: `party/PartyService.kt` 의 `completeParty` — 파티원 수 검사 없음. 종료 시 대기 중인 신청은 자동 거절(`PARTY_JOIN_AUTO_REJECTED` 알림)
- 목표 동작: 파티장 외 `JOINED` 멤버가 1명 이상이면 종료 거절 (전용 예외)
- 영향 모듈: party
- 테스트 포인트: 파티원 존재 시 거절 / 0명 시 종료 + 모집글 모집완료 + 스냅샷 기존 동작 유지
- 선행 조건: **디자이너 확인** — 채팅방 파티장 화면은 파티원 유무와 무관하게 "파티 종료" 버튼을 노출하는 것으로 기술됨 (버튼 비활성 조건 필요)

### 1-5. ⚠️ 회원가입 완료 알림 + 알림 탭 범위
- 정의서 (Home › 알림 생성 정책): 알림 탭 = 회원가입 완료·파티 신청 수락·거절·새 공지
- 현재 코드
  - `notification/NotificationType.kt` 의 `NotificationType` — 회원가입 완료 타입 없음
  - `notificationcenter/NotificationCenterService.kt` 의 `getNotices` — 공지만 반환, 읽음은 `lastNoticesViewedAt` 단일 시각
- 목표 동작
  - `NotificationType`에 회원가입 완료 추가, 가입 커밋 후 outbox 경유 발송 (`.claude/rules/notification.md` 패턴)
  - 사용자별 알림함 테이블 신설 → 알림 탭이 공지 + 개인 알림(가입·수락·거절)을 최신순 병합 반환
  - 읽음 처리: 미확인 뱃지 산정 기준을 알림함 기준으로 변경
- 영향 모듈: notification, notificationcenter, user(가입 이벤트), party(수락·거절 이벤트)
- 테스트 포인트: 가입 1회만 생성 / 수락·거절 시 알림함 적재 / 병합 정렬·페이징 / 미확인 카운트
- 선행 조건: 없음

### 1-6. ⚠️ 약관 종류
- 정의서 (온보딩 › 약관동의): (필수) 만 14세 / 서비스 이용약관 / **위치정보 이용** · (선택) 개인정보 수집·이용 / 이벤트·마케팅 수신 (1개)
- 현재 코드: `terms/TermsType.kt` 의 `TermsType` — 위치정보 타입 없음, 마케팅이 `MARKETING_SNS_EVENTS`·`MARKETING_EMAIL_EVENTS` 2개
- 목표 동작: 위치정보 타입 추가, 마케팅 1개로 통합 (기존 동의 데이터 마이그레이션 — 둘 중 하나라도 동의면 동의로 간주할지 결정 필요)
- 영향 모듈: terms, user(`/me/marketing-consent`), notification(마케팅 수신 판정), Flyway 마이그레이션, `docs/terms/`
- 선행 조건: **디자이너 확인** — 서비스 내 사용자 위치 사용처가 계획서 미니맵 초기 화면뿐이라 필수 동의 근거가 약함 (디자이너 공유 문서 참조). 선택 약관 "개인정보 수집·이용"과 마케팅 동의의 본문 중복도 함께 확인

### 1-7. ⚠️ 채팅방 목록 — 진행중 / 지난 일정 구분
- 정의서 (채팅 › 채팅방 리스트): 일정 진행중 목록 + 디바이더 + "지난 일정" 목록, 라벨 = 모집글 제목, 여행 기간 표시
- 현재 코드
  - 채팅방 목록 응답 `chat/dto/ChatRoomSummaryResponse.kt` 의 `ChatRoomSummaryResponse` — `partyName`·마지막 메시지·미읽음 수만 포함
  - 내 파티 목록 `/users/me/parties`(`party/dto/GetMyPartyResponse.kt` 의 `GetMyPartyResponse`)는 `progressStatus`, `itinStart`, `itinFinish`, `roomUuid` 를 이미 줌. 다만 모집글 제목 라벨과 마지막 메시지가 한 응답에 없음
- 목표 동작: 응답에 `progressStatus`, `itinStart`·`itinFinish`, 모집글 제목 추가 (배치 로딩 유지 — `ChatReadService`의 `associateBy` 패턴)
- 영향 모듈: chat, party, post
- 테스트 포인트: 종료 파티가 지난 일정으로 구분 / 모집글 삭제된 파티의 라벨 fallback / 쿼리 수 고정(N+1 없음)
- 선행 조건: 없음

### 1-8. ⚠️ 신청 내역 개별 읽음 처리
- 정의서 (Home › 신청 내역): 상태 업데이트 안내 바 제거 조건 = "사용자가 각 파티 별 확인 / 클릭 한 경우" + "모두 확인" 일괄 처리
- 현재 코드: `notificationcenter/NotificationCenterService.kt` 의 `markSentApplicationsRead` — 일괄 읽음만 존재 (받은 신청 `markReceivedApplicationsRead` 도 동일)
- 목표 동작: 파티 단위 읽음 엔드포인트 추가 (본인 신청 건만 — IDOR 방지 소유권 검사)
- 영향 모듈: notificationcenter, userparty
- 테스트 포인트: 단건 읽음 후 changedCount 감소 / 타인 신청 건 읽음 시도 거절
- 선행 조건: 없음

## 2. 미구현

### 2-1. ❌ 홈 목록 필터
- 정의서 (Home › 필터): 글 유형(번개)·성별·나이·성격·여행스타일·식사습관·기타, 일부만 선택 가능
- 현재 코드: `post/PostController.kt` 의 `getAllPosts` — `Pageable`만 수신
- 구현 방향: 선택 파라미터로 수신 → 모집글 동행자 조건(`CompPreference`) 기준 매칭. 필터 의미(모집글 조건 매칭 vs 작성자 성향 매칭) 확정 필요
- 영향 모듈: post, preference

### 2-2. ❌ 정렬 5종 중 3종
- 정의서 (Home › 정렬): 최신순(기본)·오래된 순·조회순·마감 임박 순·참여 인원 순
- 현재 코드: `Pageable` sort 위임 — 최신·오래된 순만 확실히 동작
  - 조회순: 조회수가 `post_view_counts` 별도 엔티티(`post/view/PostViewCount.kt` 의 `PostViewCount`)라 `Post` 기준 정렬 불가
  - 마감 임박: 기준 필드 미정 (여행 시작일? 정의서에 마감일 개념 없음)
  - 참여 인원: `party.joined` 조인 정렬 필요
- 구현 방향: 정렬 enum 파라미터로 화이트리스트화 (임의 sort 문자열 수신 제거) + 정렬별 쿼리
- 영향 모듈: post, party

### 2-3. ❌ 홈 상단 인포 카드
- 정의서 (Home › 상단 인포메이션 카드): 참여 중인 파티 중 출발일이 가장 가까운 1건(지난 일정 제외), D-Day, 멤버 프로필 최대 3개 + 초과 인원 수, 파티명, 출발일
- 현재 코드: `user/UserController.kt` 의 `getMyParties`(`/users/me/parties`) — `joinedAt` 정렬, 멤버 프로필 없음 → 클라 조합 시 파티별 멤버 조회 N회
- 구현 방향: 전용 단건 엔드포인트 (없으면 빈 응답 → "아직 계획이 없어요")
- 영향 모듈: party, userparty, user
- 선행 조건: **디자이너 확인** — 카드 탭 시 이동 대상(채팅방 vs 일정 상세), 초과 인원 배지 상한(+7 vs +10)

### 2-4. ❌ 내가 쓴 모집글 일괄 삭제
- 정의서 (마이페이지 › 내가 쓴 모집글): 선택 모드 → 다중 선택 → 삭제
- 현재 코드: 단건 삭제만 (`post/PostController.kt` 의 `deletePost`)
- 구현 방향: UUID 목록 수신 일괄 삭제 — 전부 본인 글인지 검사 후 원자적 처리, 파티·채팅 연쇄 처리는 단건 삭제와 동일
- 영향 모듈: post, party, chat

## 3. 보류 · 서버 범위 밖
- ⏸ **모집글 검색** — 대상 필드·필터 결합·매칭 방식이 팀 논의 사안 (디자이너 회의 질문으로 이관)
- ⏸ **추천 여행지** — 미구현. 데이터 원천은 여행지 검색으로 정해짐(소상공인 데이터 적재 + 관광공사 실시간 호출, `docs/adr/0004-tour-api-realtime-integration.md`), 집계 기준은 모집글 대표 여행지(팀 결정 2026-11-06). 화면과 노출 규칙은 미정
- 🖥️ **모집글 임시저장** — 클라이언트 로컬 저장으로 결정 (자동저장 주기의 서버 쓰기 회피, 기기 간 이어쓰기는 포기)
- 🖥️ **FAQ** — 앱 정적 콘텐츠로 결정. 현 정의서 FAQ 본문은 타 서비스(투표) 내용이라 재작성 필요
- 🖥️ 최근 검색어 (정의서상 앱 코어데이터 저장), 시간·조회수 표기 포맷, 미니맵 초기 위치
- 제외: 제재 정책 (정의서 미완성·취소선), 사용자 차단 (정의서상 "고려" 단계)

## 부록 A. 완료 판정 근거 (재조사 방지)
- 닉네임 2~8자·한/영/숫자, 한줄소개 30자, 성격 1~3개 필수 — `user/dto/UserUpdateRequest.kt`, `user/dto/RegistrationRequest.kt`
- 거절 후 24h 재신청 — `party/PartyService.kt` 의 `applyJoinRequestState` `REJECTED` 분기
- 파티 종료 시 모집글 모집완료 + 계획서 스냅샷 — `party/PartyService.kt` 의 `completeParty` 와 `snapshotPlan`
- 종료 파티 읽기 전용 / 채팅 전송 차단 — 쓰기 API는 `Party.requireNotCompleted()`(409 `PARTY_COMPLETED`), 채팅 전송은 `chat/ChatService.kt` 의 `validateMessageSendPermission` 이 종료 파티를 전송 권한 없음으로 거절
- 메시지별 미읽음 인원 — `chat/message/ChatMessageResponse.kt` `unreadCount`
- 계획서 목록 마지막 수정순 — `/users/me/plans` `updatedAt DESC`
- 기간 축소 시 기존 Day 마커 보존 — `PlanService.updatePlan`이 마커 미변경
- 조회수 10분 중복 방지 — `post/view/PostViewService.kt` 의 `incrementIfEligible`
- 회원 탈퇴(정의서 마이페이지 › 회원 탈퇴 정책, 이 문서의 옛 1-4) — 즉시 비활성화, 세션 폐기, 참여 파티 정리는 `user/UserService.kt` 의 `withdrawUser`. 공유 화면의 작성자 표시 "(탈퇴한 사용자)"는 `user/dto/UserDisplay.kt` 의 `UserDisplay.of`. 30일 내 같은 소셜 계정 로그인 시 복구는 `user/UserAuthService.kt` 의 `restoreIfWithdrawn`. 30일 경과 계정 정리는 `user/WithdrawnUserPurgeScheduler.kt`(매일 04:00 KST)와 `user/WithdrawnUserPurgeService.kt` 의 `purge`
  - 정의서와 다른 점: 개인정보는 탈퇴 즉시가 아니라 30일 유예 뒤 정리에서 지움, 유예 기간에는 화면 표시만 가림(팀 결정 2026-11-24, 복구 시 원래 닉네임과 사진이 돌아옴). 탈퇴한 닉네임은 정리 때 풀림(이슈 #153 닫힘)
  - 남은 것: 탈퇴 확인 팝업 문구 "복구되지 않습니다"와 30일 복구 정책의 충돌은 앱 문구 쪽(해소 여부 미확인). 종료된 파티나 모집글에 연결된 탈퇴 회원 계획서는 정리 뒤에도 남기고 팀 결정 대기(2026-12-03)
- 파티장 탈퇴 시 가장 먼저 수락된 파티원에게 자동 위임, 혼자면 파티 삭제, 종료 파티는 탈퇴만 — `party/PartyExitService.kt`, `party/PartyExitProcessor.kt`
