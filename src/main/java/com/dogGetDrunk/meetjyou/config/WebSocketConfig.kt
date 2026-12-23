package com.dogGetDrunk.meetjyou.config

import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompInterceptor
import com.dogGetDrunk.meetjyou.chat.connection.ChatWebSocketSessionRegistry
import com.dogGetDrunk.meetjyou.chat.connection.ErrorDeliveringWebSocketSession
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.simp.config.ChannelRegistration
import org.springframework.messaging.simp.config.MessageBrokerRegistry
import org.springframework.messaging.support.AbstractSubscribableChannel
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.config.annotation.DelegatingWebSocketMessageBrokerConfiguration
import org.springframework.web.socket.config.annotation.StompEndpointRegistry
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration
import org.springframework.web.socket.messaging.SubProtocolWebSocketHandler

@Configuration
@EnableConfigurationProperties(WebSocketProperties::class)
class WebSocketConfig(
    private val chatStompInterceptor: ChatStompInterceptor,
    private val chatWebSocketSessionRegistry: ChatWebSocketSessionRegistry,
    private val chatStompErrorHandler: ChatStompErrorHandler,
    private val webSocketProperties: WebSocketProperties,
) : WebSocketMessageBrokerConfigurer {

    override fun configureMessageBroker(registry: MessageBrokerRegistry) {
        // /queue carries per-session replies (@SendToUser), e.g. /user/queue/errors for a failed SEND.
        registry.enableSimpleBroker("/sub", "/queue")
        // ChatStompInterceptor rejects any client SEND outside this prefix, so the two stay one constant.
        registry.setApplicationDestinationPrefixes(ChatStompInterceptor.APP_DESTINATION_PREFIX)
    }

    override fun registerStompEndpoints(registry: StompEndpointRegistry) {
        registry.addEndpoint("/ws-chat")
            .setAllowedOriginPatterns(*webSocketProperties.allowedOriginPatterns.toTypedArray())
        registry.setErrorHandler(chatStompErrorHandler)
    }

    override fun configureClientInboundChannel(registration: ChannelRegistration) {
        registration.interceptors(chatStompInterceptor)
        registration.executor(chatInboundChannelExecutor())
    }

    override fun configureClientOutboundChannel(registration: ChannelRegistration) {
        registration.executor(chatOutboundChannelExecutor())
    }

    // Boot puts the app's only AsyncTaskExecutor bean (else "applicationTaskExecutor") on both chat
    // channels, and that wins over registration.taskExecutor(). With only scheduledTaskScheduler
    // around, chat ran on the two @Scheduled threads and queued behind slow DB round trips. Declaring
    // these as beans leaves Boot no single executor to pick; executor() above states the wiring.
    // ChatChannelExecutorIntegrationTest pins it, so a new "applicationTaskExecutor" bean fails there.
    @Bean
    fun chatInboundChannelExecutor(): ThreadPoolTaskExecutor =
        fixedExecutor(INBOUND_THREADS, INBOUND_THREAD_PREFIX)

    @Bean
    fun chatOutboundChannelExecutor(): ThreadPoolTaskExecutor =
        fixedExecutor(OUTBOUND_THREADS, OUTBOUND_THREAD_PREFIX)

    // Unbounded queue (the channel default): a bounded one would drop chat frames in a burst, while a
    // backlog only shows up as latency.
    private fun fixedExecutor(threads: Int, prefix: String): ThreadPoolTaskExecutor {
        val executor = ThreadPoolTaskExecutor()
        executor.corePoolSize = threads
        executor.maxPoolSize = threads
        executor.setThreadNamePrefix(prefix)
        return executor
    }

    // Keeps a handle on every open session so a kick / leave / withdrawal can close it.
    override fun configureWebSocketTransport(registration: WebSocketTransportRegistration) {
        registration.addDecoratorFactory(chatWebSocketSessionRegistry)
    }

    private companion object {
        // A chat SEND holds one pooled connection for 6-8 round trips under the room lock, so 8 threads
        // cap chat at 8 of the 50 Hikari connections and leave the rest to HTTP. 8 threads passed the
        // load test's stage 8 locally with 30 ms DB round trips (task 20261207-loadtest-round-3).
        const val INBOUND_THREADS = 8

        // Outbound only writes frames to sessions (no DB); 4 is Spring's own default (2 x CPU) on the
        // 2-vCPU production host.
        const val OUTBOUND_THREADS = 4
        const val INBOUND_THREAD_PREFIX = "chat-inbound-"
        const val OUTBOUND_THREAD_PREFIX = "chat-outbound-"
    }
}

/**
 * Takes the place of @EnableWebSocketMessageBroker, which only imports the parent class; Spring also
 * supports extending it. The one difference is the session each connection gets, so that a refused
 * command's ERROR is not lost: see [ErrorDeliveringWebSocketSession]. Once
 * spring-projects/spring-framework#37328 is fixed, delete both classes and put the annotation back.
 */
@Configuration(proxyBeanMethods = false)
class ChatMessageBrokerConfiguration : DelegatingWebSocketMessageBrokerConfiguration() {

    // Same as the parent's bean apart from decorateSession.
    @Bean
    override fun subProtocolWebSocketHandler(
        clientInboundChannel: AbstractSubscribableChannel,
        clientOutboundChannel: AbstractSubscribableChannel,
    ): WebSocketHandler {
        val handler = object : SubProtocolWebSocketHandler(clientInboundChannel, clientOutboundChannel) {
            override fun decorateSession(session: WebSocketSession): WebSocketSession =
                ErrorDeliveringWebSocketSession(session, sendTimeLimit, sendBufferSizeLimit)
        }
        handler.phase = phase
        return handler
    }
}
