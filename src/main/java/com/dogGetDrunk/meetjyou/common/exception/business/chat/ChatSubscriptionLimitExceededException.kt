package com.dogGetDrunk.meetjyou.common.exception.business.chat

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException

class ChatSubscriptionLimitExceededException(
    value: String,
    message: String? = null,
) : BusinessException(
    errorCode = ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED,
    value = value,
    message = message,
)
