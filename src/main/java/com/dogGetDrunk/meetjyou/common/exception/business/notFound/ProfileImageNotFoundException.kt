package com.dogGetDrunk.meetjyou.common.exception.business.notFound

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import java.util.UUID

/**
 * One answer for every user whose photo is not shown (withdrawn, unknown uuid, no photo), so this
 * endpoint does not reveal which of those it is.
 */
class ProfileImageNotFoundException(
    value: String,
    message: String? = null,
) : NotFoundException(ErrorCode.PROFILE_IMAGE_NOT_FOUND, value, message) {
    constructor(value: UUID, message: String? = null) : this(value.toString(), message)
}
