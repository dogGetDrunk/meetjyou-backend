# 사용자 행동 모델 (실사용 패턴 부하 테스트)

> 실사용 패턴 시나리오(`RealisticUsageSimulation`)가 따르는 모델. 숫자는 코드의 `BehaviorModel` 상수와 같은 값이고, 요청 이름은 `Catalog` 와 같음. 측정 방식은 `docs/loadtest/measurement-protocol.md` .

## 근거와 표시

- 화면 흐름(어느 화면에서 무엇을 눌러 어떤 순서로 부르는지): iOS 앱 `dogGetDrunk/Meetjyou_iOS` main `772aa14` (2026-11-02) 코드와 Figma 화면 목록(파일 `4IzKGO3RWXsXXpDL2F6lEo`, 페이지 "★★★ UI 완성 ver.★★★")
- iOS 앱 뒤에 서버 API가 바뀐 호출(파티 먼저 만들기, 신청 경로 등): 서버 현재 API와 노션 기능정의서, 작업 258(파티 중심 전환, 12/2) 기준으로 맞추고 **서버에 맞춤** 으로 표시
- 표시: **확인** = 앱 코드, Figma, 노션, 서버 코드로 확인 / **가정** = 실사용 트래픽이 없어(출시 전) 정한 값, 이유를 함께 적음
- 다시 볼 것: iOS 미머지 브랜치 `feature/party-apply-form-and-request-dedup` (2026-11-30)의 `InFlightRequestSharer` 가 같은 GET 동시 요청을 하나로 합침. 머지되면 앱 열기의 `GET /users/me/parties` 2회가 1회로 줄 수 있어 이 문서와 `Flows.appOpen` 을 다시 맞춤

## 가상 사용자와 세션

- 가상 사용자 하나 = 앱 세션 하나(사람 결정). 세션 도착률(초당 세션 수)로 주입
- 세션 = 계정 하나를 빌려 앱 열기 → 사용자 유형별 화면 흐름 → 계정 반납
- 세션 상한 **120초** (가정): 흐름 사이마다 경과 시간을 보고 넘으면 세션 끝. 예열(120초)이 상한 이상이라 유지 구간이 정상 상태에서 시작함
- 한 계정을 두 세션이 동시에 쓰지 않음(채팅 연결과 읽음 표시가 섞이지 않게)

### 사용자 유형과 비율 (가정)

| 유형 | 비율 | 세션 구성(앱 열기 뒤) | 이유 |
|---|---|---|---|
| 둘러보기 | 55% | 60% 확률로 스크롤 1~2페이지 → 상세 1~3개(상세마다 30% 확률로 작성자 프로필) → 30% 알림 → 10% 마이페이지 | 동행 찾기 앱은 대부분 글을 훑고 상세를 봄 |
| 신청자 | 15% | 상세 1개와 신청서 작성 후 신청 → 50% 알림 | 상세를 본 일부가 신청 |
| 파티장 | 10% | 알림(모집 현황 탭에서 대기 신청 1건 수락) → 30% 모집글 작성 | 신청을 처리하는 쪽, 작성은 드묾 |
| 채팅 | 20% | 채팅 목록 → 방 입장(STOMP 연결) → 메시지 1~3개 → 나가기 → 20% 알림 | 파티가 성사된 사용자는 채팅을 자주 엶 |

### 쉬는 시간 (가정, 균등 분포)

| 구간 | 범위 | 이유 |
|---|---|---|
| 화면 사이 | 3~8초 | 탭 이동과 화면 훑기 |
| 상세 읽기 | 5~15초 | 글 본문과 일정 읽기 |
| 신청서 작성 | 10~20초 | 신청 메모(최대 500자) 짧게 작성 |
| 모집글 작성 | 20~40초 | 제목, 본문, 일정 입력 |
| 채팅 메시지 사이 | 3~10초 | 짧은 메시지 주고받기 |

### 읽는 데이터 분포

- 목록: 최신순(`sort=createdAt,DESC`) 0페이지부터 10개씩, 스크롤은 다음 페이지 차례로(확인: `PostsViewModel.loadMore`)
- 상세: 그 세션이 본 목록 행 중 **가짜 계정이 쓴 글** 에서 균등 무작위, 없으면 픽스처 글에서 균등 무작위(가정)
- 데이터 규모(글 수, 큰 데이터 단계)는 적재 도구 태스크(`20261207-loadtest-seed-cleanup`) 몫. 이 모델은 "목록 앞쪽 페이지를 읽는다"까지만 정함

## 흐름별 호출 묶음

> 이름은 결과 요약표의 요청 이름(코드 `Catalog`)과 같음. 순서대로 부름. 앱이 병렬로 보내는 호출은 순차로 보냄(가정: 총 호출 수는 같고 한 사용자의 순간 동시성만 낮아짐). PAR 요청은 PAR 세션에만(측정 규약의 PAR 정책).

| 흐름 (`Flows`) | 호출 순서 (요청 이름) | 근거 | 표시 |
|---|---|---|---|
| `app-open` 앱 열기 | `GET /posts` (size=1, 연결 예열) → `GET /users/me/parties` (채팅 배지) → `GET /users/me/parties` (라운지 가까운 파티) → `GET /posts` (0페이지, 재시도와 이중 요청) → `POST /posts/img/thumbnail/par/download` → `POST /users/img/profile/thumbnail/par/download` | `UI/Screen/Splah/SplashScreen.swift` `prewarmConnectionIfNeeded`, `UI/Screen/Main/MainScreen.swift` 와 `VM/ChatBadgeStore.swift` `refresh`, `UI/Screen/Main/Lounge/LoungeView.swift` `loadNearestParty`, `VM/PostsViewModel.swift` `hedgedGetPosts` `loadWithRetry` `loadCardBacks` | 확인 |
| `lounge-scroll` 라운지 스크롤 | `GET /posts` (다음 페이지) → `POST /posts/img/thumbnail/par/download` → `POST /users/img/profile/thumbnail/par/download` | `VM/PostsViewModel.swift` `loadMore`, `loadCardBacks` | 확인 |
| `post-detail` 글 상세 | `GET /posts/{uuid}` → `POST /posts/{uuid}/img/original/par/download` → `GET /users/{uuid}/basic-info` (작성자, 탈퇴 아니면) → `POST /users/img/profile/thumbnail/par/download` (이미지 있고 캐시 없을 때) | `UI/Screen/Post/Detail/PostDetailView.swift` `loadAssets` `loadAuthor` | 확인 |
| `profile` 작성자 프로필 | `GET /users/{uuid}/basic-info` → `POST /users/img/profile/thumbnail/par/download` → `GET /posts/author/{uuid}` → `POST /posts/img/thumbnail/par/download` | `UI/Screen/Profile/UserProfileView.swift` `loadAll` | 확인 |
| `apply` 신청 | 글 상세 묶음 → (신청서 작성) → `POST /parties/{uuid}/join-requests` | `UI/Screen/Post/Detail/PostDetailView.swift` 와 `Backend/API/Party/PartyAPI.swift` `applyToParty`, 경로는 서버 `PartyController.requestJoinParty` | 서버에 맞춤 |
| `alerts` 알림 | `GET /notification-center/notices` → `GET /notification-center/received-applications` → `GET /notification-center/sent-applications` → `POST /notification-center/notices/read` → 보낸 신청의 글마다 `GET /posts/{uuid}` (최대 10개) 와 `POST /posts/img/thumbnail/par/download` (행마다 1개짜리 묶음) → `POST /notification-center/sent-applications/read` | `UI/Screen/Alert/AlertScreen.swift`, `VM/AlertVM.swift` `loadAll` `loadSentPosts` `markNoticesRead` `markSentRead`, `UI/Screen/Alert/AlertPostThumbnail.swift` | 확인(최대 10개는 가정: 화면에 보이는 행만 이미지 로드) |
| `host-alerts-approve` 파티장 알림과 수락 | 알림 묶음(마지막 읽음 표시 제외) → `POST /notification-center/received-applications/read` → `POST /parties/{uuid}/join-requests/{applicant}/approve` (대기 신청 1건) | `VM/AlertVM.swift` `markReceivedRead`, `VM/PartyViewModel.swift` `processJoinAction`, `UI/Screen/Alert/RecruitmentManageView.swift` | 확인 |
| `create-party-post` 모집글 작성 | (작성) → `POST /parties` → `POST /posts` (`partyUuid`) → `GET /users/me/parties` → 라운지 0페이지 새로고침 | 노션 작업 258(파티 먼저 만들고 글은 선택, 파티당 글 1개), 서버 `PartyController` `PostController` . 새로고침은 `VM/PostsViewModel.swift` `createPost` 뒤 `refresh` | 서버에 맞춤 |
| `chat` 채팅 | `GET /users/me/parties` (채팅 목록) → `GET /chat/rooms/{uuid}/messages` (size=30) → `WS open /ws-chat` → `STOMP CONNECT` → SUBSCRIBE `/user/queue/errors` 와 `/sub/chat/room/{uuid}` → `POST /chat/rooms/{uuid}/read` → 메시지마다 `STOMP SEND echo` → 연결 닫기 → `GET /users/me/parties` | `UI/Screen/Main/Chat/ChatView.swift`, `UI/Screen/Main/Chat/ChatRoomView.swift` (onAppear, onDisappear), `VM/ChatViewModel.swift`, `Backend/API/Chat/ChatAPI.swift` | 확인 |
| `my-page` 마이페이지 | `GET /users/{uuid}/basic-info` (자기 자신) → 50% 확률로 `GET /posts/author/{uuid}` (자기 자신) | `UI/Screen/Main/MyPage/MyPageView.swift`, `UI/Screen/Main/MyPage/Subview/MyPostsView.swift` | 확인(50%는 가정) |

- 수락 호출 빈도: 파티장 세션은 자기 파티에 대기 신청이 있을 때만 수락함. 신청은 세션이 본 가짜 글의 파티로 흩어지므로 수락 표본은 다른 API보다 훨씬 적음(계정 n개, 단계당 신청 k건이면 파티장 세션 하나가 수락할 확률 약 k/n). 낮은 단계에서는 "실행 안 됨"이나 "표본 부족"이 정상(로컬 0.1, 0.2 단계에서 0건)

### STOMP 연결 (확인)

- 연결은 채팅방 화면이 열려 있는 동안만. 연결당 CONNECT 1회, native header `Authorization` 과 `roomUuid`, heart-beat `0,0`
- 보낸 메시지는 방 구독으로 돌아오는 자기 방송(본문에 보낸 문구 포함)을 5초 안에 받아야 성공(`STOMP SEND echo`). SUBSCRIBE는 서버가 RECEIPT를 보내지 않아 따로 재지 않고, 구독 실패는 첫 메시지의 방송 미수신으로 드러남

## 앱 동작 반영

| 앱 동작 | 시나리오 반영 | 표시 |
|---|---|---|
| 목록 0페이지 이중 요청(2.5초 안에 답이 없으면 같은 요청 하나 더) | 답이 2.5초를 넘으면 같은 요청을 한 번 더 보냄. 앱은 첫 요청이 진행 중일 때 병렬로 보내지만 여기서는 늦은 답 뒤에 보냄 | 확인(병렬 아님은 가정) |
| 목록 재시도(3회, 0.5초와 1초 간격) | 실패하면 같은 간격으로 최대 2번 더 | 확인 |
| 썸네일 PAR 묶음 | 새로 보인 카드의 글 uuid 전부(캐시 없는 것)를 한 요청으로, 50개 상한 | 확인 |
| 이미지 캐시 | 세션 안에서만 유지. 가짜 글과 가짜 계정은 이미지가 없어 로드가 실패하므로 캐시에 남지 않고 목록을 다시 불러올 때마다 다시 요청. 다른 작성자의 글 썸네일은 한 번 요청하면 캐시(가정: 실제 글은 이미지가 있음) | 가정 |
| 알림 행 이미지 | 행마다 1개짜리 PAR 요청(묶지 않음) | 확인 |
| 피드 캐시 5분 | 세션 하나가 5분을 넘지 않아(상한 120초) 반영할 일 없음 | 확인 |
| 토큰 갱신 | 계정 파일의 토큰을 그대로 씀(갱신 흐름은 측정 밖) | 가정 |

### PAR 세션 하나의 OCI 호출 추정

- 서버는 썸네일 묶음의 uuid마다 OCI PAR 생성 호출을 1번씩 순서대로 함(존재 확인 없음, `PostImgService.createPostThumbnailImgDownloadPars` ). 원본 PAR도 1번
- 앱 열기 목록 묶음 약 10 + 상세 원본 1~3 + 알림 행 0~10 + 프로필(이미지 있는 작성자만, 가짜 계정은 0) → **세션당 약 12~20건** (가정, 규약의 예산 계산에 씀)

## 가짜 데이터 경계

> 가짜 사용자 = 계정 파일의 사용자 + 선택 파일(`FAKE_AUTHORS_FILE`, 적재 도구가 만든 가짜 작성자). 경로에 들어가는 uuid는 `FakeDataGuard` 가 만든 `FakeTarget` 만 받음(코드로 강제, `Api.path` ).

| 경로의 uuid | 허용 규칙 |
|---|---|
| `GET /posts/{uuid}`, 원본 PAR의 글 | 목록 행의 작성자가 가짜 사용자, 픽스처 글, 세션이 만든 글, 보낸 신청의 글 중 위에 해당하는 것 |
| `POST /parties/{uuid}/join-requests` | 위 글의 파티(작성자가 가짜), 픽스처 파티, 세션이 만든 파티 |
| `POST /parties/{uuid}/join-requests/{applicant}/approve` 의 파티와 신청자 | 파티는 위와 같고 신청자는 가짜 사용자 |
| `GET /users/{uuid}/basic-info`, `GET /posts/author/{uuid}` | 가짜 사용자(자기 자신 포함) |
| `GET /chat/rooms/{uuid}/messages`, `POST /chat/rooms/{uuid}/read`, `STOMP CONNECT` 의 `roomUuid` | 픽스처 방, 세션이 만든 파티의 방 |

- **예외(대상을 고를 수 없는 조회)**: `GET /posts` (목록), `GET /users/me/parties`, `GET /notification-center/*` 와 읽음 표시. 응답에 실제 글이 섞일 수 있으나 조회수와 데이터를 바꾸지 않음
- **PAR 묶음 본문**: 목록에 보인 실제 글과 실제 작성자의 uuid가 들어갈 수 있음(앱과 같음). PAR 생성은 데이터를 바꾸지 않지만 OCI 호출 수에 들어감(측정 규약의 PAR 집계)
- 실제 글 조회수: 상세 조회는 가짜 글만이라 오르지 않음. 실제 파티: 신청, 수락, 채팅 대상이 아님
- 신청은 파티장에게 알림 이벤트를 만듦(가짜 파티장에게만). 가짜 계정은 기기 토큰이 없어 실제 푸시 발송 부하는 측정 밖

## 반영하지 않은 것

- 검색 화면(앱이 관광공사 사진 API를 직접 부르고 서버 `/places/search` 는 아직 안 씀), 여행 탭(로컬 즐겨찾기), 필터와 정렬(Figma에만 있음)
- 가입, 로그인, 온보딩, 토큰 갱신(계정은 미리 발급), 앱의 OCI 직접 업로드와 다운로드, 푸시 발송
- 계획서 화면(`GET /plans/{uuid}`): 가짜 글에 계획서를 붙이지 않아 제외. 큰 데이터 단계에서 적재 도구가 계획서를 만들면 다시 봄
