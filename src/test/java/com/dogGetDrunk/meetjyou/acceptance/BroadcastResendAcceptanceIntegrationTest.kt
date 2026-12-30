package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEvent
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEventHandler
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEventHandler
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsAgreementAction
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

// The scheduled dispatcher is replaced by a mock: it polls every two seconds and would change the
// status of the rows between a resend and the checks that follow it.
// A spec with the same configuration would share this Spring context and its database, so every
// test removes the rows it created.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    NotificationDispatcher::class,
)
class BroadcastResendAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTermsRepo: UserTermsRepository
    @Autowired private lateinit var preferences: UserNotificationPreferenceRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository
    @Autowired private lateinit var noticeEventHandler: NoticeBroadcastEventHandler
    @Autowired private lateinit var termsEventHandler: TermsReconsentEventHandler

    private val createdUserIds = mutableListOf<Long>()

    private fun newUser(role: Role = Role.USER, notified: Boolean = true): User {
        val tag = UUID.randomUUID().toString()
        val user = User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag, role)
        user.notified = notified
        val saved = users.saveAndFlush(user)
        createdUserIds.add(saved.id)
        return saved
    }

    private fun newAdmin(): User = newUser(Role.ADMIN, notified = false)

    /** Rows that reference a user, a notice or a terms version go before the row they point at. */
    private fun clearBroadcastRows() {
        jdbc.update("DELETE FROM notification_outbox")
        jdbc.update("DELETE FROM user_terms")
        jdbc.update("DELETE FROM user_notification_preference")
        jdbc.update("DELETE FROM notice")
        jdbc.update("DELETE FROM terms")
    }

    private fun removeCreatedRows() {
        clearBroadcastRows()
        users.deleteAllById(createdUserIds)
        createdUserIds.clear()
    }

    private fun newNotice(): Notice = notices.saveAndFlush(Notice("title", "body"))

    private fun saveTerms(status: TermsStatus, ageSeconds: Long): Terms = termsRepo.saveAndFlush(
        Terms(
            TermsType.TERMS_OF_SERVICE,
            UUID.randomUUID().toString().take(VERSION_LEN),
            "terms",
            true,
            "terms/key",
            "hash",
            status,
            Instant.now().minusSeconds(ageSeconds),
        ),
    )

    private fun publishPair(): Terms {
        saveTerms(TermsStatus.INACTIVE, TWO_HOURS)
        return saveTerms(TermsStatus.ACTIVE, ONE_HOUR)
    }

    private fun turnOff(user: User, type: NotificationType) {
        preferences.saveAndFlush(UserNotificationPreference(user, type, false))
    }

    private fun prefixOf(notice: Notice) = "notice:${notice.uuid}:"

    private fun prefixOf(terms: Terms) = "terms_reconsent:${terms.uuid}:"

    private fun saveRow(
        user: User,
        type: NotificationType,
        key: String,
        status: DeliveryStatus,
        delivered: String?,
    ): NotificationOutbox {
        val row = NotificationOutbox(
            user = user,
            type = type,
            title = "t",
            body = "b",
            dataJson = "{}",
            dedupKey = key,
            status = status,
        )
        row.deliveredTokenIds = delivered
        return outbox.saveAndFlush(row)
    }

    private fun saveNoticeRow(
        notice: Notice,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.NOTICE, "${prefixOf(notice)}${user.uuid}", status, delivered)

    private fun saveTermsRow(
        terms: Terms,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.TERMS_RECONSENT, "${prefixOf(terms)}${user.uuid}", status, delivered)

    private fun rowsFor(prefix: String): List<NotificationOutbox> =
        outbox.findAll().filter { it.dedupKey?.startsWith(prefix) == true }.sortedBy { it.id }

    private fun snapshot(rows: List<NotificationOutbox>) = rows.map { it.id to it.status }

    private fun post(path: String, admin: User, body: String): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(admin.uuid, admin.role))
        return rest.postForEntity(path, HttpEntity(body, headers), String::class.java)
    }

    private fun resend(notice: Notice, admin: User, body: String = "{}") =
        post("/api/v1/notices/${notice.uuid}/broadcast", admin, body)

    private fun resend(terms: Terms, admin: User) =
        post("/api/v1/terms/${terms.uuid}/reconsent-broadcast", admin, "{}")

    private fun assertQueued(response: ResponseEntity<String>, recipients: Int) {
        response.statusCode shouldBe HttpStatus.OK
        mapper.readTree(response.body).path("recipientCount").asInt() shouldBe recipients
    }

    private fun assertConflict(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.CONFLICT
        mapper.readTree(response.body).path("errorCode").asText() shouldBe ERROR_ALREADY_SENT
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            clearBroadcastRows()
            jdbc.update("UPDATE user SET notified = false")
        }

        afterEach { removeCreatedRows() }

        given("AC14 and AC28 notice broadcast resend with partial permanent failures") {
            `when`("admin resends with critical=false and critical=true") {
                then("queues only eligible undelivered DEAD recipients as new rows and keeps the old rows") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val deadEligible = newUser()
                    val deadPrefOff = newUser()
                    turnOff(deadPrefOff, NotificationType.NOTICE)
                    val deadWithdrawn = newUser()
                    deadWithdrawn.withdraw(Instant.now())
                    users.saveAndFlush(deadWithdrawn)

                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    val expiredRow = saveNoticeRow(notice, deadEligible, DeliveryStatus.DEAD)
                    jdbc.update(
                        "UPDATE notification_outbox SET created_at = ? WHERE id = ?",
                        Timestamp.from(Instant.now().minusSeconds(EXPIRED_AGE)),
                        expiredRow.id,
                    )
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, deadPrefOff, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    saveNoticeRow(notice, deadWithdrawn, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    val before = snapshot(rowsFor(prefix))
                    val resendStart = Instant.now().minusSeconds(CLOCK_LEEWAY)

                    assertQueued(resend(notice, admin, """{"critical":false}"""), recipients = 1)
                    val afterFirst = rowsFor(prefix)
                    snapshot(afterFirst.dropLast(1)) shouldBe before
                    val newRow = afterFirst.last()
                    newRow.dedupKey shouldBe "$prefix${deadEligible.uuid}"
                    newRow.status shouldBe DeliveryStatus.PENDING
                    newRow.attempts shouldBe 0
                    newRow.createdAt shouldBeGreaterThanOrEqualTo resendStart

                    assertQueued(resend(notice, admin, """{"critical":true}"""), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${deadPrefOff.uuid}"
                }
            }
        }

        given("AC14 and AC28 terms reconsent resend with partial permanent failures") {
            `when`("admin resends terms reconsent") {
                then("queues only currently eligible undelivered DEAD recipients and keeps the old rows") {
                    val admin = newAdmin()
                    val current = publishPair()
                    val prefix = prefixOf(current)
                    val eligible = newUser()
                    val partial = newUser()
                    val consentOff = newUser()
                    val prefOff = newUser()
                    listOf(eligible, partial, prefOff).forEach {
                        userTermsRepo.saveAndFlush(UserTerms(current, it, TermsAgreementAction.AGREED))
                    }
                    userTermsRepo.saveAndFlush(UserTerms(current, consentOff, TermsAgreementAction.WITHDRAWN))
                    turnOff(prefOff, NotificationType.TERMS_RECONSENT)
                    saveTermsRow(current, eligible, DeliveryStatus.DEAD)
                    saveTermsRow(current, partial, DeliveryStatus.DEAD, delivered = "[1]")
                    saveTermsRow(current, consentOff, DeliveryStatus.DEAD)
                    saveTermsRow(current, prefOff, DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefix))

                    assertQueued(resend(current, admin), recipients = 1)

                    val rows = rowsFor(prefix)
                    snapshot(rows.dropLast(1)) shouldBe before
                    rows.last().dedupKey shouldBe "$prefix${eligible.uuid}"
                }
            }
        }

        given("AC15 resend with no eligible recipients") {
            `when`("only SENT, PENDING, SENDING, partial DEAD, or ineligible DEAD rows exist") {
                then("returns 409 BROADCAST_ALREADY_SENT without changing the outbox") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefixOf(notice)))

                    assertConflict(resend(notice, admin))
                    snapshot(rowsFor(prefixOf(notice))) shouldBe before
                }
            }
        }

        given("AC16 repeated resend after a first resend") {
            `when`("first resend succeeded for one user and failed DEAD again for another") {
                then("second resend queues only the user whose resend ended DEAD, then rejects once queued") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val userA = newUser()
                    val userB = newUser()
                    saveNoticeRow(notice, userA, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, userB, DeliveryStatus.DEAD)

                    assertQueued(resend(notice, admin), recipients = 2)
                    val resent = rowsFor(prefix).drop(2)
                    val resentA = resent.first { it.dedupKey == "$prefix${userA.uuid}" }
                    val resentB = resent.first { it.dedupKey == "$prefix${userB.uuid}" }
                    resentA.status = DeliveryStatus.SENT
                    resentB.status = DeliveryStatus.DEAD
                    outbox.saveAllAndFlush(listOf(resentA, resentB))

                    assertQueued(resend(notice, admin), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${userB.uuid}"

                    assertConflict(resend(notice, admin))
                }
            }
        }

        given("AC17 user who joined after the initial broadcast") {
            `when`("only SENT rows exist for earlier users and a new user exists") {
                then("does not queue the new user and returns 409") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    newUser()

                    assertConflict(resend(notice, admin))
                    rowsFor(prefixOf(notice)).size shouldBe 1
                }
            }
        }

        given("AC18 broadcast with no existing outbox rows") {
            `when`("admin resends a notice with zero rows") {
                then("queues every current eligible recipient") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val u1 = newUser()
                    val u2 = newUser()

                    assertQueued(resend(notice, admin), recipients = 2)
                    rowsFor(prefix).map { it.dedupKey } shouldContainExactlyInAnyOrder
                        listOf("$prefix${u1.uuid}", "$prefix${u2.uuid}")
                }
            }
        }

        given("AC19 automatic broadcast events when DEAD rows exist") {
            `when`("NoticeBroadcastEvent and TermsReconsentEvent arrive again") {
                then("skips without inserting any new outbox row") {
                    val notice = newNotice()
                    val current = publishPair()
                    val user = newUser()
                    userTermsRepo.saveAndFlush(UserTerms(current, user))
                    saveNoticeRow(notice, user, DeliveryStatus.DEAD)
                    saveTermsRow(current, user, DeliveryStatus.DEAD)

                    noticeEventHandler.on(NoticeBroadcastEvent(notice.uuid, notice.title, notice.body, false))
                    termsEventHandler.on(TermsReconsentEvent(current.uuid, current.type, current.displayText))

                    rowsFor(prefixOf(notice)).size shouldBe 1
                    rowsFor(prefixOf(current)).size shouldBe 1
                }
            }
        }
    }

    private companion object {
        const val ERROR_ALREADY_SENT = "BROADCAST_ALREADY_SENT"
        const val NICK_LEN = 10
        const val VERSION_LEN = 20
        const val ONE_HOUR = 3600L
        const val TWO_HOURS = 7200L
        const val EXPIRED_AGE = 90000L
        const val CLOCK_LEEWAY = 5L
    }
}
