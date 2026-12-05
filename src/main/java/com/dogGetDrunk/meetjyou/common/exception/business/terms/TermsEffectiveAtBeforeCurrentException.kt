package com.dogGetDrunk.meetjyou.common.exception.business.terms

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException

class TermsEffectiveAtBeforeCurrentException(
    value: String,
    message: String? = null,
) : InvalidInputException(ErrorCode.TERMS_EFFECTIVE_AT_BEFORE_CURRENT, value, message)
