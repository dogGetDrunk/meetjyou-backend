package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.BoundServers
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import com.dogGetDrunk.meetjyou.acceptance.stability.support.causes
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.boot.web.server.PortInUseException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

private const val SERVER_ERROR = 500

/**
 * Test servers listen on 127.0.0.1 only (AC7), so the system refuses a port another local program holds
 * there and the start fails, instead of requests silently reaching that program (AC8).
 */
class LoopbackServerAcceptanceTest : BehaviorSpec({

    given("AC7 무작위 포트로 뜬 테스트 서버") {
        listOf(
            Triple("앱 서버", BoundServers.APP, "/api/v1/notices"),
            Triple("관리 서버", BoundServers.MANAGEMENT, "/actuator/health"),
        ).forEach { (label, server, path) ->
            then("AC7 ${label}는 127.0.0.1 에만 열리고 그 주소로 응답한다") {
                val servers = BoundServers()
                TestApps.app(listeners = listOf(servers)).use {
                    servers.address(server).shouldNotBeNull().hostAddress shouldBe TestApps.LOOPBACK
                    statusOf(servers.port(server), path) shouldBeLessThan SERVER_ERROR
                }
            }
        }
    }

    given("AC8 다른 프로그램이 127.0.0.1 에서 쥔 포트") {
        listOf("앱 서버" to TestApps.SERVER_PORT, "관리 서버" to TestApps.MANAGEMENT_PORT).forEach { (label, setting) ->
            then("AC8 ${label}를 그 포트로 띄우면 포트 사용 중 오류로 기동에 실패한다") {
                ServerSocket(0, 1, InetAddress.getByName(TestApps.LOOPBACK)).use { holder ->
                    val failure = shouldThrowAny {
                        TestApps.app(setting to holder.localPort.toString()).close()
                    }

                    failure.causes().filterIsInstance<PortInUseException>().map { it.port } shouldContain
                        holder.localPort
                }
            }
        }
    }
})

private fun statusOf(port: Int, path: String): Int {
    val request = HttpRequest.newBuilder(URI.create("http://${TestApps.LOOPBACK}:$port$path")).build()
    return HttpClient.newHttpClient().use { client ->
        client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
    }
}
