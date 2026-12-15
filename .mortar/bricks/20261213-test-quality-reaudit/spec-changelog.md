# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-14 | REQ-004, REQ-005 | 서버 전역 상태 스펙 목록화, 템플릿 완료 표시, DB 삭제를 약한 참조 기준으로, 빈 DB 되돌림은 지우고 다시 만들기, 반복 실행 동일성 요구 | C-r1-01, C-r1-02, C-r1-03, C-r1-10, C-r1-13 | claude-opus-5-5 |
| 2026-12-14 | REQ-006, REQ-007 | 관문 단계 2a(반복 실행 동일성), 진단 실행 정의, 시간 초과 기준 2.5%(리허설)와 5%(본 측정), 메모리 오류 하한 2, 조기 중단 분모와 2배 규칙, 시간 한도 보정 대상 패키지 확대 | C-r1-02, C-r1-04, C-r1-06, C-r1-08, C-r1-12 | claude-opus-5-5 |
| 2026-12-14 | 용어, REQ-008, REQ-009 | 지문 대상 확대와 인자 기록, 로그 보존 목록 확대, `docker run --rm` 과 trap | C-r1-05, C-r1-07, C-r1-11 | claude-opus-5-5 |
| 2026-12-14 | REQ-004 | 개별 스펙 파일 diff 규칙(준비 줄과 import만) | C-r1-09 사람 결정 | claude-opus-5-5 |
| 2026-12-14 | REQ-003 | `-PpitestUnitSize` 를 `JavaExec` 인자 제공자로 전달 | Gradle 플러그인 1.19.0에 `mutationUnitSize` 설정이 없고 실행 때 인자를 `setArgs` 로 바꿈(바이트코드 확인) | claude-opus-5-5 |
| 2026-12-14 | REQ-005, 확정 인터페이스 | 측정 프로퍼티를 `meetjyou.measurement`(`reset`/`noreset`) 하나로, 반복 실행은 프로퍼티 대신 `measurementRepeat` 태스크, `MeasurementContextRegistry` 를 공용 소스 세트 `measurement` 로 | 되돌림 끔/켬과 측정 실행 여부를 한 값으로 읽어 두 소스 세트가 같은 판단을 함. 반복 실행은 JUnit 런처로 한 JVM에서 두 번 실행하는 편이 Gradle 테스트 태스크 안에서 반복하는 것보다 단순. 복사 대신 공유로 한 코드만 유지 | claude-opus-5-5 |
| 2026-12-14 | REQ-005 | DB 주인을 정적 초기화로 한정, 되돌림을 Flyway 상태 세 갈래(최신, 일부, 없음)로 | 스펙 인스턴스 DB는 실행마다 새로 생김. `@DataJpaTest` 컴패니언 DB는 Spring Flyway가 최신까지 적용하고, 지우고 다시 만들면 캐시된 컨텍스트가 깨짐 | claude-opus-5-5 |
| 2026-12-14 | REQ-004 | `LoadtestSeedDockerTest` 자기 컨테이너 유지, 바뀌는 스펙 파일 목록 고정, 서버 전역 상태 조사 결과와 다이제스트 비우기 스펙 직렬화 | 버퍼 풀 단언의 전제 보존(SC9 단언 불변), C-r1-09, C-r1-01 | claude-opus-5-5 |
| 2026-12-14 | 용어 | 측정 정의와 지문 대상에 `src/measurement` 추가 | 공용 소스 세트로 옮긴 `MeasurementContextRegistry` 가 측정 정의의 일부 | claude-opus-5-5 |
| 2026-12-14 | 확정 인터페이스, 용어 | 측정 스크립트 구성 확정(`measure_lib.sh`, `pit_summary.py`, `gate_rules.py`, `run_kover.sh`, `rehearse.sh` 단계 인자), 지문 대상에 `pit_summary.py`, `gate_rules.py` | 판정 계산을 한 모듈에 두어 실행 중 조기 중단과 패키지 끝 판정이 같은 기준을 씀. 진단 실행은 관문 단계(`resetoff`)와 이전 `diag_runs.sh` 로 나뉨 | claude-opus-5-5 |
| 2026-12-14 | REQ-008 | PIT 출력을 Gradle 로깅 대신 측정 스크립트의 파이프로 직접 보냄(`-PpitestOutput`), 스크립트가 파이프를 직접 열어 두고 Gradle이 끝나면 닫음 | `--no-daemon` 은 일회용 데몬을 띄우고 PIT 출력 전부를 데몬 로그로 복사함(이전 브릭 최대 2GB). 클라이언트 옵션을 맞춰도 데몬이 뜸(실측, `analysis/gate-log.md`). 파이프를 스크립트가 쥐지 않으면 Gradle이 PIT 전에 실패할 때 읽는 쪽이 영원히 멈춤(리허설에서 발생). 데몬 로그 삭제는 대비책으로 유지 | claude-opus-5-5 |
| 2026-12-14 | REQ-009 | 건너뜀 검사 고정 입력을 `fixtures/pit-skip-verbose.txt` 로 다시 만듦 | 이전 브릭의 `.log` 고정 입력은 저장소 무시 규칙(`*.log`)에 걸려 커밋되지 않음. 형식은 리허설의 실제 실행으로 다시 확인 | claude-opus-5-5 |
| 2026-12-14 | REQ-003 | Descartes 실행은 `-PpitestMutators` 가 없으면 연산자를 지정하지 않음 | Descartes는 자기 연산자(메서드 본문 제거)를 씀, `DEFAULTS` 는 gregor 연산자 묶음 | claude-opus-5-5 |
| 2026-12-14 | REQ-003, 측정 정의 | `test` 의 PIT 시간 한도 기본값 30초 → 120초(dockerTest와 같음) | 변이가 테스트가 기다리는 일을 막으면 테스트가 자기 대기 한도까지 기다리다 실패하는데 30초에서는 PIT가 먼저 끊어 TIMED_OUT으로 분류. `chat` 진단에서 30초 TIMED_OUT 27/317, 120초 0이고 27개 모두 KILLED(`analysis/gate-log.md`). 30초 유지 시 SC13a(5%)를 넘음. 비용은 `chat` 56분 → 96분 | claude-opus-5-5 |
| 2026-12-14 | REQ-008 | 컨텍스트 캐시 통계 줄은 캐시 크기가 새 최댓값일 때만 남김 | 테스트마다 한 줄이라 남긴 로그의 약 90%(`auth` 29만 줄, control test 전체 406MB). 분석에는 패키지별 최대 크기만 필요 | claude-opus-5-5 |
| 2026-12-14 | REQ-004, REQ-008 | 측정용 MySQL: 연결 상한 2000(작업 JVM당 500), 이진 로그 끔, 스크립트가 끝난 작업 JVM의 테스트 DB를 1분마다, 패키지 끝에 전부 지움. 패키지별 연결과 메모리를 `data/mysql.tsv` 에 기록 | control dockerTest가 디스크 상한(5GB)에 걸려 멈춤(남은 테스트 DB가 증가분의 83%), `party` 대조군 검출 3건이 "Too many connections" 때문(`analysis/gate-log.md`) | claude-opus-5-5 |
| 2026-12-15 | REQ-004, REQ-008 | 측정 실행에서 Ryuk를 켜고, 자기 컨테이너를 띄우는 스펙이 끝나면 그 JVM이 띄운 테스트 컨테이너를 지움(`MeasurementTestContainers`). 패키지마다 이 체크아웃의 작업 JVM(작업 폴더로 확인)과 테스트 컨테이너를 정리. 공유 서버를 감시해(`data/watch.tsv`) 서버가 멈추면 그 패키지를 즉시 중단하고 종료 기록을 남김(`--rm` 제거). 실패 줄에 가장 안쪽 원인을 붙임 | 진단 2차에서 공유 서버가 메모리 부족으로 멈춤(살아 있는 작업 JVM 안에 테스트 컨테이너가 쌓임), 멈춘 실행의 작업 JVM이 몇 시간 남음(`analysis/gate-log.md` 12-14 20:23) | claude-opus-5-5 |
| 2026-12-15 | REQ-004 | `PlaceDb` 연결을 문장마다 새로 여는 대신 스펙 클래스가 끝날 때 닫는 작은 풀로(`PlaceDbPools`), 측정 리스너의 스펙 종료 판정을 엔진 바로 아래 노드로 | 진단 3차 `place` 에서 연결이 서버에 닿기 전에 끊김 510건(서버 쪽 연결 오류 0, 받은 연결 초당 약 220개). 단언과 케이스는 그대로 | claude-opus-5-5 |
| 2026-12-15 | REQ-004 | 측정 공유 서버에 스펙 단위 읽기-쓰기 잠금(`MeasurementServerGate`), 서버 전체 카운터를 읽는 스펙(`PlaceSearchCostDockerTest`)만 단독 실행 | 진단 4차 대조군 검출 12건이 모두 이 스펙의 서버 전체 카운터 단언, 부하 재현 실험으로 확인(`analysis/gate-log.md` 12-15 07:43). 단언과 케이스는 그대로 | claude-opus-5-5 |
| 2026-12-15 | REQ-004, REQ-008 | 측정 리스너가 스펙 클래스가 끝날 때마다 MockK `clearAllMocks()` 를 부름. 측정 스크립트가 작업 JVM 힙 상위 클래스를 약 5분마다 `data/heap.tsv` 에 기록 | 진단 4차와 5차 메모리 오류: MockK가 가짜 객체와 답(지역 목록)을 계속 붙잡아 작업 JVM 힙에 쌓임, 실험으로 확인(`analysis/gate-log.md` 12-15 10:20). 단언과 케이스는 그대로 | claude-opus-5-5 |
