package com.dogGetDrunk.meetjyou.common.exception.business

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode

/**
 * A concurrent change the request noticed itself (not a lock failure the database reported).
 * Same 409 as a lock conflict: the whole transaction rolls back and a retry sees the new state.
 */
class ConcurrentRequestConflictException(
    value: String,
    message: String? = null,
) : BusinessException(ErrorCode.CONCURRENT_REQUEST_CONFLICT, value, message)
