### auth/jwt/JwtAuthFilter.kt

```kotlin
package com.dogGetDrunk.meetjyou.auth.jwt

import com.dogGetDrunk.meetjyou.auth.CustomUserPrincipal
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException
import com.dogGetDrunk.meetjyou.common.exception.business.user.UserWithdrawnException
import com.dogGetDrunk.meetjyou.config.ApiVersionConfig.Companion.V1
import com.dogGetDrunk.meetjyou.config.PublicReadEndpoints
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

@Component
class JwtAuthFilter(
    private val jwtProvider: JwtProvider,
    private val objectMapper: ObjectMapper,
    private val authenticatedUserCache: AuthenticatedUserCache,
) : OncePerRequestFilter() {

    val log = LoggerFactory.getLogger(JwtAuthFilter::class.java)

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        val path = request.requestURI
        return path == "/actuator/health"
            || path.startsWith("/swagger-ui")
            || path.startsWith("/v3/api-docs")
            || path.startsWith(AUTH_ENDPOINTS_PREFIX)
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val existing = SecurityContextHolder.getContext().authentication
        if (existing != null && existing.isAuthenticated) {
            filterChain.doFilter(request, response)
            return
        }

        log.info("JwtAuthFilter invoked for ${request.requestURI}")

        val token = jwtProvider.extractToken(request)
        val proceed = token == null || tryAuthenticate(token, request, response)
        if (proceed) {
            filterChain.doFilter(request, response)
        }
    }

    private fun tryAuthenticate(
        token: String,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): Boolean =
        try {
            authenticateFromToken(token, request)
            true
        } catch (e: BusinessException) {
            if (PublicReadEndpoints.matches(request)) {
                SecurityContextHolder.clearContext()
                log.info("Ignoring failed token on public read {}: {}", request.requestURI, e.errorCode)
                true
            } else {
                writeErrorResponse(response, e)
                false
            }
        }

    private fun writeErrorResponse(response: HttpServletResponse, e: BusinessException) {
        response.status = e.errorCode.status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        objectMapper.writeValue(response.writer, ErrorResponse(e.errorCode, e.value))
    }

    private fun authenticateFromToken(token: String, request: HttpServletRequest) {
        jwtProvider.validateAccessTokenOrThrow(token)

        val userUuid = jwtProvider.getUserUuid(token)
        val user = resolveActiveUser(userUuid)
        val authentication = buildAuthentication(user, request)

        SecurityContextHolder.getContext().authentication = authentication
    }

    private fun resolveActiveUser(userUuid: UUID): AuthenticatedUser =
        authenticatedUserCache.findActive(userUuid)
            ?: throw UserWithdrawnException(
                userUuid.toString(),
                message = "Withdrawn or unknown user attempted to use an access token",
            )

    private fun buildAuthentication(
        user: AuthenticatedUser,
        request: HttpServletRequest,
    ): UsernamePasswordAuthenticationToken {
        val principal = CustomUserPrincipal(
            uuid = user.uuid,
            authorities = listOf(SimpleGrantedAuthority(user.role.name)),
        )
        return UsernamePasswordAuthenticationToken(principal, null, principal.authorities).apply {
            details = WebAuthenticationDetailsSource().buildDetails(request)
        }
    }

    companion object {
        private const val AUTH_ENDPOINTS_PREFIX = "$V1/auth/"
    }
}
```
### auth/social/apple/AppleJwksCache.kt

```kotlin
package com.dogGetDrunk.meetjyou.auth.social.apple

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.nimbusds.jose.KeySourceException
import com.nimbusds.jose.jwk.JWKMatcher
import com.nimbusds.jose.jwk.JWKSelector
import com.nimbusds.jose.jwk.KeyType
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.source.JWKSetSource
import com.nimbusds.jose.jwk.source.JWKSource
import com.nimbusds.jose.jwk.source.JWKSourceBuilder
import com.nimbusds.jose.jwk.source.RateLimitReachedException
import com.nimbusds.jose.jwk.source.URLBasedJWKSetSource
import com.nimbusds.jose.proc.SecurityContext
import com.nimbusds.jose.util.DefaultResourceRetriever
import org.slf4j.LoggerFactory
import java.net.URI
import java.time.Duration

class AppleJwksCache(
    private val jwkSource: JWKSource<SecurityContext>,
) {

    private val log = LoggerFactory.getLogger(javaClass)

        fun getRsaKeyByKid(kid: String): RSAKey? {
        val selector = JWKSelector(JWKMatcher.Builder().keyID(kid).keyType(KeyType.RSA).build())
        val matches = try {
            jwkSource.get(selector, null)
        } catch (e: RateLimitReachedException) {
            log.warn("Apple JWKS refresh rate-limited for unknown kid={} reason={}", kid, e.message)
            return null
        } catch (e: KeySourceException) {
            throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, APPLE_JWKS, e)
        }
        return matches.firstOrNull() as? RSAKey
    }

    companion object {
        private const val APPLE_JWKS = "apple-jwks"
        val OUTAGE_TOLERANCE: Duration = Duration.ofHours(24)
        val RATE_LIMIT_INTERVAL: Duration = Duration.ofSeconds(30)
        private val CACHE_REFRESH_TIMEOUT: Duration = Duration.ofSeconds(15)
        private val HTTP_TIMEOUT: Duration = Duration.ofSeconds(3)
        private const val HTTP_SIZE_LIMIT_BYTES = 50 * 1024

        fun create(props: AppleOidcProperties): AppleJwksCache {
            val retriever = DefaultResourceRetriever(
                HTTP_TIMEOUT.toMillis().toInt(),
                HTTP_TIMEOUT.toMillis().toInt(),
                HTTP_SIZE_LIMIT_BYTES,
            )
            val origin = URLBasedJWKSetSource<SecurityContext>(URI(props.jwksUri).toURL(), retriever)
            return create(origin, Duration.ofMinutes(props.jwkCacheTtlMinutes))
        }

        fun create(
            origin: JWKSetSource<SecurityContext>,
            cacheTtl: Duration,
            outageTolerance: Duration = OUTAGE_TOLERANCE,
            rateLimitInterval: Duration = RATE_LIMIT_INTERVAL,
        ): AppleJwksCache {
            val source = JWKSourceBuilder.create(origin)
                .cache(cacheTtl.toMillis(), CACHE_REFRESH_TIMEOUT.toMillis())
                .refreshAheadCache(false)
                .rateLimited(rateLimitInterval.toMillis())
                .outageTolerant(outageTolerance.toMillis())
                .build()
            return AppleJwksCache(source)
        }
    }
}
```
### auth/social/google/GoogleVerifier.kt

```kotlin
package com.dogGetDrunk.meetjyou.auth.social.google

import com.dogGetDrunk.meetjyou.auth.social.AccessToken
import com.dogGetDrunk.meetjyou.auth.social.IdToken
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.auth.social.SocialToken
import com.dogGetDrunk.meetjyou.auth.social.SocialTokenRejection
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.TimeUnit

@Component
class GoogleVerifier(
    private val googleIdTokenVerifier: GoogleIdTokenVerifier,
    private val meterRegistry: MeterRegistry,
) : SocialVerifier {

    private val log = LoggerFactory.getLogger(GoogleVerifier::class.java)

    override fun verifyAndExtract(token: SocialToken, nonce: String?): SocialPrincipal {
        return when (token) {
            is IdToken -> verifyIdToken(token, nonce)
            is AccessToken -> throw InvalidJwtException(message = "Google Access Token verification is not supported.")
        }
    }

    private fun fetchAndVerify(idToken: String): GoogleIdToken {
        val parsed = parse(idToken)
        fromProvider { googleIdTokenVerifier.publicKeysManager.publicKeys }
        val verified = fromProvider { googleIdTokenVerifier.verify(parsed) }
        return parsed.takeIf { verified } ?: throw InvalidJwtException()
    }

    private fun parse(idToken: String): GoogleIdToken = try {
        GoogleIdToken.parse(googleIdTokenVerifier.jsonFactory, idToken)
    } catch (e: IllegalArgumentException) {
        log.warn("Google ID token parsing failed", e)
        throw InvalidJwtException()
    } catch (e: IOException) {
        log.warn("Google ID token parsing failed", e)
        throw InvalidJwtException()
    }

    private fun <T> fromProvider(call: () -> T): T = try {
        call()
    } catch (e: IOException) {
        throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
    } catch (e: GeneralSecurityException) {
        throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
    }

    fun verifyIdToken(token: IdToken, nonce: String?): SocialPrincipal {
        val sample = Timer.start(meterRegistry)
        val startedNs = System.nanoTime()

        return try {
            val verifiedJwt = fetchAndVerify(token.value)

            val payload = verifiedJwt.payload
            val subject = payload.subject ?: throw InvalidJwtException(message = SocialTokenRejection.MISSING_SUBJECT)
            val email = payload.email?.takeIf { payload.emailVerified == true }

            if (nonce.isNullOrBlank() || payload.nonce != nonce) {
                throw InvalidJwtException(message = SocialTokenRejection.NONCE_MISMATCH)
            }

            SocialPrincipal(
                authProvider = AuthProvider.GOOGLE,
                subject = subject,
                email = email,
            ).also {
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
                log.info("auth.verify.google.idToken success elapsedMs={}", elapsedMs)
            }
        } catch (e: Exception) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
            log.warn(
                "auth.verify.google.idToken fail elapsedMs={} ex={}",
                elapsedMs,
                e::class.java.simpleName,
            )
            throw e
        } finally {
            sample.stop(
                Timer.builder("auth.verify.duration")
                    .tag("provider", "google")
                    .tag("tokenType", "id_token")
                    .register(meterRegistry),
            )
        }
    }

    private companion object {
        const val GOOGLE = "google"
    }
}
```
### auth/social/kakao/KakaoVerifier.kt

```kotlin
package com.dogGetDrunk.meetjyou.auth.social.kakao

import com.dogGetDrunk.meetjyou.auth.social.AccessToken
import com.dogGetDrunk.meetjyou.auth.social.IdToken
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.auth.social.SocialToken
import com.dogGetDrunk.meetjyou.auth.social.SocialTokenRejection
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.dogGetDrunk.meetjyou.user.AuthProvider
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpRequest
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.client.ClientHttpResponse
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.stereotype.Component
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import java.util.concurrent.TimeUnit

@Component
class KakaoVerifier(
    private val props: KakaoOidcProperties,
    @Qualifier("kakaoJwtDecoder") private val kakaoJwtDecoder: JwtDecoder,
    private val meterRegistry: MeterRegistry,
    @Qualifier("kakaoRestClient") private val restClient: RestClient,
) : SocialVerifier {

    private val log = LoggerFactory.getLogger(KakaoVerifier::class.java)

    override fun verifyAndExtract(token: SocialToken, nonce: String?): SocialPrincipal {
        return when (token) {
            is IdToken -> verifyIdToken(token, nonce)
            is AccessToken -> verifyAccessToken(token)
        }
    }

    private fun verifyIdToken(token: IdToken, nonce: String? = null): SocialPrincipal {
        val sample = Timer.start(meterRegistry)
        val startedNs = System.nanoTime()

        return try {
            val verifiedJwt = decodeIdToken(token.value)

            if (nonce.isNullOrBlank() || verifiedJwt.claims["nonce"] != nonce) {
                throw InvalidJwtException(message = SocialTokenRejection.NONCE_MISMATCH)
            }

            SocialPrincipal(
                authProvider = AuthProvider.KAKAO,
                subject = verifiedJwt.subject,
                email = verifiedJwt.claims["email"] as? String,
            ).also {
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
                log.info("auth.verify.kakao.idToken success elapsedMs={}", elapsedMs)
            }
        } catch (e: Exception) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
            log.warn(
                "auth.verify.kakao.idToken fail elapsedMs={} ex={}",
                elapsedMs,
                e::class.java.simpleName,
            )
            throw e
        } finally {
            sample.stop(
                Timer.builder("auth.verify.duration")
                    .tag("provider", "kakao")
                    .tag("tokenType", "id_token")
                    .register(meterRegistry),
            )
        }
    }

    private fun verifyAccessToken(token: AccessToken): SocialPrincipal {
        val totalSample = Timer.start(meterRegistry)
        val totalStartedNs = System.nanoTime()

        try {
            val tokenInfo = measureExternalCallMs("kakao.tokenInfo") {
                getKakaoApi(props.accessTokenInfoUri, token, KakaoAccessTokenInfo::class.java)
            } ?: throw InvalidJwtException()

            if (tokenInfo.appId.toString() != props.appId) {
                throw InvalidJwtException()
            }

            val userInfo = measureExternalCallMs("kakao.userInfo") {
                getKakaoApi(props.userInfoUri, token, KakaoUserInfo::class.java)
            } ?: throw InvalidJwtException()

            val subject = tokenInfo.id.toString()
            val email = userInfo.kakaoAccount?.verifiedEmail()

            val totalElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - totalStartedNs)
            log.info("auth.verify.kakao.accessToken success elapsedMs={}", totalElapsedMs)

            return SocialPrincipal(
                authProvider = AuthProvider.KAKAO,
                subject = subject,
                email = email,
            )
        } catch (e: Exception) {
            val totalElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - totalStartedNs)
            log.warn(
                "auth.verify.kakao.accessToken fail elapsedMs={} ex={}",
                totalElapsedMs,
                e::class.java.simpleName,
            )
            throw e
        } finally {
            totalSample.stop(
                Timer.builder("auth.verify.duration")
                    .tag("provider", "kakao")
                    .tag("tokenType", "access_token")
                    .register(meterRegistry),
            )
        }
    }

        private fun decodeIdToken(idToken: String): Jwt = try {
        kakaoJwtDecoder.decode(idToken)
    } catch (e: BadJwtException) {
        throw e
    } catch (e: JwtException) {
        throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, KAKAO, e)
    }

    private fun translateKakaoError(request: HttpRequest, response: ClientHttpResponse) {
        val status = response.statusCode
        if (status.is4xxClientError && status != HttpStatus.TOO_MANY_REQUESTS) {
            throw InvalidJwtException(
                message = "Kakao rejected the access token: ${status.value()} ${request.uri.path}",
            )
        }
        throw ExternalServiceException(
            ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE,
            KAKAO,
            IllegalStateException("Kakao responded ${status.value()} for ${request.uri.path}"),
        )
    }

    private fun <T : Any> getKakaoApi(uri: String, token: AccessToken, type: Class<T>): T? = try {
        restClient.get()
            .uri(uri)
            .headers {
                it.setBearerAuth(token.value)
                it.contentType = MediaType.APPLICATION_FORM_URLENCODED
            }
            .retrieve()
            .onStatus(HttpStatusCode::isError, ::translateKakaoError)
            .toEntity(type)
            .body
    } catch (e: ResourceAccessException) {
        throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, KAKAO, e)
    }

    private fun <T> measureExternalCallMs(key: String, block: () -> T): T {
        val sample = Timer.start(meterRegistry)
        val startedNs = System.nanoTime()

        return try {
            block().also {
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
                log.info("auth.externalCall success key={} elapsedMs={}", key, elapsedMs)
            }
        } catch (e: Exception) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
            log.warn(
                "auth.externalCall fail key={} elapsedMs={} ex={}",
                key,
                elapsedMs,
                e::class.java.simpleName,
            )
            throw e
        } finally {
            sample.stop(
                Timer.builder("auth.external.duration")
                    .tag("provider", "kakao")
                    .tag("api", key)
                    .register(meterRegistry),
            )
        }
    }

    private companion object {
        const val KAKAO = "kakao"
    }
}
```
### chat/ChatController.kt

```kotlin
package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.connection.ChatSessionAttributes
import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException
import com.dogGetDrunk.meetjyou.common.exception.business.auth.UnauthenticatedException
import com.dogGetDrunk.meetjyou.common.exception.violatedConstraintName
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.messaging.handler.annotation.MessageExceptionHandler
import org.springframework.messaging.handler.annotation.MessageMapping
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.annotation.SendToUser
import org.springframework.stereotype.Controller
import java.util.UUID

@Controller
class ChatController(
    private val chatService: ChatService,
) {

    private val log = LoggerFactory.getLogger(ChatController::class.java)

    @MessageMapping("/chat/message")
    fun handleMessage(
        request: ChatMessageRequest,
        headerAccessor: SimpMessageHeaderAccessor,
    ) {
        val senderUuid = headerAccessor.sessionAttributes?.get(ChatSessionAttributes.USER_UUID) as? UUID
            ?: throw UnauthenticatedException(SESSION_WITHOUT_USER)

        chatService.handleChatMessage(request, senderUuid)
    }

        @MessageExceptionHandler(BusinessException::class)
    @SendToUser(ERROR_QUEUE, broadcast = false)
    fun handleBusinessException(e: BusinessException): ErrorResponse {
        log.info("Chat message rejected: {}", e.errorCode)
        return ErrorResponse(e.errorCode, e.value)
    }

        @MessageExceptionHandler(DataIntegrityViolationException::class)
    @SendToUser(ERROR_QUEUE, broadcast = false)
    fun handleDataIntegrityViolation(e: DataIntegrityViolationException): ErrorResponse? {
        if (e.violatedConstraintName() != ChatMessage.UNIQUE_CLIENT_MESSAGE_ID) return handleUnexpectedException(e)
        log.info("Concurrent duplicate chat message submission ignored.")
        return null
    }

    @MessageExceptionHandler(Exception::class)
    @SendToUser(ERROR_QUEUE, broadcast = false)
    fun handleUnexpectedException(e: Exception): ErrorResponse {
        log.error("Unexpected error while handling a chat message.", e)
        return ErrorResponse(ErrorCode.INTERNAL_SERVER_ERROR)
    }

    companion object {
        const val ERROR_QUEUE = "/queue/errors"
        private const val SESSION_WITHOUT_USER = "stomp-session"
    }
}
```
### chat/connection/ChatSessionRevocationListener.kt

```kotlin
package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.user.UserSessionsRevokedEvent
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class ChatSessionRevocationListener(
    private val sessionRegistry: ChatWebSocketSessionRegistry,
    private val chatSessionTracker: ChatSessionTracker,
) {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun on(event: ChatAccessRevokedEvent) {
        chatSessionTracker.disconnectAllSessions(event.roomUuid, event.userUuid)
        sessionRegistry.closeSessions(event.userUuid, event.roomUuid, event.reason.name)
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun on(event: UserSessionsRevokedEvent) {
        sessionRegistry.closeSessions(event.userUuid, roomUuid = null, reason = ErrorCode.USER_WITHDRAWN.name)
    }
}
```
### chat/connection/ChatStompErrorHandler.kt

```kotlin
package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageHeaderAccessor
import org.springframework.stereotype.Component
import org.springframework.util.MimeTypeUtils
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler

@Component
class ChatStompErrorHandler(
    private val objectMapper: ObjectMapper,
) : StompSubProtocolErrorHandler() {

    private val log = LoggerFactory.getLogger(ChatStompErrorHandler::class.java)

    override fun handleClientMessageProcessingError(
        clientMessage: Message<ByteArray>?,
        ex: Throwable,
    ): Message<ByteArray>? {
        val business = findBusinessException(ex)
        val body = if (business != null) {
            log.info("STOMP frame rejected: {}", business.errorCode)
            ErrorResponse(business.errorCode, business.value)
        } else {
            log.error("Unexpected error while processing a STOMP frame.", ex)
            ErrorResponse(ErrorCode.INTERNAL_SERVER_ERROR)
        }

        val errorAccessor = StompHeaderAccessor.create(StompCommand.ERROR)
        errorAccessor.message = body.errorCode
        errorAccessor.setContentType(MimeTypeUtils.APPLICATION_JSON)
        errorAccessor.setLeaveMutable(true)

        val clientAccessor = clientMessage?.let {
            MessageHeaderAccessor.getAccessor(it, StompHeaderAccessor::class.java)
        }
        return handleInternal(errorAccessor, objectMapper.writeValueAsBytes(body), ex, clientAccessor)
    }

    private fun findBusinessException(ex: Throwable): BusinessException? =
        generateSequence(ex) { it.cause }.filterIsInstance<BusinessException>().firstOrNull()
}
```
### cloud/oracle/OracleObjectStorageService.kt

```kotlin
package com.dogGetDrunk.meetjyou.cloud.oracle

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ObjectNamePage
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.config.OracleProps
import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.oracle.bmc.model.BmcException
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.requests.GetObjectRequest
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest
import com.oracle.bmc.objectstorage.requests.PutObjectRequest
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.ByteArrayInputStream
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date

@Service
class OracleObjectStorageService(
    private val objectStorageClient: ObjectStorageClient,
    private val props: OracleProps,
) {
    private val log = LoggerFactory.getLogger(OracleObjectStorageService::class.java)

    companion object {
        private const val NOT_FOUND_STATUS = 404
        private const val LIST_PAGE_LIMIT = 1000
        private const val LIST_FIELDS = "name"
        private const val IF_NONE_MATCH_ANY = "*"
    }

    private val downloadParCache: Cache<String, ParResponse> = Caffeine.newBuilder()
        .expireAfterWrite(Duration.ofMinutes(maxOf(props.parExpirationMinutes * 4 / 5, 1L)))
        .maximumSize(1024)
        .build()

    fun createUploadPar(objectKey: String): ParResponse {
        return createPar(
            objectKey = objectKey,
            accessType = CreatePreauthenticatedRequestDetails.AccessType.ObjectWrite,
            httpMethod = "PUT",
            operation = "upload",
        )
    }

    fun createDownloadPar(objectKey: String): ParResponse {
        downloadParCache.getIfPresent(objectKey)?.let { cached ->
            log.debug("Download PAR cache hit. objectKey={}", objectKey)
            return cached
        }

        val par = createPar(
            objectKey = objectKey,
            accessType = CreatePreauthenticatedRequestDetails.AccessType.ObjectRead,
            httpMethod = "GET",
            operation = "download",
        )
        downloadParCache.put(objectKey, par)
        return par
    }

    fun getObjectContent(objectKey: String): ByteArray? {
        val request = GetObjectRequest.builder()
            .namespaceName(props.namespace)
            .bucketName(props.bucketName)
            .objectName(objectKey)
            .build()

        return try {
            objectStorageClient.getObject(request).inputStream.use { it.readBytes() }
        } catch (exception: BmcException) {
            if (exception.statusCode == NOT_FOUND_STATUS) {
                log.warn("Object not found in OCI Object Storage. objectKey={}", objectKey)
                return null
            }
            throw ExternalServiceException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE, objectKey, exception)
        }
    }

        fun putObjectIfAbsent(objectKey: String, content: ByteArray, contentType: String) {
        val request = PutObjectRequest.builder()
            .namespaceName(props.namespace)
            .bucketName(props.bucketName)
            .objectName(objectKey)
            .ifNoneMatch(IF_NONE_MATCH_ANY)
            .contentType(contentType)
            .contentLength(content.size.toLong())
            .putObjectBody(ByteArrayInputStream(content))
            .build()

        try {
            objectStorageClient.putObject(request)
        } catch (e: BmcException) {
            log.error("Failed to put object to OCI Object Storage. objectKey={}, status={}", objectKey, e.statusCode)
            throw ExternalServiceException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE, objectKey, e)
        }
        log.info("Put object to OCI Object Storage. objectKey={}, size={}", objectKey, content.size)
    }

        fun listObjectNames(prefix: String, start: String?): ObjectNamePage {
        val request = ListObjectsRequest.builder()
            .namespaceName(props.namespace)
            .bucketName(props.bucketName)
            .prefix(prefix)
            .start(start)
            .limit(LIST_PAGE_LIMIT)
            .fields(LIST_FIELDS)
            .build()
        val listObjects = objectStorageClient.listObjects(request).listObjects
        return ObjectNamePage(
            names = listObjects.objects.map { it.name },
            nextStart = listObjects.nextStartWith,
        )
    }

    fun deleteObject(objectKey: String): Boolean {
        downloadParCache.invalidate(objectKey)
        return try {
            val deleteRequest = DeleteObjectRequest.builder()
                .namespaceName(props.namespace)
                .bucketName(props.bucketName)
                .objectName(objectKey)
                .build()

            objectStorageClient.deleteObject(deleteRequest)

            log.info("Deleted object from OCI Object Storage. objectKey={}", objectKey)
            true
        } catch (exception: BmcException) {
            if (exception.statusCode == NOT_FOUND_STATUS) {
                log.warn("Object already absent from OCI Object Storage. objectKey={}", objectKey)
                return true
            }
            logDeleteFailure(objectKey, exception)
        } catch (exception: Exception) {
            logDeleteFailure(objectKey, exception)
        }
    }

    private fun logDeleteFailure(objectKey: String, exception: Exception): Boolean {
        log.error("Failed to delete object from OCI Object Storage. objectKey={}", objectKey, exception)
        return false
    }

    private fun createPar(
        objectKey: String,
        accessType: CreatePreauthenticatedRequestDetails.AccessType,
        httpMethod: String,
        operation: String,
    ): ParResponse {
        val now = Instant.now()
        val expiresAt = now.plus(props.parExpirationMinutes, ChronoUnit.MINUTES)

        log.info("Creating OCI PAR. objectKey={}, accessType={}, httpMethod={}", objectKey, accessType, httpMethod)

        val par = requestPar(objectKey, accessType, operation, now, expiresAt)
        val parUrl = "${props.parBaseUrl}${par.accessUri}"

        log.info(
            "Created OCI PAR. objectKey={}, accessType={}, httpMethod={}, expiresAt={}",
            objectKey,
            accessType,
            httpMethod,
            expiresAt,
        )

        return ParResponse(
            url = parUrl,
            httpMethod = httpMethod,
            expiresAt = expiresAt,
        )
    }

    private fun requestPar(
        objectKey: String,
        accessType: CreatePreauthenticatedRequestDetails.AccessType,
        operation: String,
        now: Instant,
        expiresAt: Instant,
    ): PreauthenticatedRequest {
        val details = CreatePreauthenticatedRequestDetails.builder()
            .name(buildParName(objectKey, operation, now))
            .objectName(objectKey)
            .accessType(accessType)
            .timeExpires(Date.from(expiresAt))
            .build()

        val request = CreatePreauthenticatedRequestRequest.builder()
            .namespaceName(props.namespace)
            .bucketName(props.bucketName)
            .createPreauthenticatedRequestDetails(details)
            .build()

        val response = try {
            objectStorageClient.createPreauthenticatedRequest(request)
        } catch (e: BmcException) {
            throw ExternalServiceException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE, objectKey, e)
        }
        return response.preauthenticatedRequest
            ?: throw ExternalServiceException(
                ErrorCode.IMAGE_STORAGE_UNAVAILABLE,
                objectKey,
                IllegalStateException("OCI returned no PAR"),
            )
    }

    private fun buildParName(
        objectKey: String,
        operation: String,
        now: Instant,
    ): String {
        val sanitizedObjectKey = objectKey
            .replace("/", "-")
            .replace("_", "-")

        return "meetjyou-$operation-$sanitizedObjectKey-${now.toEpochMilli()}"
    }
}
```
