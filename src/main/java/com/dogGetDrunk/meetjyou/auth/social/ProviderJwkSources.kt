package com.dogGetDrunk.meetjyou.auth.social

import com.nimbusds.jose.KeySourceException
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.JWKSelector
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator
import com.nimbusds.jose.jwk.source.JWKSetSource
import com.nimbusds.jose.jwk.source.JWKSource
import com.nimbusds.jose.jwk.source.JWKSourceBuilder
import com.nimbusds.jose.jwk.source.RateLimitReachedException
import com.nimbusds.jose.proc.SecurityContext
import java.time.Duration

/**
 * The key source of a social provider: the whole set cached for [cacheTtl], refetches rate limited and the
 * last set served for [outageTolerance] when a refetch fails.
 */
object ProviderJwkSources {
    fun create(
        origin: JWKSetSource<SecurityContext>,
        cacheTtl: Duration,
        refreshTimeout: Duration,
        outageTolerance: Duration,
        rateLimitInterval: Duration,
    ): JWKSource<SecurityContext> {
        val recording = RecordingJwkSetSource(origin)
        val chain = JWKSourceBuilder.create(recording)
            .cache(cacheTtl.toMillis(), refreshTimeout.toMillis())
            .refreshAheadCache(false)
            .rateLimited(rateLimitInterval.toMillis())
            .outageTolerant(outageTolerance.toMillis())
            .build()
        return LastKnownKeysJwkSource(chain, recording, outageTolerance)
    }
}

private data class FetchedKeys(val keys: JWKSet, val fetchedAtMillis: Long)

private class RecordingJwkSetSource(
    private val origin: JWKSetSource<SecurityContext>,
) : JWKSetSource<SecurityContext> {
    // One reference, so a reader never pairs a new set with an old time.
    @Volatile
    var last: FetchedKeys? = null
        private set

    override fun getJWKSet(
        refreshEvaluator: JWKSetCacheRefreshEvaluator?,
        currentTime: Long,
        context: SecurityContext?,
    ): JWKSet = origin.getJWKSet(refreshEvaluator, currentTime, context)
        .also { last = FetchedKeys(it, currentTime) }

    override fun close() = origin.close()
}

/**
 * A rate-limit hit says nothing about the keys. While the last set may still be served it answers, so a
 * known kid stays valid and an unknown one is the token's fault. Without such a set it is a provider outage.
 */
private class LastKnownKeysJwkSource(
    private val delegate: JWKSource<SecurityContext>,
    private val recording: RecordingJwkSetSource,
    private val outageTolerance: Duration,
) : JWKSource<SecurityContext> {
    override fun get(selector: JWKSelector, context: SecurityContext?): List<JWK> = try {
        delegate.get(selector, context)
    } catch (e: RateLimitReachedException) {
        val usable = recording.last?.takeIf { isUsable(it) }
            ?: throw KeySourceException("No usable key set", e)
        selector.select(usable.keys)
    }

    private fun isUsable(fetched: FetchedKeys): Boolean =
        System.currentTimeMillis() - fetched.fetchedAtMillis < outageTolerance.toMillis()
}
