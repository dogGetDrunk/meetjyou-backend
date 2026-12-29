package com.dogGetDrunk.meetjyou.common.filter

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.fasterxml.jackson.databind.ObjectMapper
import com.github.benmanes.caffeine.cache.Caffeine
import io.github.bucket4j.Bandwidth
import io.github.bucket4j.Bucket
import io.github.bucket4j.Refill
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.server.RequestPath
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.util.pattern.PathPattern
import org.springframework.web.util.pattern.PathPatternParser
import java.time.Duration

/**
 * Per-IP rate limiting for auth endpoints prone to brute-force/abuse.
 * Buckets are kept in-memory (no Redis in this deployment); this is sufficient
 * for the current single-instance deployment but won't hold a shared limit
 * across multiple instances if the service is scaled horizontally.
 *
 * A request is matched to a limit the way it is matched to a controller (path patterns over the parsed
 * path), so every request that reaches a limited handler counts against that handler's bucket.
 */
@Component
class AuthRateLimitFilter(
    private val objectMapper: ObjectMapper,
) : OncePerRequestFilter() {

    /** [method] null limits every method on the path. */
    private class RateLimit(val pattern: PathPattern, val perWindow: Long, val method: HttpMethod?) {
        fun covers(request: HttpServletRequest, path: RequestPath): Boolean =
            (method == null || method.matches(request.method)) && pattern.matches(path.pathWithinApplication())
    }

    companion object {
        private const val TOKEN_LIMIT = 5L
        private const val SESSION_LIMIT = 10L
        private val WINDOW: Duration = Duration.ofMinutes(1)

        private val LIMITS = listOf(
            limit("/api/v1/auth/registration", TOKEN_LIMIT),
            limit("/api/v1/auth/nonce", SESSION_LIMIT),
            limit("/api/v1/auth/login", TOKEN_LIMIT),
            limit("/api/v1/auth/refresh", SESSION_LIMIT),
            limit("/api/v1/internal/load-test-token", TOKEN_LIMIT),
            limit("/api/v1/internal/load-test-tokens", TOKEN_LIMIT),
            // Linking verifies a provider token like login does; listing and unlinking do not.
            limit("/api/v1/users/me/social-accounts", TOKEN_LIMIT, HttpMethod.POST),
        )

        private fun limit(pattern: String, perWindow: Long, method: HttpMethod? = null): RateLimit =
            RateLimit(PathPatternParser.defaultInstance.parse(pattern), perWindow, method)
    }

    private val buckets = Caffeine.newBuilder()
        .expireAfterAccess(Duration.ofMinutes(10))
        .maximumSize(50_000)
        .build<String, Bucket>()

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = findLimit(request) == null

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val limit = findLimit(request)
        if (limit == null || tryConsume(request, limit)) {
            filterChain.doFilter(request, response)
            return
        }

        response.status = ErrorCode.RATE_LIMIT_EXCEEDED.status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        objectMapper.writeValue(response.writer, ErrorResponse(ErrorCode.RATE_LIMIT_EXCEEDED))
    }

    private fun findLimit(request: HttpServletRequest): RateLimit? {
        val path = RequestPath.parse(request.requestURI, request.contextPath)
        return LIMITS.firstOrNull { it.covers(request, path) }
    }

    // Keyed by the matched pattern, never by the request's own spelling of the path.
    private fun tryConsume(request: HttpServletRequest, limit: RateLimit): Boolean {
        val key = "${request.remoteAddr}:${limit.pattern.patternString}"
        return buckets.get(key) { newBucket(limit.perWindow) }.tryConsume(1)
    }

    private fun newBucket(perWindow: Long): Bucket =
        Bucket.builder()
            .addLimit(Bandwidth.classic(perWindow, Refill.greedy(perWindow, WINDOW)))
            .build()
}
