package com.dogGetDrunk.meetjyou.auth.social.google

import com.dogGetDrunk.meetjyou.auth.social.AccessToken
import com.dogGetDrunk.meetjyou.auth.social.IdToken
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.json.webtoken.JsonWebSignature
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.time.Instant

/**
 * The real GoogleIdTokenVerifier runs (parse, payload checks, signature) over generated RSA keys; only
 * the certificate source (GooglePublicKeysManager) is mocked, so no network is used.
 */
class GoogleVerifierTest : BehaviorSpec() {

    private val keysManager: GooglePublicKeysManager = mockk()
    private val sut = GoogleVerifier(realVerifier(keysManager), SimpleMeterRegistry())

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach {
            every { keysManager.jsonFactory } returns JSON
            every { keysManager.publicKeys } returns listOf(TRUSTED_KEYS.public)
        }

        validTokenCases()
        rejectedTokenCases()
        malformedTokenCases()
        providerFailureCases()
    }

    private fun validTokenCases() {
        given("Google이 서명한 유효한 ID token") {
            `when`("nonce가 일치하면") {
                then("검증된 subject와 email을 담은 SocialPrincipal을 반환한다") {
                    val result = sut.verifyAndExtract(IdToken(signedToken()), NONCE)

                    result.authProvider shouldBe AuthProvider.GOOGLE
                    result.subject shouldBe SUBJECT
                    result.email shouldBe EMAIL
                }
            }
            `when`("email_verified가 false이면") {
                then("미검증 email은 버리고 SocialPrincipal을 반환한다") {
                    val result = sut.verifyAndExtract(IdToken(signedToken(emailVerified = false)), NONCE)

                    result.subject shouldBe SUBJECT
                    result.email shouldBe null
                }
            }
            `when`("email claim이 없으면") {
                then("email 없이 SocialPrincipal을 반환한다") {
                    val result = sut.verifyAndExtract(IdToken(signedToken(email = null)), NONCE)

                    result.subject shouldBe SUBJECT
                    result.email shouldBe null
                }
            }
        }
    }

    private fun rejectedTokenCases() {
        given("서명은 읽히지만 받아들일 수 없는 ID token") {
            `when`("nonce를 전달하지 않으면") {
                then("InvalidJwtException을 던진다") {
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken(signedToken()), nonce = null) }
                }
            }
            `when`("nonce가 일치하지 않으면") {
                then("InvalidJwtException을 던진다") {
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken(signedToken()), "wrong-nonce") }
                }
            }
            `when`("Google 키가 아닌 키로 서명했으면") {
                then("InvalidJwtException을 던진다") {
                    val forged = signedToken(signer = UNTRUSTED_KEYS)
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken(forged), NONCE) }
                }
            }
            `when`("AccessToken을 전달하면") {
                then("InvalidJwtException을 던진다") {
                    shouldThrow<InvalidJwtException> {
                        sut.verifyAndExtract(AccessToken("some.access.token"), nonce = null)
                    }
                }
            }
        }
    }

    // Client-made garbage: before the parse step was split out these surfaced as 500 or as a fake 503.
    private fun malformedTokenCases() {
        given("형식이 깨진 ID token") {
            `when`("점(.)이 없는 문자열이면") {
                then("500이 아니라 InvalidJwtException(401)을 던진다") {
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken("abc"), NONCE) }
                }
            }
            `when`("헤더가 JSON이 아니면") {
                then("Google 장애(503)가 아니라 InvalidJwtException(401)을 던진다") {
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken(NON_JSON_HEADER_TOKEN), NONCE) }
                }
            }
            `when`("서명 바이트 길이가 RSA 키와 맞지 않으면") {
                then("InvalidJwtException(401)을 던진다") {
                    val token = "${signedToken().substringBeforeLast('.')}.$SHORT_SIGNATURE"
                    shouldThrow<InvalidJwtException> { sut.verifyAndExtract(IdToken(token), NONCE) }
                }
            }
        }
    }

    private fun providerFailureCases() {
        given("Google 공개키를 가져오지 못하면") {
            `when`("IOException이면") {
                then("토큰 오류가 아닌 공급자 장애(ExternalServiceException, 503)로 던진다") {
                    every { keysManager.publicKeys } throws IOException("certs unreachable")

                    val e = shouldThrow<ExternalServiceException> { sut.verifyAndExtract(IdToken(signedToken()), NONCE) }
                    e.errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
                }
            }
            `when`("인증서를 해석하지 못하면(GeneralSecurityException)") {
                then("공급자 장애(ExternalServiceException, 503)로 던진다") {
                    every { keysManager.publicKeys } throws GeneralSecurityException("bad certificate")

                    val e = shouldThrow<ExternalServiceException> { sut.verifyAndExtract(IdToken(signedToken()), NONCE) }
                    e.errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
                }
            }
            `when`("키 캐시가 검증 도중 만료돼 다시 가져오다 실패하면") {
                then("토큰 오류로 위장하지 않고 공급자 장애(503)로 던진다") {
                    every { keysManager.publicKeys } returns listOf(TRUSTED_KEYS.public) andThenThrows
                        GeneralSecurityException("bad certificate on refetch")

                    val e = shouldThrow<ExternalServiceException> { sut.verifyAndExtract(IdToken(signedToken()), NONCE) }
                    e.errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
                }
            }
        }
    }

    private companion object {
        const val CLIENT_ID = "test-google-client"
        const val ISSUER = "https://accounts.google.com"
        const val SUBJECT = "google-sub-123"
        const val EMAIL = "user@example.com"
        const val NONCE = "test-nonce"
        const val LIFETIME_SECONDS = 600L
        const val RSA_KEY_SIZE = 2048

        // Header "ABC" (base64url "QUJD") is not JSON; payload "{}" and signature are placeholders.
        const val NON_JSON_HEADER_TOKEN = "QUJD.e30.c2ln"

        // 3 bytes, while an RS256 signature over a 2048-bit key is 256 bytes.
        const val SHORT_SIGNATURE = "AAAA"

        val JSON: GsonFactory = GsonFactory.getDefaultInstance()
        val TRUSTED_KEYS: KeyPair = rsaKeyPair()
        val UNTRUSTED_KEYS: KeyPair = rsaKeyPair()

        fun rsaKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("RSA").apply { initialize(RSA_KEY_SIZE) }.generateKeyPair()

        fun realVerifier(keysManager: GooglePublicKeysManager): GoogleIdTokenVerifier =
            GoogleIdTokenVerifier.Builder(keysManager).setAudience(listOf(CLIENT_ID)).build()

        fun signedToken(signer: KeyPair = TRUSTED_KEYS, email: String? = EMAIL, emailVerified: Boolean = true): String {
            val now = Instant.now().epochSecond
            val payload = GoogleIdToken.Payload()
            payload.issuer = ISSUER
            payload.audience = CLIENT_ID
            payload.subject = SUBJECT
            payload.issuedAtTimeSeconds = now
            payload.expirationTimeSeconds = now + LIFETIME_SECONDS
            payload.nonce = NONCE
            payload.emailVerified = emailVerified
            email?.let { payload.email = it }
            val header = JsonWebSignature.Header().setAlgorithm("RS256").setKeyId("google-test-key")
            return JsonWebSignature.signUsingRsaSha256(signer.private, JSON, header, payload)
        }
    }
}
