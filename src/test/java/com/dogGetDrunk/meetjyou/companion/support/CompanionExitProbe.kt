package com.dogGetDrunk.meetjyou.companion.support

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevokedEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.PayloadApplicationEvent
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/** HTTP calls and row reads for the party-exit tests; reads go through JDBC so nothing is cached. */
class CompanionExitProbe(
    private val rest: TestRestTemplate,
    private val jwt: JwtProvider,
    private val jdbc: JdbcTemplate,
    context: ConfigurableApplicationContext,
) {
    class OutboxRow(val userId: Long, val title: String?, val body: String?)

    class Membership(val role: String, val status: String)

    private val revoked = ConcurrentLinkedQueue<ChatAccessRevokedEvent>()

    init {
        // A listener added on the context (not a bean) keeps the cached test context key unchanged.
        context.addApplicationListener(
            ApplicationListener<ApplicationEvent> { event ->
                ((event as? PayloadApplicationEvent<*>)?.payload as? ChatAccessRevokedEvent)?.let { revoked.add(it) }
            },
        )
    }

    fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    fun ok(response: ResponseEntity<String>) {
        check(response.statusCode.is2xxSuccessful) { "expected 2xx but was ${response.statusCode}: ${response.body}" }
    }

    fun leave(post: Post, user: User): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${post.legacyPartyUuid}/leave", user)

    // The host's "received applications" section read action in the notification center.
    fun markReceivedApplicationsRead(host: User): ResponseEntity<String> =
        call(HttpMethod.POST, "/notification-center/received-applications/read", host)

    fun revokedFor(user: User): List<ChatAccessRevokedEvent> = revoked.filter { it.userUuid == user.uuid }

    fun membership(post: Post, user: User): Membership? = jdbc.query(
        "SELECT role, member_status FROM companion_member WHERE post_id = ? AND user_id = ?",
        { rs, _ -> Membership(rs.getString("role"), rs.getString("member_status")) },
        post.id, user.id,
    ).singleOrNull()

    /** Statuses of every application [user] made to [party], oldest first. */
    fun applications(post: Post, user: User): List<String> = jdbc.queryForList(
        "SELECT status FROM companion_application WHERE post_id = ? AND applicant_id = ? ORDER BY id",
        String::class.java, post.id, user.id,
    )

    fun hostRows(post: Post): Int =
        count("SELECT COUNT(*) FROM companion_member WHERE post_id = ? AND role = 'HOST'", post.id)

    fun joined(post: Post): Int? = jdbc.queryForList(
        "SELECT joined FROM post WHERE id = ?", Int::class.java, post.id,
    ).singleOrNull()

    fun companionPlanUuid(post: Post): String? = jdbc.queryForList(
        "SELECT uuid FROM companion_plan WHERE post_id = ?", String::class.java, post.id,
    ).singleOrNull()

    fun companionPlanCount(): Int = count("SELECT COUNT(*) FROM companion_plan")

    fun postPlanPublic(postId: Long): Boolean? = jdbc.queryForList(
        "SELECT is_plan_public FROM post WHERE id = ?", Boolean::class.javaObjectType, postId,
    ).singleOrNull()

    fun isParticipant(user: User, roomId: Long): Boolean =
        count("SELECT COUNT(*) FROM chat_participant WHERE user_id = ? AND room_id = ?", user.id, roomId) == 1

    fun plansOwnedBy(user: User): Int = count("SELECT COUNT(*) FROM plan WHERE owner_id = ?", user.id)

    fun count(sql: String, vararg args: Any): Int = jdbc.queryForObject(sql, Int::class.java, *args) ?: 0

    fun outbox(prefix: String, partyUuid: UUID): List<OutboxRow> = jdbc.query(
        "SELECT user_id, title, body FROM notification_outbox WHERE dedup_key LIKE ?",
        { rs, _ -> OutboxRow(rs.getLong("user_id"), rs.getString("title"), rs.getString("body")) },
        "$prefix:$partyUuid:%",
    )
}
