package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.terms.dto.TermsUploadPar
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.security.MessageDigest

@Component
class TermsContentUrlGeneratorImpl(
    private val oracleObjectStorageService: OracleObjectStorageService,
) : TermsContentUrlGenerator {
    private val log = LoggerFactory.getLogger(TermsContentUrlGeneratorImpl::class.java)

    override fun generateDownloadPar(contentObjectKey: String): ParResponse {
        log.info("Generating terms download PAR. contentObjectKey={}", contentObjectKey)
        return oracleObjectStorageService.createDownloadPar(contentObjectKey)
    }

    override fun generateUploadPar(type: TermsType, version: String): TermsUploadPar {
        val objectKey = TermsContentKeys.staging(type, version)
        log.info("Generating terms upload PAR. type={}, objectKey={}", type, objectKey)

        val par = oracleObjectStorageService.createUploadPar(objectKey)
        return TermsUploadPar(objectKey = objectKey, par = par)
    }

    // The bytes written are the bytes hashed, so a staging overwrite racing this call cannot make
    // the published object differ from the stored hash.
    override fun publishContent(type: TermsType, version: String, expectedHash: String): String? {
        val stagingKey = TermsContentKeys.staging(type, version)
        val content = verifiedContent(stagingKey, expectedHash) ?: return null

        val publishedKey = TermsContentKeys.newPublished()
        oracleObjectStorageService.putObjectIfAbsent(publishedKey, content, HTML_CONTENT_TYPE)
        log.info("Published terms content. stagingKey={}, publishedKey={}", stagingKey, publishedKey)
        return publishedKey
    }

    private fun verifiedContent(stagingKey: String, expectedHash: String): ByteArray? {
        val content = oracleObjectStorageService.getObjectContent(stagingKey) ?: return null
        val matches = sha256Hex(content).equals(expectedHash, ignoreCase = true)
        if (!matches) {
            log.warn("Terms content hash mismatch. stagingKey={}", stagingKey)
        }
        return content.takeIf { matches }
    }

    private fun sha256Hex(content: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val HTML_CONTENT_TYPE = "text/html; charset=utf-8"
    }
}
