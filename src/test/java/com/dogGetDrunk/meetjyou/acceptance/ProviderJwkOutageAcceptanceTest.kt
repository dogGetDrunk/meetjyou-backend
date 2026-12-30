package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.AudienceValidator
import com.dogGetDrunk.meetjyou.auth.social.IdToken
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleJwksCache
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleJwtDecoder
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleOidcProperties
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleVerifier
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoJwkSource
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoOidcProperties
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoVerifier
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator
import com.nimbusds.jose.jwk.source.JWKSetRetrievalException
import com.nimbusds.jose.jwk.source.JWKSetSource
import com.nimbusds.jose.proc.JWSVerificationKeySelector
import com.nimbusds.jose.proc.SecurityContext
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.nimbusds.jwt.proc.DefaultJWTProcessor
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.web.client.RestClient
import java.io.IOException
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.Date

/**
 * AC11..AC14, AC27: Kakao and Apple JWKS outage handling, rate-limited lookups, recovery and
 * known-kid behavior when cache expires or outage tolerance elapses during a rate-limit window.
 */
class ProviderJwkOutageAcceptanceTest : BehaviorSpec() {

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        registerNoKeySetOutageCases()
        registerExpiredOutageCases()
        registerUnknownKidCases()
        registerRecoveryCases()
        registerKnownKidWithinToleranceCases()
        registerKnownKidPastToleranceCases()
    }

    private fun registerNoKeySetOutageCases() {
        given("AC11 키를 한 번도 받지 못한 상태에서 키 서버가 계속 실패하면") {
            `when`("Apple 로그인을 5번 시도하면") {
                then("AC11 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = appleVerifier(origin, LONG_TTL, RATE_LIMIT_30S)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(appleToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }
            `when`("Kakao 로그인을 5번 시도하면") {
                then("AC11 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = kakaoVerifier(origin, LONG_TTL, RATE_LIMIT_30S)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }
        }
    }

    private fun assertExpiredOutage(origin: FakeOrigin, verifier: SocialVerifier, token: IdToken) {
        verifier.verifyAndExtract(token, NONCE).subject shouldBe SUBJECT
        origin.calls shouldBe 1
        origin.failing = true
        Thread.sleep(PAST_OUTAGE_TOLERANCE_MILLIS)
        val callsBeforeBurst = origin.calls
        repeat(FIVE_ATTEMPTS) {
            assertProviderUnavailable { verifier.verifyAndExtract(token, NONCE) }
        }
        (origin.calls - callsBeforeBurst) shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
    }

    private fun registerExpiredOutageCases() {
        given("AC12 받아 둔 키가 허용 기간을 지나고 키 서버가 계속 실패하면") {
            `when`("Apple 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 재조회 제한 창 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, OUTAGE_TTL, OUTAGE_RATE_LIMIT, OUTAGE_TOLERANCE)
                    assertExpiredOutage(origin, verifier, appleToken(KEY_1))
                }
            }
            `when`("Kakao 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 재조회 제한 창 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, OUTAGE_TTL, OUTAGE_RATE_LIMIT, OUTAGE_TOLERANCE)
                    assertExpiredOutage(origin, verifier, kakaoToken(KEY_1))
                }
            }
        }
    }

    private fun assertUnknownKidRejected(
        origin: FakeOrigin,
        verifier: SocialVerifier,
        knownToken: IdToken,
        unknownToken: IdToken,
        assertRejected: (() -> Unit) -> Unit,
    ) {
        verifier.verifyAndExtract(knownToken, NONCE).subject shouldBe SUBJECT
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
        origin.failing = true
        Thread.sleep(PAST_SHORT_TTL_MILLIS)
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
    }

    private fun registerUnknownKidCases() {
        given("AC13 쓸 수 있는 키 묶음이 있을 때") {
            `when`("Apple에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(InvalidJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, NARROW_RATE_LIMIT, LONG_OUTAGE_TOLERANCE)
                    assertUnknownKidRejected(origin, verifier, appleToken(KEY_1), appleToken(KEY_2)) {
                        shouldThrow<InvalidJwtException>(it)
                    }
                }
            }
            `when`("Kakao에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(BadJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, NARROW_RATE_LIMIT, LONG_OUTAGE_TOLERANCE)
                    assertUnknownKidRejected(origin, verifier, kakaoToken(KEY_1), kakaoToken(KEY_2)) {
                        shouldThrow<BadJwtException>(it)
                    }
                }
            }
        }
    }

    private fun assertRecovery(origin: FakeOrigin, verifier: SocialVerifier, token: IdToken) {
        repeat(FIVE_ATTEMPTS) {
            assertProviderUnavailable { verifier.verifyAndExtract(token, NONCE) }
        }
        origin.failing = false
        Thread.sleep(PAST_RECOVERY_RATE_LIMIT_MILLIS)
        verifier.verifyAndExtract(token, NONCE).subject shouldBe SUBJECT
    }

    private fun registerRecoveryCases() {
        given("AC14 키 서버가 돌아오고 조회 제한 시간이 지난 뒤") {
            `when`("키 없이 실패하던 Apple에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = appleVerifier(origin, RECOVERY_TTL, RECOVERY_RATE_LIMIT)
                    assertRecovery(origin, verifier, appleToken(KEY_1))
                }
            }
            `when`("키 없이 실패하던 Kakao에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = kakaoVerifier(origin, RECOVERY_TTL, RECOVERY_RATE_LIMIT)
                    assertRecovery(origin, verifier, kakaoToken(KEY_1))
                }
            }
        }
    }

    private fun assertKnownKidWithinTolerance(
        origin: FakeOrigin,
        verifier: SocialVerifier,
        knownToken: IdToken,
        unknownToken: IdToken,
        assertRejected: (() -> Unit) -> Unit,
    ) {
        verifier.verifyAndExtract(knownToken, NONCE).subject shouldBe SUBJECT
        origin.failing = true
        Thread.sleep(PAST_MEDIUM_TTL_MILLIS)
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
        assertSuccessOrProviderUnavailable { verifier.verifyAndExtract(knownToken, NONCE).subject }
    }

    private fun registerKnownKidWithinToleranceCases() {
        given("AC27 키 서버가 실패 중이고 캐시 TTL 만료 뒤 모르는 kid로 재조회 제한에 걸렸을 때") {
            `when`("Apple에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, MEDIUM_TTL, MEDIUM_RATE_LIMIT, LONG_OUTAGE_TOLERANCE)
                    assertKnownKidWithinTolerance(origin, verifier, appleToken(KEY_1), appleToken(KEY_2)) {
                        shouldThrow<InvalidJwtException>(it)
                    }
                }
            }
            `when`("Kakao에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, MEDIUM_TTL, MEDIUM_RATE_LIMIT, LONG_OUTAGE_TOLERANCE)
                    assertKnownKidWithinTolerance(origin, verifier, kakaoToken(KEY_1), kakaoToken(KEY_2)) {
                        shouldThrow<BadJwtException>(it)
                    }
                }
            }
        }
    }

    private fun assertKnownKidPastTolerance(
        origin: FakeOrigin,
        verifier: SocialVerifier,
        knownToken: IdToken,
    ) {
        verifier.verifyAndExtract(knownToken, NONCE).subject shouldBe SUBJECT
        origin.failing = true
        Thread.sleep(PAST_SHORT_OUTAGE_TOLERANCE_MILLIS)
        repeat(FIVE_ATTEMPTS) {
            assertProviderUnavailable { verifier.verifyAndExtract(knownToken, NONCE) }
        }
    }

    private fun registerKnownKidPastToleranceCases() {
        given("AC27 받아 둔 키의 사용 기간이 지난 채 재조회 제한에 걸리면") {
            `when`("Apple에 그 키로 서명된 정상 토큰을 반복 전송하면") {
                then("AC27 401이 아니라 계속 503 SOCIAL_PROVIDER_UNAVAILABLE이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, NARROW_RATE_LIMIT, SHORT_OUTAGE_TOLERANCE)
                    assertKnownKidPastTolerance(origin, verifier, appleToken(KEY_1))
                }
            }
            `when`("Kakao에 그 키로 서명된 정상 토큰을 반복 전송하면") {
                then("AC27 401이 아니라 계속 503 SOCIAL_PROVIDER_UNAVAILABLE이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, NARROW_RATE_LIMIT, SHORT_OUTAGE_TOLERANCE)
                    assertKnownKidPastTolerance(origin, verifier, kakaoToken(KEY_1))
                }
            }
        }
    }

    private fun assertProviderUnavailable(block: () -> Unit) {
        shouldThrow<ExternalServiceException>(block).errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
    }

    private fun assertSuccessOrProviderUnavailable(block: () -> String) {
        try {
            block() shouldBe SUBJECT
        } catch (e: ExternalServiceException) {
            e.errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
        }
    }

    private fun appleVerifier(
        origin: JWKSetSource<SecurityContext>,
        cacheTtl: Duration,
        rateLimitInterval: Duration,
        outageTolerance: Duration = LONG_OUTAGE_TOLERANCE,
    ): AppleVerifier {
        val cache = AppleJwksCache.create(origin, cacheTtl, outageTolerance, rateLimitInterval)
        return AppleVerifier(AppleJwtDecoder(APPLE_PROPS, cache), SimpleMeterRegistry())
    }

    private fun kakaoVerifier(
        origin: JWKSetSource<SecurityContext>,
        cacheTtl: Duration,
        rateLimitInterval: Duration,
        outageTolerance: Duration = LONG_OUTAGE_TOLERANCE,
    ): KakaoVerifier {
        val source = KakaoJwkSource.create(origin, cacheTtl, outageTolerance, rateLimitInterval)
        val processor = DefaultJWTProcessor<SecurityContext>()
        processor.jwsKeySelector = JWSVerificationKeySelector(JWSAlgorithm.RS256, source)
        processor.setJWTClaimsSetVerifier { _, _ -> }
        val decoder = NimbusJwtDecoder(processor)
        decoder.setJwtValidator(
            DelegatingOAuth2TokenValidator(
                JwtTimestampValidator(),
                JwtIssuerValidator(KAKAO_PROPS.issuer),
                AudienceValidator(KAKAO_PROPS.clientId),
            ),
        )
        return KakaoVerifier(KAKAO_PROPS, decoder, SimpleMeterRegistry(), RestClient.create())
    }

    private fun appleToken(key: RSAKey): IdToken =
        IdToken(signToken(key, APPLE_PROPS.issuer, APPLE_PROPS.clientId, sha256Hex(NONCE)))

    private fun kakaoToken(key: RSAKey): IdToken =
        IdToken(signToken(key, KAKAO_PROPS.issuer, KAKAO_PROPS.clientId, NONCE))

    private fun signToken(key: RSAKey, issuer: String, audience: String, nonceClaim: String): String {
        val now = Instant.now()
        val claims = JWTClaimsSet.Builder()
            .issuer(issuer)
            .audience(audience)
            .subject(SUBJECT)
            .claim("nonce", nonceClaim)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(TOKEN_LIFETIME_SECONDS)))
            .build()
        val jwt = SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.keyID).build(), claims)
        jwt.sign(RSASSASigner(key))
        return jwt.serialize()
    }

    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private class FakeOrigin(
        var keySet: JWKSet,
        var failing: Boolean = false,
    ) : JWKSetSource<SecurityContext> {
        var calls = 0

        override fun getJWKSet(
            refreshEvaluator: JWKSetCacheRefreshEvaluator,
            currentTime: Long,
            context: SecurityContext?,
        ): JWKSet {
            calls++
            if (failing) throw JWKSetRetrievalException("JWKS unavailable", IOException("connection refused"))
            return keySet
        }

        override fun close() = Unit
    }

    private companion object {
        const val KID_1 = "provider-key-1"
        const val KID_2 = "provider-key-2"
        const val SUBJECT = "provider-sub-123"
        const val NONCE = "test-nonce"
        const val RSA_KEY_SIZE = 2048
        const val FIVE_ATTEMPTS = 5
        const val MAX_FETCHES_PER_WINDOW = 2
        const val TOKEN_LIFETIME_SECONDS = 600L

        // Every pair satisfies Nimbus JWKSourceBuilder's rule: rateLimitInterval < cacheTtl.
        val NARROW_RATE_LIMIT: Duration = Duration.ofMillis(80)
        val SHORT_TTL: Duration = Duration.ofMillis(100)
        val SHORT_OUTAGE_TOLERANCE: Duration = Duration.ofMillis(300)
        val MEDIUM_RATE_LIMIT: Duration = Duration.ofMillis(200)
        val MEDIUM_TTL: Duration = Duration.ofMillis(300)
        val RECOVERY_RATE_LIMIT: Duration = Duration.ofMillis(250)
        val RECOVERY_TTL: Duration = Duration.ofMillis(400)
        val OUTAGE_RATE_LIMIT: Duration = Duration.ofMillis(500)
        val OUTAGE_TTL: Duration = Duration.ofMillis(600)
        val OUTAGE_TOLERANCE: Duration = Duration.ofMillis(800)
        val RATE_LIMIT_30S: Duration = Duration.ofSeconds(30)
        val LONG_TTL: Duration = Duration.ofMinutes(10)
        val LONG_OUTAGE_TOLERANCE: Duration = Duration.ofHours(24)

        const val PAST_SHORT_TTL_MILLIS = 200L
        const val PAST_SHORT_OUTAGE_TOLERANCE_MILLIS = 450L
        const val PAST_MEDIUM_TTL_MILLIS = 400L
        const val PAST_RECOVERY_RATE_LIMIT_MILLIS = 400L
        const val PAST_OUTAGE_TOLERANCE_MILLIS = 1_000L

        val KEY_1: RSAKey = RSAKeyGenerator(RSA_KEY_SIZE).keyID(KID_1).generate()
        val KEY_2: RSAKey = RSAKeyGenerator(RSA_KEY_SIZE).keyID(KID_2).generate()

        val APPLE_PROPS = AppleOidcProperties(
            issuer = "https://appleid.apple.com",
            jwksUri = "https://appleid.apple.com/auth/keys",
            clientId = "test-apple-client",
            clockSkewSeconds = 60,
            jwkCacheTtlMinutes = 10,
        )
        val KAKAO_PROPS = KakaoOidcProperties(
            issuer = "https://kauth.kakao.com",
            jwksUri = "https://kauth.kakao.com/oauth/keys",
            accessTokenInfoUri = "https://kauth.kakao.com/v1/user/access_token_info",
            userInfoUri = "https://kapi.kakao.com/v2/user/me",
            clientId = "test-client-id",
            appId = "12345678",
            clockSkewSeconds = 60,
            jwkCacheTtlMinutes = 10,
        )
    }
}
