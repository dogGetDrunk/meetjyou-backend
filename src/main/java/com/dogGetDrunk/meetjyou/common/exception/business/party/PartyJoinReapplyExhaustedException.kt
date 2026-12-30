package com.dogGetDrunk.meetjyou.common.exception.business.party

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import java.util.UUID

class PartyJoinReapplyExhaustedException(
    partyUuid: UUID,
    userUuid: UUID,
) : InvalidInputException(
    ErrorCode.PARTY_JOIN_REAPPLY_EXHAUSTED,
    userUuid.toString(),
    "User $userUuid cannot rejoin party $partyUuid after two rejections",
)
