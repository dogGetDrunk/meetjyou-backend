package com.dogGetDrunk.meetjyou.common.exception.business.auth

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException

class LoadTestTokenCountOutOfRangeException(
    count: Int,
    max: Int,
) : InvalidInputException(
    value = count.toString(),
    message = "count must be between 1 and $max",
)
