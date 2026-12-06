package com.dogGetDrunk.meetjyou.user

import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param

/** Batch lookups for the numbered load-test accounts; LoadTestAccountProvisioner derives every argument. */
interface LoadTestAccountRepository : Repository<User, Long> {
    @Query(
        """
        SELECT a
        FROM UserSocialAccount a
        JOIN FETCH a.user
        WHERE a.provider = :provider AND a.externalId IN :externalIds
        """
    )
    fun findSocialAccountsWithUser(
        @Param("provider") provider: AuthProvider,
        @Param("externalIds") externalIds: Collection<String>,
    ): List<UserSocialAccount>

    fun findAllByNicknameIn(nicknames: Collection<String>): List<User>
}
