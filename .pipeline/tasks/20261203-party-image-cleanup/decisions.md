# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| 1 | C-r1-01 | 기각-오판 | `PartyImgService.deletePartyImg`(`PartyImgService.kt:27`), `PostImgService.deletePostImg`(`PostImgService.kt:27`)는 `deleteObject` 두 번만 호출, 저장소 조회와 `CurrentUserProvider` 와 `@Transactional` 없음. 호스트 확인은 컨트롤러(`OracleObjectStorageController.kt` 의 `assertCurrentUserIsPostHost`, `assertCurrentUserIsHost`)에 있음 | Claude Opus 5.5 | |
| 1 | C-r1-02 | 기각-오판 | `INHERITED` 파티 이미지는 모집글 행을 조회해 그 uuid로 해석(`PartyImageDownloadService.kt` `originalSourceOf`, `thumbnailSourcesOf`). 모집글 행이 지워지면 이미 null(이미지 없음)로 해석되므로, 살아 있는 파티가 지워진 모집글의 파일을 가리키는 경우가 없음. 파일 삭제로 보이는 이미지가 바뀌지 않음 | Claude Opus 5.5 | |
| 1 | C-r1-03 | 수용 | `DeletePartyTest` 에 403 케이스, 통합 테스트에 탈퇴(혼자인 파티 2개, 한쪽만 모집글) 케이스와 삭제 없는 탈퇴(멤버 파티만) 케이스 추가. 탈퇴 경로의 여러 파티 삭제와 삭제할 파티가 없는 경우의 미삭제를 실제 경로로 확인 | Claude Opus 5.5 | |
| 1 | C-r1-04 | 수용 | `OrphanImageSweepSchedulerTest` 에 `findExistingUuids` 예외 케이스 추가(예외 미전파, 알림 1건, 그 페이지 삭제 없음) | Claude Opus 5.5 | |
| 1 | C-r1-05 | 수용 | 리스너에 테스트용 `internal fun awaitIdle(timeout)`(실행기에 표지 작업을 넣고 끝날 때까지 대기) 추가, 통합 테스트는 매 케이스 끝에 호출. latch는 `finally` 에서 해제 | Claude Opus 5.5 | |
| 1 | C-r1-06 | 기각-오판 | 비평 전제(스케줄러 스레드 1개)가 틀림: `ScheduleConfig.kt` `POOL_SIZE = 2`. 정리 작업이 오래 돌아도 `NotificationDispatcher` 는 남은 1개 스레드로 계속 돎. 04:00 탈퇴 정리와 겹치려면 그 작업이 30분 넘게 걸려야 함(유저 수 규모상 없음) | Claude Opus 5.5 | |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`).
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
