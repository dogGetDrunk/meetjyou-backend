package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Daily safety net for [DeletedImageCleanupListener]: deletes party and post images whose row no
 * longer exists. Catches what the immediate deletion missed (OCI failure, full queue, shutdown), files
 * left before it existed, and late uploads through a PAR issued before the row was deleted.
 *
 * Only names that round-trip through [ImageTarget] are considered, so a file of another shape is never
 * deleted. One existence query per listed page. Not transactional: the OCI calls must not hold a
 * connection. Single app instance, so no distributed lock (same as the withdrawn-user purge).
 */
@Component
class OrphanImageSweepScheduler(
    private val objectStorage: OracleObjectStorageService,
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val discordAlertService: DiscordAlertService,
) {
    private val log = LoggerFactory.getLogger(OrphanImageSweepScheduler::class.java)

    private val owners = listOf(
        SweepOwner(listOf(ImageTarget.PARTY_ORIGINAL, ImageTarget.PARTY_THUMBNAIL)) {
            partyRepository.findExistingUuids(it)
        },
        SweepOwner(listOf(ImageTarget.POST_ORIGINAL, ImageTarget.POST_THUMBNAIL)) {
            postRepository.findExistingUuids(it)
        },
    )

    @Scheduled(cron = DAILY_AT_0430, zone = ZONE)
    fun sweep() {
        val stats = SweepStats()
        val abortCause = sweepAll(stats)
        log.info(
            "Orphan image sweep finished. scanned={}, orphans={}, deleted={}, failed={}, skipped={}, aborted={}",
            stats.scanned,
            stats.orphans,
            stats.deleted,
            stats.failed.size,
            stats.skipped,
            abortCause != null,
        )
        if (stats.failed.isNotEmpty() || abortCause != null) alert(stats, abortCause)
    }

    // A listing or DB failure stops the run; deletions already made stay. The next run starts over.
    @Suppress("TooGenericExceptionCaught")
    private fun sweepAll(stats: SweepStats): Exception? =
        try {
            owners.forEach { sweepOwner(it, stats) }
            null
        } catch (e: Exception) {
            log.error("Orphan image sweep aborted", e)
            e
        }

    private fun sweepOwner(owner: SweepOwner, stats: SweepStats) {
        var start: String? = null
        do {
            val page = objectStorage.listObjectNames(owner.prefix, start)
            sweepPage(owner, page.names, stats)
            start = page.nextStart
        } while (start != null)
    }

    private fun sweepPage(owner: SweepOwner, names: List<String>, stats: SweepStats) {
        stats.scanned += names.size
        val parsed: Map<String, UUID> = names.mapNotNull { name -> owner.parse(name)?.let { name to it } }.toMap()
        stats.skipped += names.size - parsed.size
        if (parsed.isEmpty()) return
        val existing = owner.findExisting(parsed.values.toSet()).toSet()
        val orphanNames = parsed.filterValues { it !in existing }.keys
        stats.orphans += orphanNames.size
        orphanNames.forEach { name ->
            if (objectStorage.deleteObject(name)) stats.deleted++ else stats.failed += name
        }
    }

    private fun alert(stats: SweepStats, abortCause: Exception?) {
        val summary = buildString {
            append("Orphan image sweep: ${stats.failed.size} deletions failed")
            if (abortCause != null) append(", run aborted by ${abortCause::class.java.simpleName}")
        }
        discordAlertService.sendOperationalAlert(
            source = ALERT_SOURCE,
            exceptionClass = abortCause?.let { it::class.java.simpleName } ?: ALERT_DELETE_FAILED,
            summary = summary,
            detail = stats.failed.take(MAX_ALERT_NAMES).joinToString(", "),
        )
    }

    /** Images of one row type: a name is accepted only if one of [targets] builds it back exactly. */
    private class SweepOwner(
        private val targets: List<ImageTarget>,
        val findExisting: (Collection<UUID>) -> List<UUID>,
    ) {
        val prefix: String = targets.first().toObjectName(PREFIX_PROBE).substringBefore(PREFIX_PROBE.toString())

        fun parse(name: String): UUID? {
            if (!name.startsWith(prefix)) return null
            val uuid = runCatching { UUID.fromString(name.removePrefix(prefix).substringBeforeLast('-')) }
                .getOrNull() ?: return null
            return uuid.takeIf { candidate -> targets.any { it.toObjectName(candidate) == name } }
        }
    }

    private class SweepStats {
        var scanned = 0
        var orphans = 0
        var deleted = 0
        var skipped = 0
        val failed = mutableListOf<String>()
    }

    private companion object {
        const val DAILY_AT_0430 = "0 30 4 * * *"
        const val ZONE = "Asia/Seoul"
        const val ALERT_SOURCE = "OrphanImageSweepScheduler"
        const val ALERT_DELETE_FAILED = "OrphanImageDeletionFailed"
        const val MAX_ALERT_NAMES = 20
        val PREFIX_PROBE: UUID = UUID(0L, 0L)
    }
}
