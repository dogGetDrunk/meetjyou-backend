package com.dogGetDrunk.meetjyou.preference

import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Entity
@Table(
    uniqueConstraints = [
        UniqueConstraint(name = UserPreference.UNIQUE_USER_PREFERENCE, columnNames = ["user_id", "preference_id"]),
    ],
)
class UserPreference(
    @ManyToOne
    var user: User,

    @ManyToOne
    var preference: Preference
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    companion object {
        const val UNIQUE_USER_PREFERENCE = "uq_user_preference"
    }
}
