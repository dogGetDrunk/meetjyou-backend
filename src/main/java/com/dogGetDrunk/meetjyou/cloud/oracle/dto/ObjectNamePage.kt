package com.dogGetDrunk.meetjyou.cloud.oracle.dto

/** One page of object names under a prefix; [nextStart] is null on the last page. */
data class ObjectNamePage(
    val names: List<String>,
    val nextStart: String?,
)
