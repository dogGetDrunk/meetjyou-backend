package com.dogGetDrunk.meetjyou.auth.social.google

import com.google.api.client.http.GenericUrl
import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.net.InetSocketAddress
import java.time.Duration

class BoundedHttpTransportTest : BehaviorSpec({
    given("키 서버가 캐시 수명 헤더와 본문을 돌려줄 때") {
        `when`("요청하면") {
            then("라이브러리가 읽는 상태, 헤더, 본문을 그대로 넘긴다") {
                val server = HttpServer.create(InetSocketAddress("localhost", 0), 0)
                server.createContext("/certs") { exchange ->
                    val body = BODY.toByteArray()
                    exchange.responseHeaders.add("Cache-Control", CACHE_CONTROL)
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                server.start()
                try {
                    val transport = BoundedHttpTransport(Duration.ofSeconds(1), Duration.ofSeconds(1))
                    val url = GenericUrl("http://localhost:${server.address.port}/certs")

                    val response = transport.createRequestFactory().buildGetRequest(url).execute()

                    response.statusCode shouldBe 200
                    response.headers.cacheControl shouldBe CACHE_CONTROL
                    response.parseAsString() shouldBe BODY
                } finally {
                    server.stop(0)
                }
            }
        }
    }
}) {
    private companion object {
        const val BODY = "{}"
        const val CACHE_CONTROL = "public, max-age=3600"
    }
}
