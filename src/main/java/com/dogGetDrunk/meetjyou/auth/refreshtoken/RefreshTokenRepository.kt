package com.dogGetDrunk.meetjyou.auth.refreshtoken

import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
interface RefreshTokenRepository : JpaRepository<RefreshToken, Long> {
    // Locking read (SELECT ... FOR UPDATE): concurrent rotations or logouts of the same token wait
    // here and then see the latest committed row, not their snapshot. Call it before the row is
    // loaded by any other query in the transaction: an entity already in the persistence context
    // is returned as is, without its state being refreshed.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateByJti(jti: String): RefreshToken?

    @Modifying
    @Query("update RefreshToken r set r.revoked = true where r.user = :user")
    fun revokeAllByUser(user: User): Int

    // Rows already revoked keep their revokedAt and replacedByJti: the chain links and the grace
    // window evidence stay as they were. The rows revoked here get no replacedByJti, so the grace
    // retry never accepts them.
    @Modifying
    @Query(
        """
            update RefreshToken r set r.revoked = true, r.revokedAt = :now
            where r.sessionId = :sessionId and r.revoked = false
        """
    )
    fun revokeAllBySessionId(@Param("sessionId") sessionId: UUID, @Param("now") now: Instant): Int

    @Modifying
    @Query("delete from RefreshToken r where r.user.id in :userIds")
    fun deleteAllByUserIdIn(@Param("userIds") userIds: Collection<Long>): Int
}
