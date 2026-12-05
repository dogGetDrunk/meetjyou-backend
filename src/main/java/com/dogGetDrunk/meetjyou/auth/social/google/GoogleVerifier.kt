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

    // The library's verify(String) runs parse -> payload check -> public key fetch -> signature check and
    // lets the same IOException out of both a malformed token (header not JSON) and an unreachable
    // Google, while a token without dots throws IllegalArgumentException. Running the steps here keeps
    // the client's fault (401) apart from a provider outage (503).
    private fun fetchAndVerify(idToken: String): GoogleIdToken {
        val parsed = parse(idToken)
        loadPublicKeys()
        // A bad signature (wrong key, wrong length) makes verify() return false; it throws only when the
        // key cache expired in between and the refetch failed, which is again Google's side.
        val verified = try {
            googleIdTokenVerifier.verify(parsed)
        } catch (e: IOException) {
            throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
        } catch (e: GeneralSecurityException) {
            throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
        }
        return parsed.takeIf { verified } ?: throw InvalidJwtException()
    }

    private fun parse(idToken: String): GoogleIdToken = try {
        GoogleIdToken.parse(googleIdTokenVerifier.jsonFactory, idToken)
    } catch (e: IllegalArgumentException) {
        throw InvalidJwtException()
    } catch (e: IOException) {
        throw InvalidJwtException()
    }

    // Fetches Google's certificates (cached by the library); any failure here is Google's side.
    private fun loadPublicKeys() {
        try {
            googleIdTokenVerifier.publicKeysManager.publicKeys
        } catch (e: IOException) {
            throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
        } catch (e: GeneralSecurityException) {
            throw ExternalServiceException(ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE, GOOGLE, e)
        }
    }

    fun verifyIdToken(token: IdToken, nonce: String?): SocialPrincipal {
        val sample = Timer.start(meterRegistry)
        val startedNs = System.nanoTime()

        return try {
            val verifiedJwt = fetchAndVerify(token.value)

            val payload = verifiedJwt.payload
            val subject = payload.subject ?: throw InvalidJwtException(message = SocialTokenRejection.MISSING_SUBJECT)
            // An unverified email is dropped, not rejected: email is contact data, not identity.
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
