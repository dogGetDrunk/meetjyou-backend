package com.dogGetDrunk.meetjyou.common.exception.business.chat

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException

class ChatCommandNotAllowedException(
    value: String,
    message: String? = null,
) : BusinessException(
    errorCode = ErrorCode.CHAT_COMMAND_NOT_ALLOWED,
    value = value,
    message = message,
)
