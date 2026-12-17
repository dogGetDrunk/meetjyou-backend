### signatures (bodies and annotations omitted)

```kotlin
package com.dogGetDrunk.meetjyou.party.dto

data class CreatePartyRequest(
    val name: String,
    val capacity: Int,
    val itinStart: java.time.Instant,
    val itinFinish: java.time.Instant,
    val location: String,
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
    val planUuid: java.util.UUID? = null,
) {
    fun isItinStartAfterNow(): Boolean
    fun isItinFinishAfterItinStart(): Boolean
}

object PartyInfoLimits {
    const val MAX_CAPACITY = 10L
    fun isStartInPast(itinStart: java.time.Instant): Boolean
}
```
