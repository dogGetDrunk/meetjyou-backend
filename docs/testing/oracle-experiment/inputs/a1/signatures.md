### signatures (bodies and annotations omitted)

```kotlin
package com.dogGetDrunk.meetjyou.plan.dto

data class CreatePlanRequest(
    val title: String,
    val itinStart: java.time.Instant,
    val itinFinish: java.time.Instant,
    val location: String,
    val centerLat: Double,
    val centerLng: Double,
    val memo: String?,
    val markers: List<CreateMarkerRequest> = emptyList(),
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
) {
    fun isItinFinishAfterItinStart(): Boolean
}
```
