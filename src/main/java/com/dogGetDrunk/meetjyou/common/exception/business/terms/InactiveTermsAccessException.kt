package com.dogGetDrunk.meetjyou.common.exception.business.terms

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException

// A well-formed request for a version a later one has replaced: rejected for the current state, not bad input.
class InactiveTermsAccessException(
    value: String,
    message: String? = null,
) : BusinessException(ErrorCode.INACTIVE_TERMS_ACCESS, value, message)
