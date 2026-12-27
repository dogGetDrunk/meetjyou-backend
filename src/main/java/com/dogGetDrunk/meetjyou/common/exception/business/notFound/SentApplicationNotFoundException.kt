package com.dogGetDrunk.meetjyou.common.exception.business.notFound

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import java.util.UUID

class SentApplicationNotFoundException(
    postUuid: UUID,
) : NotFoundException(ErrorCode.SENT_APPLICATION_NOT_FOUND, postUuid.toString())
