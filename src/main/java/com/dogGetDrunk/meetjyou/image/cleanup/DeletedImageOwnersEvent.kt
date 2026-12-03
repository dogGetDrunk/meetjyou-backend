package com.dogGetDrunk.meetjyou.image.cleanup

import java.util.UUID

/**
 * Parties and posts whose rows a transaction deleted. Published inside that transaction; their images
 * are deleted only after it commits ([DeletedImageCleanupListener]).
 */
data class DeletedImageOwnersEvent(
    val partyUuids: Set<UUID>,
    val postUuids: Set<UUID> = emptySet(),
)
