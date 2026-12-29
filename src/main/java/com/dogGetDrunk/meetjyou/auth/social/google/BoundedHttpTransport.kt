package com.dogGetDrunk.meetjyou.auth.social.google

import com.google.api.client.http.HttpTransport
import com.google.api.client.http.LowLevelHttpRequest
import java.time.Duration

class BoundedHttpTransport(
    val connectTimeout: Duration = Duration.ZERO,
    val readTimeout: Duration = Duration.ZERO,
) : HttpTransport() {
    override fun buildRequest(method: String, url: String): LowLevelHttpRequest =
        throw UnsupportedOperationException()
}
