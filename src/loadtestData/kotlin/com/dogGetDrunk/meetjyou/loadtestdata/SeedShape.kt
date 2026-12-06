package com.dogGetDrunk.meetjyou.loadtestdata

import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * The fixed shape of seeded data. Users come in groups of [GROUP_SIZE]: the first hosts one party with
 * a post, all four are JOINED members of it (the three members through an ACCEPTED application, the
 * only way the app creates a membership), and the room holds the messages. References only go to the
 * same or an earlier group, which an earlier transaction has already committed.
 */
object SeedShape {
    const val GROUP_SIZE = 4
    const val PARTY_CAPACITY = 6
    const val MARKERS_PER_PLAN = 5
    const val COMP_PREFERENCES_PER_POST = 3
    const val VIEWED_PREVIOUS_GROUPS = 10
    const val DEFAULT_MESSAGES_PER_PARTY = 200
    const val SEED_EXTERNAL_ID_PREFIX = "loadtest-seed-"
    const val NICKNAME_DIGITS = 7
    const val MAX_USERS = 9_999_999

    // Spread of created_at values over the past month, so ordered reads see realistic ranges.
    private const val HISTORY_DAYS = 30L
    private const val TRIP_OFFSET_DAYS = 30L
    private const val TRIP_LENGTH_DAYS = 3L
    val HISTORY: Duration = Duration.ofDays(HISTORY_DAYS)
    val TRIP_OFFSET: Duration = Duration.ofDays(TRIP_OFFSET_DAYS)
    val TRIP_LENGTH: Duration = Duration.ofDays(TRIP_LENGTH_DAYS)
    val APPLICATION_LEAD: Duration = Duration.ofHours(1)

    // Seoul city hall; markers are spread around it.
    const val CENTER_LAT = 37.5665
    const val CENTER_LNG = 126.978
    const val MARKER_STEP = 0.001

    const val PARTY_NAME = "부하 테스트 파티"
    const val DESTINATION = "부하 테스트 여행지"
    const val PLAN_TITLE = "부하 테스트 계획"
    const val POST_TITLE = "부하 테스트 모집글"
    const val POST_CONTENT =
        "부하 테스트용 가짜 모집글입니다. 측정이 끝나면 정리 도구가 지웁니다. 함께 여행할 동행을 찾고 있어요. 일정과 숙소, 이동 수단은 채팅방에서 같이 정해요."
    const val MESSAGE_BODY = "부하 테스트 메시지입니다. 숙소와 이동 수단, 첫날 일정을 정리해서 공유할게요."
    const val MARKER_PLACE = "부하 테스트 장소"

    // Candidate third letters of the nickname prefix ("lt" + letter): the run takes the first free one.
    val NICKNAME_PREFIXES: List<String> = (('s'..'z') + ('a'..'r')).map { "lt$it" }

    fun nickname(prefix: String, userIndex: Int): String =
        "$prefix${userIndex.toString().padStart(NICKNAME_DIGITS, '0')}"

    fun externalId(userIndex: Int): String = "$SEED_EXTERNAL_ID_PREFIX$userIndex"

    fun uuid(): String = UUID.randomUUID().toString()

    fun timestamp(instant: Instant): Timestamp = Timestamp.from(instant)
}
