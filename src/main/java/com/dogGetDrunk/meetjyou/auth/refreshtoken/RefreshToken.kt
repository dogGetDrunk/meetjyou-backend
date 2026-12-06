package com.dogGetDrunk.meetjyou.auth.refreshtoken

import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "refresh_token")
class RefreshToken(
    @Column(nullable = false, unique = true, length = 36)
    val jti: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    @Column(nullable = false)
    val expiresAt: LocalDateTime,

    // The login session (token family) this token belongs to: new at login or sign-up, inherited on
    // rotation, so reuse detection and logout can end one session instead of every device. Null
    // only on rows issued before the column existed; those keep the user-wide revocation. No
    // default on purpose: TokenPairIssuer is the only production caller (ConventionTest).
    @Column(name = "session_id", length = 36, updatable = false)
    @JdbcTypeCode(Types.VARCHAR)
    val sessionId: UUID?,
) {
    // Revocation state starts empty on every new row and changes only through revoke() or the
    // repository's bulk revocations, so it stays out of the constructor.
    @Column(nullable = false)
    var revoked: Boolean = false

    @Column(name = "revoked_at")
    var revokedAt: Instant? = null

    @Column(name = "replaced_by_jti", length = 36)
    var replacedByJti: String? = null

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()

    fun revoke(replacedByJti: String? = null) {
        revoked = true
        revokedAt = Instant.now()
        this.replacedByJti = replacedByJti
    }

    val isValid: Boolean
        get() = !revoked && LocalDateTime.now().isBefore(expiresAt)
}
