package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.TermsNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.DuplicateTermsVersionException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.InactiveTermsAccessException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.InvalidTermsAgreementException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.InvalidTermsUuidException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.MissingRequiredTermsAgreementException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.TermsContentVerificationException
import com.dogGetDrunk.meetjyou.notification.broadcast.TermsReconsentBroadcaster
import com.dogGetDrunk.meetjyou.notification.broadcast.dto.BroadcastResultResponse
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.terms.dto.GetTermsContentUrlResponse
import com.dogGetDrunk.meetjyou.terms.dto.GetTermsResponse
import com.dogGetDrunk.meetjyou.terms.dto.PublishTermsRequest
import com.dogGetDrunk.meetjyou.terms.dto.TermsUploadPar
import com.dogGetDrunk.meetjyou.user.User
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

// Admin resend entry point lives here by the agreed API contract; it only delegates to the broadcaster.
@Suppress("TooManyFunctions")
@Service
class TermsService(
    private val termsRepository: TermsRepository,
    private val userTermsRepository: UserTermsRepository,
    private val termsContentUrlGenerator: TermsContentUrlGenerator,
    private val publisher: ApplicationEventPublisher,
    private val termsReconsentBroadcaster: TermsReconsentBroadcaster,
    transactionManager: PlatformTransactionManager,
) {
    private val log = LoggerFactory.getLogger(TermsService::class.java)
    private val writeTransaction = TransactionTemplate(transactionManager)

    @Transactional(readOnly = true)
    fun getAllActiveTerms(): List<GetTermsResponse> {
        log.info("Starting retrieval of active terms.")

        val now = Instant.now()
        val terms = termsRepository.findActiveTerms(TermsStatus.ACTIVE, now)

        log.info("Completed retrieval of active terms. count={}", terms.size)

        return terms.map(GetTermsResponse::of)
    }

    @Transactional(readOnly = true)
    fun getTermsContentUrl(termsUuidString: String): GetTermsContentUrlResponse {
        log.info("Starting retrieval of terms content url. termsUuid={}", termsUuidString)

        val termsUuid = parseUuid(termsUuidString)
        val terms = termsRepository.findByUuid(termsUuid)
            ?: throw TermsNotFoundException(termsUuidString)

        if (terms.status != TermsStatus.ACTIVE) {
            throw InactiveTermsAccessException(terms.uuid.toString())
        }

        val par = termsContentUrlGenerator.generateDownloadPar(terms.contentObjectKey)

        log.info(
            "Completed retrieval of terms content url. termsUuid={}, contentObjectKey={}",
            termsUuidString,
            terms.contentObjectKey,
        )

        return GetTermsContentUrlResponse(
            termsUuid = terms.uuid.toString(),
            downloadUrl = par.url,
            httpMethod = par.httpMethod,
            expiresAt = par.expiresAt,
        )
    }

    @Transactional(readOnly = true)
    fun validateRequiredTermsAgreement(agreedTermsUuids: List<UUID>): List<Terms> {
        log.info(
            "Starting validation of required terms agreement. agreedTermsCount={}",
            agreedTermsUuids.size,
        )

        val agreedTerms = termsRepository.findAllByUuidIn(agreedTermsUuids)

        if (agreedTerms.size != agreedTermsUuids.size) {
            throw InvalidTermsAgreementException(agreedTermsUuids.joinToString(","))
        }

        if (agreedTerms.any { it.status != TermsStatus.ACTIVE }) {
            throw InvalidTermsAgreementException(
                agreedTerms.joinToString(",") { it.uuid.toString() },
            )
        }

        val now = Instant.now()
        val requiredActiveTerms = termsRepository.findRequiredActiveTerms(TermsStatus.ACTIVE, now)
        val agreedTermsIdSet = agreedTerms.map { it.id }.toSet()

        val missingRequiredTerms = requiredActiveTerms.filter { it.id !in agreedTermsIdSet }
        if (missingRequiredTerms.isNotEmpty()) {
            val missingTermsValue = missingRequiredTerms.joinToString(",") { it.uuid.toString() }

            log.warn(
                "Required terms agreement validation failed. missingTerms={}",
                missingTermsValue,
            )

            throw MissingRequiredTermsAgreementException(missingTermsValue)
        }

        log.info("Completed validation of required terms agreement.")

        return agreedTerms
    }

    @Transactional
    fun saveUserTerms(
        user: User,
        agreedTerms: List<Terms>,
    ) {
        log.info(
            "Starting persistence of user terms agreement. userId={}, agreedTermsCount={}",
            user.id,
            agreedTerms.size,
        )

        val userTerms = agreedTerms.map { terms ->
            UserTerms(
                terms = terms,
                user = user,
            )
        }

        userTermsRepository.saveAll(userTerms)
        applyMarketingConsent(user, agreedTerms)

        log.info(
            "Completed persistence of user terms agreement. userId={}, savedCount={}",
            user.id,
            userTerms.size,
        )
    }

    @Transactional
    fun recordConsentChange(
        user: User,
        type: TermsType,
        agreed: Boolean,
    ) {
        val desiredAction = if (agreed) TermsAgreementAction.AGREED else TermsAgreementAction.WITHDRAWN
        val latest = userTermsRepository.findTopByUser_IdAndTerms_TypeOrderByIdDesc(user.id, type)
        if (latest?.action == desiredAction) {
            return
        }

        val terms = termsRepository.findByTypeAndStatus(type, TermsStatus.ACTIVE)
            ?: throw TermsNotFoundException(type.name)

        userTermsRepository.save(UserTerms(terms = terms, user = user, action = desiredAction))

        log.info(
            "Recorded terms agreement action change. userId={}, type={}, action={}",
            user.id,
            type,
            desiredAction,
        )
    }

    @Transactional(readOnly = true)
    fun createContentUploadPar(type: TermsType, version: String): TermsUploadPar {
        log.info("Creating terms content upload PAR. type={}, version={}", type, version)
        return termsContentUrlGenerator.generateUploadPar(type, version)
    }

    // No outer transaction on purpose: both OCI calls (read staged content, write the published copy)
    // run before any DB access, so neither a transaction nor an open-in-view connection is held during
    // them. The DB writes then run in one short transaction.
    fun publishTerms(request: PublishTermsRequest): GetTermsResponse {
        log.info("Starting terms publish. type={}, version={}", request.type, request.version)

        val publishedKey = termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
            ?: throw TermsContentVerificationException(TermsContentKeys.staging(request.type, request.version))

        val newTerms = writeTransaction.execute { recordPublishedTerms(request, publishedKey) }
            ?: throw IllegalStateException("Terms publish transaction returned no result")

        log.info("Completed terms publish. termsUuid={}, contentObjectKey={}", newTerms.uuid, publishedKey)

        return GetTermsResponse.of(newTerms)
    }

    // No outer transaction on purpose: the broadcaster runs REQUIRES_NEW, and an outer one
    // would hold a second connection for the whole broadcast.
    fun resendReconsentBroadcast(termsUuid: UUID): BroadcastResultResponse {
        val count = termsReconsentBroadcaster.resend(termsUuid)
        log.info("Terms reconsent broadcast resent. termsUuid={}, recipients={}", termsUuid, count)
        return BroadcastResultResponse.of(count)
    }

    // A concurrent publish of the same type that read the same previous state loses on
    // uk_terms_active_type (one ACTIVE row per type) and is answered 409 by UniqueConstraintConflicts.
    private fun recordPublishedTerms(request: PublishTermsRequest, publishedKey: String): Terms {
        if (termsRepository.existsByTypeAndVersion(request.type, request.version)) {
            throw DuplicateTermsVersionException("${request.type} ${request.version}")
        }

        // By status alone, never by effectiveAt: a pending future-dated ACTIVE row must be superseded
        // too, or it would stay ACTIVE beside the new row and trip uk_terms_active_type.
        val previousActiveTerms = termsRepository.findByTypeAndStatus(request.type, TermsStatus.ACTIVE)
        // Deactivate and flush before inserting: Hibernate flushes inserts before updates, so the new
        // ACTIVE row would otherwise meet the old one in uk_terms_active_type on every publish.
        previousActiveTerms?.let(::deactivate)

        val newTerms = termsRepository.save(buildTerms(request, publishedKey))
        previousActiveTerms?.let { publishReconsent(it, newTerms) }
        return newTerms
    }

    private fun buildTerms(request: PublishTermsRequest, publishedKey: String): Terms = Terms(
        type = request.type,
        version = request.version,
        displayText = request.displayText,
        required = request.required,
        contentObjectKey = publishedKey,
        contentHash = request.contentHash,
        // terms.effective_at has no fractional seconds and MySQL rounds them up, so truncate
        // to keep an immediate publish from being stored up to 0.5s in the future
        effectiveAt = request.effectiveAt ?: Instant.now().truncatedTo(ChronoUnit.SECONDS),
    )

    private fun deactivate(previousTerms: Terms) {
        previousTerms.status = TermsStatus.INACTIVE
        termsRepository.saveAndFlush(previousTerms)
    }

    private fun publishReconsent(previousTerms: Terms, newTerms: Terms) {
        publisher.publishEvent(
            TermsReconsentEvent(
                termsUuid = newTerms.uuid,
                termsType = newTerms.type,
                displayText = newTerms.displayText,
            ),
        )

        log.info(
            "Superseded previous terms and published reconsent event. previousTermsUuid={}, newTermsUuid={}",
            previousTerms.uuid,
            newTerms.uuid,
        )
    }

    private fun applyMarketingConsent(user: User, agreedTerms: List<Terms>) {
        val agreedTypes = agreedTerms.map { it.type }.toSet()
        user.marketingSnsConsented = TermsType.MARKETING_SNS_EVENTS in agreedTypes
        user.marketingEmailConsented = TermsType.MARKETING_EMAIL_EVENTS in agreedTypes
    }

    private fun parseUuid(uuidString: String): UUID {
        return try {
            UUID.fromString(uuidString)
        } catch (exception: IllegalArgumentException) {
            throw InvalidTermsUuidException(uuidString)
        }
    }
}
