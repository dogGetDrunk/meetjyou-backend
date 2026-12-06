# Spec

## 요구사항

### REQ-001 실행 절차 문서

- 요구사항: `docs/ops/sbiz-quarterly-import.md` 에 새 파일 확인, 실행, 소요 시간, 실행 뒤 확인, 실행 기록 표. 사실마다 근거(코드 심볼, 실측 날짜와 태스크 키), 레포 기록으로 확인 못 한 사실은 `[미확인]`
- 수용 기준
  - API 경로 `/api/v1/admin/places/imports`(POST 202, 실행 중 409 `PLACE_IMPORT_IN_PROGRESS`), `/latest`(GET) = `PlaceImportController` + `ApiVersionConfig.V1`
  - 상태 값 `IDLE/RUNNING/SUCCEEDED/FAILED`, 필드 `dataName, startedAt, finishedAt, read, staged, skipped, inserted, updated, rematched, deactivated, failure` = `PlaceImportStatusResponse`
  - 실패 동작: 완전성 검사(시도별 활성 가게의 절반 미만 스테이징, 스테이징 0건) 실패와 다운로드 실패는 반영 전이라 `place` 무변경, 반영 중 실패는 비활성화 전 = `PlaceImportService.runImport`, `PlaceImportWriter.validateCompleteness`, `PlaceImportWriter.apply`
  - 알림: 성공과 실패 모두 Discord 운영 알림(`PlaceImportService.runGuarded`), 같은 종류 60초 중복 억제(`DiscordProperties.deduplicationWindowSeconds`)
  - 파일 조회: `SbizFileClient.RESOLVE_PATH` 와 `PlaceImportProperties` 의 공개 식별자로 `curl`, 2026-12-06 실제 조회값 기재
  - 비밀값과 서버 IP 없음
- 수용 테스트 ID: AT-001
- 테스트: 문서 변경이라 자동 테스트 대상 아님. 수용 기준은 자체 리뷰에서 코드 심볼 대조와 `grep` 으로 비밀값, IP 부재 확인. 기존 테스트는 `agent-pipeline gate` 로 그대로 통과 확인

### REQ-002 규칙 파일 안내

- 요구사항: `.claude/rules/place.md` SBIZ import 절에 문서 경로 한 줄
- 수용 기준: 안내 줄 존재, 줄 번호 참조 없음
- 수용 테스트 ID: AT-002
- 테스트: REQ-001과 같음(자체 리뷰)

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음

### DB 스키마

- 변경 없음

## 마일스톤

- 문서와 안내 한 줄 → gate → PR(#351 참조만)
