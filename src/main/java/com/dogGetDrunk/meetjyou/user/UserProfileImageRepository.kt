package com.dogGetDrunk.meetjyou.user

import org.springframework.data.repository.Repository
import java.util.UUID

/**
 * Batch lookup for the profile image PAR routes, kept apart from UserRepository so that interface
 * does not grow past its size limit for a single read.
 */
interface UserProfileImageRepository : Repository<User, Long> {
    fun findAllByUuidIn(uuids: Collection<UUID>): List<User>
}
