package com.dogGetDrunk.meetjyou.config

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode

/**
 * The Swagger front page text. The error code table is built from [ErrorCode] at startup, so a new
 * or changed code shows up on the next deploy without anyone editing documentation by hand.
 */
object ApiErrorDocs {

    private const val INTRO = "만나쥬 API 문서"

    private val RESPONSE_FORMAT = """
        ## 에러 응답

        에러가 나면 아래 형식으로 응답합니다. 분기는 `errorCode` 로 하세요.

        ```json
        { "status": 409, "errorCode": "PARTY_COMPLETED", "message": "Completed party is read-only", "values": ["<partyUuid>"] }
        ```

        - `status`: HTTP 상태 코드
        - `errorCode`: 아래 표의 코드 이름
        - `message`: 개발용 영어 설명(화면 문구로 쓰지 마세요)
        - `values`: 원인이 된 값(없으면 빈 배열)

        Spring 기본 예외(지원하지 않는 Content-Type, 허용되지 않는 Accept 등)는 `errorCode` 가 표에 있는 값이어도 `status` 와 `message` 가 Spring이 정한 값으로 옵니다.
    """.trimIndent()

    private val TABLE_HEADER = """
        ### 에러 코드

        | errorCode | HTTP | message |
        |---|---|---|
    """.trimIndent()

    private val COMPLETED_COMPANION = """
        ## 완료된 동행

        동행(옛 API의 파티)이 완료되면 쓰기 요청은 409 `PARTY_COMPLETED` 로 거절됩니다. 새 경로(`/posts/{postUuid}/...`)와 옛 경로(`/parties/{partyUuid}/...`)가 같습니다. 호스트 전용 API를 호스트가 아닌 사용자가 부르면 403이 먼저 옵니다.

        예외로 허용되는 요청과 이유:

        - 나가기: 완료된 뒤에도 동행을 떠날 수 있어야 함
        - 이미 이뤄진 상태의 재시도는 성공으로 답함: 거절 재시도, 완료 재호출, 이미 수락된(JOINED) 멤버의 수락 재시도, 같은 `Idempotency-Key` 와 같은 본문의 모집글 작성 재시도
        - 이미지 다운로드 PAR 발급: 읽기
        - 자기 상태만 바꾸는 요청: 채팅 읽음 표시, 알림 센터 읽음 표시, 모집글 조회수
        - 개인 계획서(`/plans`)의 수정, 마커 교체, 삭제: 동행 쓰기가 아님. 동행은 연결할 때 만든 자기 계획서를 보여 주므로 개인 계획서를 바꿔도 동행 화면은 그대로

        동행 계획서 수정(`PUT /posts/{postUuid}/plan`), 장소 교체(`PUT /posts/{postUuid}/plan/markers`)와 공지 저장(`PUT /posts/{postUuid}/plan/notice`), 모집글 삭제(`DELETE /posts/{postUuid}`)는 완료된 동행에서 409로 거절됩니다.

        채팅 전송(STOMP)은 완료된 동행에서 403 `CHATROOM_ACCESS_DENIED` 로 거절됩니다.
    """.trimIndent()

    fun description(): String = listOf(INTRO, RESPONSE_FORMAT, errorCodeTable(), COMPLETED_COMPANION)
        .joinToString(separator = "\n\n")

    internal fun row(name: String, status: Int, message: String): String =
        "| `${escape(name)}` | $status | ${escape(message)} |"

    private fun errorCodeTable(): String {
        val rows = ErrorCode.entries.joinToString(separator = "\n") { row(it.name, it.status.value(), it.message) }
        return "$TABLE_HEADER\n$rows"
    }

    // A pipe inside a cell would end the cell early and break every column after it.
    private fun escape(cell: String): String = cell.replace("|", "\\|")
}
