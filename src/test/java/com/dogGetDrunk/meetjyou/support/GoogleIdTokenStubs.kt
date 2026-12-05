package com.dogGetDrunk.meetjyou.support

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.json.webtoken.JsonWebSignature
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import java.util.Base64

/**
 * Makes a mocked GoogleIdTokenVerifier accept the returned token as valid. GoogleVerifier parses the
 * token itself before asking the verifier, so the claims must travel inside the token string: the
 * token is JWT-shaped and unsigned, and only the verifier's signature/payload check is stubbed to pass.
 */
object GoogleIdTokenStubs {
    private val json = GsonFactory.getDefaultInstance()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private const val PLACEHOLDER_SIGNATURE = "c2ln"

    fun acceptAs(
        verifier: GoogleIdTokenVerifier,
        subject: String,
        email: String,
        nonce: String,
        emailVerified: Boolean = true,
    ): String {
        Mockito.`when`(verifier.jsonFactory).thenReturn(json)
        Mockito.`when`(verifier.publicKeysManager).thenReturn(Mockito.mock(GooglePublicKeysManager::class.java))
        Mockito.`when`(verifier.verify(any(GoogleIdToken::class.java))).thenReturn(true)

        val payload = GoogleIdToken.Payload()
        payload.subject = subject
        payload.email = email
        payload.emailVerified = emailVerified
        payload.nonce = nonce
        val header = JsonWebSignature.Header().setAlgorithm("RS256")
        return "${encode(header)}.${encode(payload)}.$PLACEHOLDER_SIGNATURE"
    }

    private fun encode(value: Any): String = encoder.encodeToString(json.toByteArray(value))
}
