package com.dogGetDrunk.meetjyou.image.cleanup

import java.util.UUID

/**
 * Posts a transaction deleted or hid, by the uuid their images are named after. Published inside that
 * transaction; their images
 * are deleted only after it commits ([DeletedImageCleanupListener]).
 */
data class DeletedImageOwnersEvent(
    val postUuids: Set<UUID>,
)
