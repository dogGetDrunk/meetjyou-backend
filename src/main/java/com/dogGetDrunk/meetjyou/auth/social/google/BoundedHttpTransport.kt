package com.dogGetDrunk.meetjyou.auth.social.google

import com.google.api.client.http.HttpTransport
import com.google.api.client.http.LowLevelHttpRequest
import com.google.api.client.http.LowLevelHttpResponse
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.time.Duration

/**
 * Google's HTTP client with fixed connect and read limits, for the certificate fetch. Its own transport is
 * final and the key manager offers no request initializer, so the library's 20 s defaults could not be
 * lowered. Only requests without a body are supported.
 */
class BoundedHttpTransport(
    val connectTimeout: Duration,
    val readTimeout: Duration,
) : HttpTransport() {
    override fun buildRequest(method: String, url: String): LowLevelHttpRequest {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.instanceFollowRedirects = false
        connection.connectTimeout = connectTimeout.toMillis().toInt()
        connection.readTimeout = readTimeout.toMillis().toInt()
        return BoundedRequest(connection)
    }
}

private class BoundedRequest(private val connection: HttpURLConnection) : LowLevelHttpRequest() {
    override fun addHeader(name: String, value: String) = connection.addRequestProperty(name, value)

    // The transport's limits stay; the library would set its own per request.
    override fun setTimeout(connectTimeout: Int, readTimeout: Int) = Unit

    override fun execute(): LowLevelHttpResponse {
        check(streamingContent == null) { "Only requests without a body are supported" }
        return BoundedResponse(connection, connection.responseCode)
    }
}

// The function count is set by the library's response type.
@Suppress("TooManyFunctions")
private class BoundedResponse(
    private val connection: HttpURLConnection,
    private val status: Int,
) : LowLevelHttpResponse() {
    // The key manager reads how long the certificates may be cached from these.
    private val headers: List<Pair<String, String>> = connection.headerFields.entries
        .filter { it.key != null }
        .flatMap { (name, values) -> values.map { name to it } }

    override fun getContent(): InputStream? =
        if (status >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream else connection.inputStream

    override fun getContentEncoding(): String? = connection.contentEncoding
    override fun getContentLength(): Long = connection.contentLengthLong
    override fun getContentType(): String? = connection.contentType
    override fun getStatusLine(): String? = connection.getHeaderField(0)
    override fun getStatusCode(): Int = status
    override fun getReasonPhrase(): String? = connection.responseMessage
    override fun getHeaderCount(): Int = headers.size
    override fun getHeaderName(index: Int): String = headers[index].first
    override fun getHeaderValue(index: Int): String = headers[index].second
    override fun disconnect() = connection.disconnect()
}
