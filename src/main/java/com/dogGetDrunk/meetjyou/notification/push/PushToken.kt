package com.dogGetDrunk.meetjyou.notification.push

import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.version.AppVersion
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.util.UUID

@Entity
@Table(uniqueConstraints = [UniqueConstraint(name = PushToken.UNIQUE_TOKEN, columnNames = ["token"])])
class PushToken(
    val token: String,

    @Enumerated(EnumType.STRING)
    val platform: PushPlatform,

    @Column(length = PushToken.DEVICE_MODEL_LENGTH)
    var deviceModel: String? = null,

    @Column(name = "is_active")
    var active: Boolean = true,

    @ManyToOne(fetch = FetchType.LAZY)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY)
    var appVersion: AppVersion,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()

    @Column(name = "last_updated_at")
    var lastRegisteredAt: Instant? = null

    @Column(name = "created_at", updatable = false)
    val createdAt: Instant = Instant.now()

    enum class PushPlatform { ANDROID, IOS, WEB }

    companion object {
        const val UNIQUE_TOKEN = "uk_push_token_token"
        const val DEVICE_MODEL_LENGTH = 64
    }
}
