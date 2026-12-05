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

    /**
     * Writes [content] to [objectKey] only if no object exists there (`If-None-Match: *`), so a stored
     * object can never be replaced through this call. Every OCI failure, the 412 "already exists" included,
     * surfaces as a storage outage: with a fresh key a 412 most likely means the SDK retried a PUT whose
     * first attempt was stored but whose response was lost, which is not a bug in the caller.
     */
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

    /** Lists object names under [prefix], one page per call. Failures are thrown as they are. */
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

        // The PAR URL itself grants anonymous read/write until expiresAt, so it is deliberately
        // never logged — only enough context to correlate this creation in the logs.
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
