package com.dogGetDrunk.meetjyou.companion.application

import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

/** Application row locks that return the committed row whether or not it is already loaded (#222). */
interface CompanionApplicationRowLock {
    /**
     * Locks one application by primary key (`SELECT ... FOR UPDATE`) and returns its committed state,
     * or null if it was deleted meanwhile (a concurrent withdrawal). A primary-key lookup takes a record
     * lock only, never a gap lock, so it cannot block another applicant's insert. Discards unflushed
     * changes on that application, so call it before modifying it.
     */
    fun lockById(id: Long): CompanionApplication?

    /**
     * Locks every application of the party in [status] in one query; lock the post first.
     * No per-row refresh (one query per row): make this the transaction's first read of those rows.
     * The applicant is not fetch-joined: on MySQL `FOR UPDATE` would lock the user rows too.
     */
    fun lockAllByPartyUuidAndStatus(partyUuid: UUID, status: ApplicationStatus): List<CompanionApplication>

    /** [lockAllByPartyUuidAndStatus] for several parties at once; same caveats. Empty in, empty out. */
    fun lockAllByPartyUuidInAndStatus(
        partyUuids: Collection<UUID>,
        status: ApplicationStatus,
    ): List<CompanionApplication>

    /** Locks one applicant's applications in [status], latest committed state; same caveats. */
    fun lockAllByApplicantIdAndStatus(applicantId: Long, status: ApplicationStatus): List<CompanionApplication>
}

class CompanionApplicationRowLockImpl(private val entityManager: EntityManager) : CompanionApplicationRowLock {

    override fun lockById(id: Long): CompanionApplication? {
        val application = entityManager.createQuery(LOCK_BY_ID_QUERY, CompanionApplication::class.java)
            .setParameter(ID_PARAM, id)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull()
            ?: return null
        // A locked query returns an already-managed instance as is, and a plain refresh would re-read
        // this transaction's REPEATABLE READ snapshot: refresh under the lock instead.
        entityManager.refresh(application, LockModeType.PESSIMISTIC_WRITE)
        return application
    }

    override fun lockAllByPartyUuidAndStatus(partyUuid: UUID, status: ApplicationStatus): List<CompanionApplication> =
        entityManager.createQuery(LOCK_ALL_BY_PARTY_QUERY, CompanionApplication::class.java)
            .setParameter(PARTY_UUID_PARAM, partyUuid)
            .setParameter(STATUS_PARAM, status)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList

    override fun lockAllByPartyUuidInAndStatus(
        partyUuids: Collection<UUID>,
        status: ApplicationStatus,
    ): List<CompanionApplication> {
        if (partyUuids.isEmpty()) return emptyList()
        return entityManager.createQuery(LOCK_ALL_BY_PARTIES_QUERY, CompanionApplication::class.java)
            .setParameter(PARTY_UUIDS_PARAM, partyUuids)
            .setParameter(STATUS_PARAM, status)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
    }

    override fun lockAllByApplicantIdAndStatus(
        applicantId: Long,
        status: ApplicationStatus,
    ): List<CompanionApplication> =
        entityManager.createQuery(LOCK_ALL_BY_APPLICANT_QUERY, CompanionApplication::class.java)
            .setParameter(APPLICANT_ID_PARAM, applicantId)
            .setParameter(STATUS_PARAM, status)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList

    companion object {
        private const val ID_PARAM = "id"
        private const val PARTY_UUID_PARAM = "partyUuid"
        private const val PARTY_UUIDS_PARAM = "partyUuids"
        private const val APPLICANT_ID_PARAM = "applicantId"
        private const val STATUS_PARAM = "status"
        private const val LOCK_BY_ID_QUERY = "SELECT pa FROM CompanionApplication pa WHERE pa.id = :$ID_PARAM"

        /** Public so the statement-count test can look up this query's statistics by its string. */
        const val LOCK_ALL_BY_PARTY_QUERY = """
            SELECT pa FROM CompanionApplication pa
            WHERE pa.post.legacyPartyUuid = :$PARTY_UUID_PARAM AND pa.status = :$STATUS_PARAM
        """
        private const val LOCK_ALL_BY_PARTIES_QUERY = """
            SELECT pa FROM CompanionApplication pa
            WHERE pa.post.legacyPartyUuid IN :$PARTY_UUIDS_PARAM AND pa.status = :$STATUS_PARAM
        """
        private const val LOCK_ALL_BY_APPLICANT_QUERY = """
            SELECT pa FROM CompanionApplication pa
            WHERE pa.applicant.id = :$APPLICANT_ID_PARAM AND pa.status = :$STATUS_PARAM
        """
    }
}
