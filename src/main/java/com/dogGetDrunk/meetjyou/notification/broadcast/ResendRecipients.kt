package com.dogGetDrunk.meetjyou.notification.broadcast

import com.dogGetDrunk.meetjyou.common.exception.business.notification.BroadcastAlreadySentException
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.user.User

// A resend reaches only those for whom every earlier row of the broadcast failed for good with nothing
// delivered: a row still waiting, sent or partly delivered would turn a second row into a duplicate push.
// Nothing queued at all means the first send failed as a whole, so everyone is a recipient.
internal fun NotificationOutboxRepository.resendRecipients(prefix: String, recipients: List<User>): List<User> {
    val rows = findAllByDedupKeyStartingWith(prefix)
    if (rows.isEmpty()) return recipients

    val unreachedKeys = rows.groupBy { it.dedupKey }
        .filterValues { sameKey -> sameKey.all { it.failedUndelivered() } }
        .keys
    val targets = recipients.filter { "$prefix${it.uuid}" in unreachedKeys }
    if (targets.isEmpty()) {
        throw BroadcastAlreadySentException(prefix)
    }
    return targets
}

private fun NotificationOutbox.failedUndelivered(): Boolean =
    status == DeliveryStatus.DEAD && deliveredTokenIds == null
