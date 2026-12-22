package com.dogGetDrunk.meetjyou.acceptance.noticetime

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.PayloadApplicationEvent
import org.springframework.test.context.ActiveProfiles
import java.util.concurrent.ConcurrentLinkedQueue

/** A notice change tells nobody by push: no NotificationEvent and no outbox row (AC7). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class NoticeSilenceAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ConfigurableApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val api get() = board.api

    private class Change(val name: String, val stored: String?, val sent: String?)

    init {
        extensions(SpringExtension())

        RouteFamily.entries.forEach { family ->
            given("AC7 $family 경로의 공지 쓰기") {
                CHANGES.forEach { change ->
                    then("AC7 $family ${change.name}: 푸시와 NotificationEvent가 없다") { silent(change, family) }
                }
            }
        }
    }

    private fun silent(change: Change, family: RouteFamily) {
        val scene = board.planned()
        val member = api.user()
        val people = listOf(scene.host, member)
        // Joining does notify, so an empty list below means silence and not a deaf listener.
        heardBy(people) { api.join(scene.host, scene.party, member) }.shouldNotBeEmpty()
        if (change.stored != null) board.written(scene, change.stored)
        val before = people.map { api.outbox(it) }

        val heard = heardBy(people) { api.ok(board.write(scene, change.sent, family)) }

        heard.shouldBeEmpty()
        people.map { api.outbox(it) } shouldBe before
    }

    /** The notification events for [people] that are published while [act] runs. */
    private fun heardBy(people: List<User>, act: () -> Unit): List<NotificationEvent> {
        val heard = ConcurrentLinkedQueue<NotificationEvent>()
        // Added on the context, not as a bean, so the specs keep sharing one cached context.
        val listener = ApplicationListener<ApplicationEvent> { event ->
            ((event as? PayloadApplicationEvent<*>)?.payload as? NotificationEvent)?.let { heard.add(it) }
        }
        context.addApplicationListener(listener)
        try {
            act()
        } finally {
            context.removeApplicationListener(listener)
        }
        val uuids = people.map { it.uuid }
        return heard.filter { it.userUuid in uuids }
    }

    private companion object {
        val CHANGES = listOf(
            Change("첫 저장", stored = null, sent = FIRST),
            Change("내용 변경", stored = FIRST, sent = SECOND),
            Change("비움", stored = FIRST, sent = null),
        )
    }
}
