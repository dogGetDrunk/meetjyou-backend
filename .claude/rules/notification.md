---
description: Notification rules (outbox, notice and terms broadcasts, @Scheduled jobs) — loaded only when working in notification/, notice/, terms/ or a scheduler
paths:
  - "**/notification/**"
  - "**/notice/**"
  - "**/terms/**"
  - "**/config/ScheduleConfig.kt"
  - "**/*Scheduler.kt"
---

# Notification Module

Outbox pattern:
1. Business code publishes `NotificationEvent` (or `NoticeBroadcastEvent` / `TermsReconsentEvent`)
2. `*EventHandler` (`@TransactionalEventListener(AFTER_COMMIT)` + `REQUIRES_NEW`) writes a `notification_outbox` row — preference check + `dedupKey` dedup
3. `NotificationDispatcher` (`@Scheduled`) claims rows and sends via FCM

- **Never dispatch push notifications synchronously** inside a business transaction
- Publisher must run inside a transaction — AFTER_COMMIT listeners silently drop events otherwise (ADR-0002)
- Outbox row: `type`, `data_json`, `dedup_key`, `status` (`PENDING → SENDING → SENT`; transient failure → back to `PENDING` with backoff on `available_at`; retries exhausted, every device permanently refused or past validity → `DEAD`; no active token → `SENT`; an expired chat row → `FAILED`), `attempts`, `delivered_token_ids`
- **`available_at` has two meanings:** retry time for `PENDING`, lease expiry for `SENDING`. The claim query picks both once it has passed, so a row stranded by a crash mid-send is reclaimed after the lease (10 min) — there is no separate reaper
- The claim sets the lease with the DB clock (`NOW()`) and counts the attempt up front; a row reclaimed at the attempt limit goes `DEAD` without sending (poison guard)
- Delivery is tracked per token in `delivered_token_ids` (push_token ids): a retry skips tokens that already got it. A permanent failure on one token is left out of the row verdict; only `UNREGISTERED` deactivates the token (`INVALID_ARGUMENT` may be a payload problem)
- Delivery is at-least-once: a crash mid-send can duplicate that row's pushes
- **Accepted risk:** the outbox row is written after the originating tx commits, so a crash in that window loses the push. In-app views cover most types — rationale and revisit conditions in ADR-0002 (2026-10-11 update)
- Firebase config in `src/main/resources/firebase/` (ignored by Claude)

## Push service outage and validity
- Consecutive rows that got no answer from the service (`OutageSignal.UNAVAILABLE`) stop sending: a full run inside one batch, or a few rows over a minute. While stopped, one row per minute is tried, nothing loses an attempt and one operational alert went out at the start. This is the only exception to counting the attempt at claim time
- A device rejection is an answer. A broken APNs or web push credential (`THIRD_PARTY_AUTH_ERROR`) neither counts nor resets, and neither does a content-read or result-write error
- The outage state lives in the dispatcher instance: a restart forgets it, and a second instance would keep its own
- Validity from `created_at`: chat one hour, terms re-consent none, everything else a day. An expired row is never sent; one that reached any device closes as `SENT`
- Each batch that ends rows as `DEAD` sends one alert with their count
- Numbers are `notification.push.*` (`PushDeliveryProperties`), with defaults in code
- A user keeps at most 10 active tokens. Registration locks the user row before any other read, or concurrent registrations would not see each other

## Notice and terms broadcasts
- One broadcast = one `REQUIRES_NEW` transaction (`NoticeBroadcaster`, `TermsReconsentBroadcaster`): every recipient gets an outbox row or nobody does. A failure sends an operational Discord alert that names the admin resend route; since nothing was queued, resending the whole broadcast is a complete recovery. The automatic path refuses a broadcast that already has rows. The admin resend queues only recipients whose earlier rows all ended `DEAD` with nothing delivered, and refuses when there is none; old rows stay as the dedup evidence
- Rejected: a transaction per chunk of recipients. A failure midway leaves some users queued and some not, so recovery has to find and send only the missing ones
- The resend methods in `NoticeService` and `TermsService` have no transaction of their own: an outer one would hold a second connection for the whole broadcast

## Scheduled jobs
- `@Scheduled` methods run on their own scheduler (`ScheduleConfig.scheduledTaskScheduler`), never on the WebSocket broker's. Boot creates no scheduler of its own here because the broker's already exists, so without this bean the jobs would silently share the broker's threads and skip `ScheduledTaskErrorHandler`
- FCM calls carry explicit timeouts (`FirebaseConfig`). The SDK default waits forever, so one hung call would keep a scheduler thread from every other job. A new outside call in a scheduled job needs a timeout too
