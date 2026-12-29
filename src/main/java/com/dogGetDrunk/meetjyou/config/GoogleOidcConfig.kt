package com.dogGetDrunk.meetjyou.config

import com.dogGetDrunk.meetjyou.auth.social.google.BoundedHttpTransport
import com.dogGetDrunk.meetjyou.auth.social.google.GoogleOidcProperties
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager
import com.google.api.client.json.gson.GsonFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

@Configuration
class GoogleOidcConfig(
    private val props: GoogleOidcProperties
) {

    @Bean
    fun googleIdTokenVerifier(): GoogleIdTokenVerifier {
        val transport = BoundedHttpTransport(CERTS_TIMEOUT, CERTS_TIMEOUT)
        val publicKeys = GooglePublicKeysManager.Builder(transport, GsonFactory.getDefaultInstance())
            .setPublicCertsEncodedUrl(props.certsUrl)
            .build()

        return GoogleIdTokenVerifier.Builder(publicKeys)
            .setAudience(props.clientIds)
            .build()
    }

    private companion object {
        val CERTS_TIMEOUT: Duration = Duration.ofSeconds(3)
    }
}
