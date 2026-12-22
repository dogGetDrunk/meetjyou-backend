package com.dogGetDrunk.meetjyou.common.exception.business.party

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import java.util.UUID

/** A host deletes the post only while alone; with other members in it, they leave instead. */
class CompanionHasMembersException(
    postUuid: UUID,
) : InvalidInputException(
    ErrorCode.COMPANION_HAS_MEMBERS,
    "postUuid=$postUuid",
)
