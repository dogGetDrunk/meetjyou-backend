package com.dogGetDrunk.meetjyou.version

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface AppVersionRepository : JpaRepository<AppVersion, Long> {
    fun findAllByPlatform(platform: Platform): List<AppVersion>
    fun findByVersionAndPlatform(version: String, platform: Platform): AppVersion?

    // SELECT ... FOR UPDATE for the admin write paths: two overlapping writes queue on the row, so
    // neither overwrites the other's columns with a stale copy. No refresh: callers make this the
    // transaction's first read of the row, so the locked read already returns the committed row.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM AppVersion v WHERE v.version = :version AND v.platform = :platform")
    fun findForUpdateByVersionAndPlatform(
        @Param("version") version: String,
        @Param("platform") platform: Platform,
    ): AppVersion?
}
