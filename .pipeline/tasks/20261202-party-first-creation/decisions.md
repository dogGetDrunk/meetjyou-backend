# Spec 비평 결정

> 결정 값: `수용`, `기각-오판`(비평 전제가 틀림), `기각-범위`(intent 제외 범위), `기각-감수`(알려진 위험이나 결함을 남김, 고치는 대신 문서화 포함).
> `기각-범위`, `기각-감수`는 사람에게 묻고 `사람 승인` 칸에 승인자와 발언 원문을 적은 뒤에만 기록. 분류 없는 `기각`과 빈 승인 칸은 엔진이 거부.

| 라운드 (최대 2) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| r1 | C-r1-01 | 수용 | 두 ALTER로 나누면 두 번째 실패 시 재실행 불가. place.md의 단일 ALTER 규칙에 맞춰 한 문장으로, AT-003-6 dockerTest로 확인 | claude-opus-5-5 |  |
| r1 | C-r1-02 | 수용 | 현재 파티장 = HOST && JOINED(진행 상태 무관)로 권한, 표시, 목록 통일. 완료 파티 쓰기는 별도 완료 검사(400)가 막아 intent의 '진행 중인 파티의 JOINED HOST'와 쓰기 결과 동일. HOST 비JOINED 상태는 지금 생길 수 없음(파티장 탈퇴 거절, 강퇴 대상은 MEMBER) | claude-opus-5-5 |  |
| r1 | C-r1-03 | 수용 | `UserParty.isCurrentHost()` 한 곳에 두고 `verifyPartyHost`, `requireActiveHostMembership` 을 그 위에서 재구성. 파티 수정과 모집글 쓰기가 쓰는 헬퍼를 spec에 명시 | claude-opus-5-5 |  |
| r1 | C-r1-04 | 수용 | 행 수와 롤백은 mockk로 확인 불가. `CreatePartyIntegrationTest`(H2 통합)에 AT-001-1, AT-001-2, 같은 키 동시 요청 추가 | claude-opus-5-5 |  |
| r1 | C-r1-05 | 수용 | `PartyPostLostUpdateIntegrationTest`, `PartyLockFreshReadDockerTest` 의 `updatePost` 사례를 `updatePartyInfo` 로 이전, AT-003-8(정원 감소와 승인 동시) 추가 | claude-opus-5-5 |  |
| r1 | C-r1-06 | 수용 | 두 목록 쿼리에 party, party.place fetch 명시. AT-005-3 데이터에 서로 다른 placeId와 tourContentId | claude-opus-5-5 |  |
| r1 | C-r1-07 | 수용 | place.md의 `syncFromPost`, post `location` 문장이 틀리게 되어 함께 개정. SC7 '규칙 문서 두 개'를 '이 변경으로 틀리게 되는 규칙 문서 전부'로 읽는 해석이라 사람에게 물음 | claude-opus-5-5 | damiannlee, "place.md도 함께 고침 (Recommended)" |
| r1 | C-r1-08 | 수용 | 삭제 칸을 읽는 곳 목록을 spec에 추가. grep 결과 그 칸으로 거르거나 정렬하는 쿼리, 필터 없음. 사라지는 인덱스는 FK 보조 인덱스뿐이고 파티 쪽 FK 인덱스가 이미 있음 | claude-opus-5-5 |  |
| r1 | C-r1-09 | 수용 | 저장된 계획서와 같은 planUuid 재전송은 소유 확인 생략(TravelDestinationResolver 선례). 위임 뒤 파티장도 정원과 일정을 고칠 수 있어야 함. AT-003-4에 사례 추가 | claude-opus-5-5 |  |
| r1 | C-r1-10 | 수용 | 과거 시작 검사는 itinStart가 저장값과 다를 때만(서비스). 여행 시작 뒤에도 정원 등을 고칠 수 있게. AT-003-7 추가 | claude-opus-5-5 |  |
| r1 | C-r1-11 | 기각-감수 | 새 경로(완료 파티의 모집글 작성, 파티 정보 수정)도 기존 `validatePostWritable`/`validatePartyWritable` 과 같은 400 유지. CLAUDE.md '상태 거절은 409'와 어긋남을 알고 남김. 409 일괄 전환은 기존 경로까지 바꾸는 별도 작업으로 result.md 후속에 | claude-opus-5-5 | damiannlee, "기존과 같은 400 유지 (Recommended)" |
| r1 | C-r1-12 | 수용 | intent의 파티 정보 수정 범위(정원, 일정, 지역, 계획서)에 맞춰 name 제외. 이름은 기존 PATCH | claude-opus-5-5 |  |
| r1 | C-r1-13 | 수용 | AT-002-5(partyUuid 누락 400, 행 없음)와 AT-003-6에 party_id NOT NULL 확인 추가 | claude-opus-5-5 |  |

## 구현 후 검증 결정

> `logs/impl-verify-rN.md`의 `V-rN-NN` 항목. 값과 승인 규칙은 위와 같음. 구현을 결정에 맞게 고치면 `수용`, 이탈을 남기거나 결정을 코드에 맞춰 바꾸면 `기각-감수`(사람 승인).
> `수용` 항목을 고쳐 커밋하면 묻지 않고 다음 라운드. 상한에서 코드가 또 바뀌면 사람에게 묻고 표 밖에 `검증 상한 사람 승인: <커밋> <승인자, 발언 원문>` 한 줄.
> 2라운드부터 종결 확인. 직전 라운드 항목을 모두 결정한 뒤 다음 라운드, 보고서의 `## Follow-ups` 는 결정 행 없이 `result.md` 남은 후속 작업으로. `수용` 한 `[regression]` 은 그 라운드 fix diff 안 줄만 인정(밖이면 `기각-오판`).
> 비평 반영, 구현, `수용` 수정 중 intent 기준이 충돌하거나 intent가 다루지 않는 결정이 기존 전제(영구 계약) 변경, 되돌리기 어려운 결정, 성공 기준 해석 변경 중 하나면 정하기 전에 사람에게 물음(위 "묻지 않고"는 다음 라운드 실행에만 해당). 항목에서 나왔으면 그 행의 근거와 `사람 승인` 칸(승인자와 발언 원문)에, 아니면 표 밖에 `사람 결정: <결정> <승인자, 발언 원문>` 한 줄. 발언은 한 줄로(여러 줄은 ` / ` 로 잇고, 표 칸 안 파이프는 `\|`).
> 게이트가 보고서를 되돌릴 수 없다고 하면 사람에게 묻고 표 밖에 `되돌릴 수 없는 보고서 사람 승인: <보고서 이름> <승인자, 발언 원문>` 한 줄.

| 라운드 (최대 3) | 항목 | 수용/기각 | 근거 | 메인 설계자 | 사람 승인 |
|---|---|---|---|---|---|
| r1 | V-r1-01 | 수용 | AT-001-4 이름(공백, 최대 길이 경계와 초과)과 AT-003-7의 `UpdatePartyInfoRequest` 정원 범위, 종료 이전 사례를 `CreatePartyRequestValidationTest` 에 추가(spec.md:65의 두 요청 공용 배정대로). 같은 종류(요청 DTO 제약에 사례 없음) 점검: 두 요청의 나머지 제약(`location` 공백, `regionCode` 길이)은 이 태스크가 새로 만든 규칙이 아니고 기존 경로와 같은 애너테이션 | claude-opus-5-5 |  |
| r1 | V-r1-02 | 수용 | `UniqueConstraintConflictsTest` 에 `post.uk_post_party` → `PARTY_POST_ALREADY_EXISTS` 사례, `UniqueConstraintConflictsDockerTest` 에 실제 스키마 존재 확인(`MAPPED_CONSTRAINTS`)과 MySQL 중복 insert 매핑 사례 추가. MySQL REPEATABLE READ에서 경합이 실제로 거치는 경로를 이름 불일치까지 고정 | claude-opus-5-5 |  |
| r1 | V-r1-03 | 수용 | `TravelDestinationApiIntegrationTest` 에 파티 정보 수정 뒤 상세, 전체 목록, 사용자별 목록, 모집글 수정 응답의 정원, 일정, 장소 문자열, 지역이 모두 파티 새 값인지 HTTP로 확인하는 사례 추가. `PostPartySyncIntegrationTest` 는 읽기 트랜잭션을 mockk로 만든 서비스라 상세 응답을 만들 수 없어 HTTP 테스트에 둠(spec.md:61 배정에서 바뀜) | claude-opus-5-5 |  |

사람 결정 없음. V-r1-03 수정 중 드러난 같은 종류 결함(쿼리 수 테스트의 전역 통계에 `NotificationDispatcher` 2초 폴링이 섞이는 간헐 실패)을 `TravelDestinationApiIntegrationTest`, `PlanPartyWindowIntegrationTest` 두 헬퍼 모두 두 번 재고 작은 값을 쓰도록 고침(배경 잡음은 더하기만 하고 행마다 쿼리는 매번 반복되므로 N+1을 가리지 않음)
