package com.dogGetDrunk.meetjyou.acceptance.stability.support

import org.apache.coyote.AbstractProtocol
import org.springframework.boot.web.context.WebServerInitializedEvent
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer
import org.springframework.context.ApplicationListener
import java.net.InetAddress

/** Collects the web servers an application opens; the management server reports to the same listener. */
class BoundServers : ApplicationListener<WebServerInitializedEvent> {
    private val servers = mutableMapOf<String, TomcatWebServer>()

    override fun onApplicationEvent(event: WebServerInitializedEvent) {
        val name = event.applicationContext.serverNamespace ?: APP
        servers[name] = event.webServer as TomcatWebServer
    }

    fun port(name: String): Int = servers.getValue(name).port

    /** The address the server's socket is bound to; null means every address of the machine. */
    fun address(name: String): InetAddress? {
        val protocol = servers.getValue(name).tomcat.connector.protocolHandler as AbstractProtocol<*>
        return protocol.address
    }

    companion object {
        const val APP = "app"
        const val MANAGEMENT = "management"
    }
}
