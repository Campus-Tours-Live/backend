# Booking notifications by email (design)

**Ticket:** CTL-145 (spike). **Status:** draft for team review. No code until the
[open decisions](#open-decisions) marked "blocks" are settled. Code facts were checked on `develop`
at `1343b1a` (2026-12-01).

## Problem

The system sends no notifications. A guide has 90 minutes to answer a booking request but is never
told about it, so a request can expire without the guide seeing it. Participants aren't told what
happened to their request either.

## Recommendation

1. **Transactional outbox.** Save an event to the existing `outbox_events` table in the same
   transaction as the booking, reschedule or review change.
2. **In-process dispatcher.** A scheduled job claims events, sends the emails outside any database
   transaction and retries failures. It runs on its own thread. No message broker.
3. **SMTP through an `EmailSender` interface.** This keeps the provider a configuration choice. Use
   Mailpit (a local mail catcher) for development.
4. **Ship "booking requested" first.** It fixes the biggest gap: guides not knowing about requests.

## What exists today

| Area | Finding |
|---|---|
| `outbox_events` | Unused. Has `status`, `attempt_count`, `available_at` and an index on pending rows. Nothing prevents duplicate events, and there's nowhere to store an error. |
| `notifications` | Unused. One row per user and channel (EMAIL, SMS, IN_APP), with a title, body and read time. No retry fields. |
| Booking changes | `BookingService.recordTransition` and `BookingExpiryService` add a `booking_status_history` row in the same transaction as each change. |
| Reschedules and reviews | They don't write to `booking_status_history`. |
| Scheduled jobs | Four jobs share Spring Boot's default scheduler, which has **one thread**: booking expiry (`BookingExpiryService`, a minute after each run ends), reschedule proposal expiry (`RescheduleExpiryJob`, CTL-52, every 15 minutes), the availability horizon (`OccurrenceHorizonJob`, daily at 03:00 UTC) and the idempotency-key cleanup (`IdempotencyFilter`, hourly). |
| Recipients | `users.email` can be null. `email_verified` is set only when the account is created. The seed data uses `@seed.campustours.local` addresses, which can't receive mail. |
| Mail | No mail library, configuration or public app URL setting. |

`AuditWriter` says it must never become an outbox, so this needs its own class. CTL-145 also mentions
design §22. It isn't in this repo, so **someone with the design document needs to compare this
proposal with it**.

## Events

Each event goes to one recipient. It's created only when something actually changes, not when a
repeated request returns the existing result.

| Event | Created when | Recipient | Status |
|---|---|---|---|
| `booking.requested` | `PARTICIPANT_CREATED` or `CART_CHECKOUT`, and the booking is waiting for the guide | Guide | MVP, first |
| `booking.accepted` | `GUIDE_ACCEPTED` | Participant | MVP |
| `booking.declined` | `GUIDE_DECLINED` | Participant | MVP |
| `booking.expired` | `GUIDE_RESPONSE_EXPIRED` | Participant | MVP, after decision 3 |
| `booking.cancelled_by_participant` | `PARTICIPANT_CANCELLED`, if the booking was waiting for the guide or confirmed | Guide | MVP |
| `booking.cancelled_by_guide` | `GUIDE_CANCELLED` | Participant | MVP |
| `reschedule.proposed` | `RescheduleService` saves a new proposal | The other person | MVP |
| `reschedule.accepted`, `reschedule.declined` | CTL-51 | The person who proposed it | After CTL-51 |
| `review.received` | A review is first published (#66) | Guide | Last |

- **Cart checkout:** one email per booking. Combining several requests for the same guide can come later.
- **Not included:** cart changes, completed tours, no-shows, reminders, expired reschedules (CTL-52),
  SMS and in-app notifications.
- **If automatic acceptance starts (CTL-34):** those bookings skip `booking.requested`. The team then
  needs to choose the confirmation emails.

## How it works

### 1. Save the event

`NotificationOutbox.add(...)` uses the caller's transaction (`Propagation.MANDATORY`), so the change
and its event are either both saved or both rolled back. It makes no network calls.

- **Payload:** IDs only (the recipient and the booking, proposal or review). Don't store email
  addresses, names, message text or private feedback.
- **No duplicate events:** a unique `dedupe_key` of `<event_type>:<booking, proposal or review id>`,
  inserted with `ON CONFLICT (dedupe_key) DO NOTHING`. This works because each event happens at most
  once for its booking, proposal or review. Check that again before adding an event that can repeat.

### 2. Claim, send, record the result

1. **Claim (short transaction):** select a small batch of due `PENDING` rows with
   `FOR UPDATE SKIP LOCKED`. Add one to `attempt_count` and move `available_at` to the end of a lease,
   for example 5 minutes. Commit.
2. **Check and send (no transaction during the send):** load the current data, run the checks below,
   then build and send the email. Each batch must finish well within the lease, even if every send
   times out. Starting with **one event per claim** makes this easy.
3. **Record (short transaction):** update the row only if it's still `PENDING` and `attempt_count`
   matches the claim. This stops a slow worker from overwriting a newer attempt.

| Result | What to save |
|---|---|
| Sent | `PUBLISHED` and `published_at`. This means the mail server accepted it, not that it was delivered. |
| No longer needed | `SKIPPED` and a reason code |
| Temporary failure | Stay `PENDING`; retry after about 1, 5, 15 and 60 minutes |
| Permanent failure, or the fifth attempt fails | `FAILED` and a safe error code |

If a worker stops after claiming an event, the event becomes due again when its lease ends. Claims
must also mark events that have used all five attempts as `FAILED`, so crashes can't cause endless
retries.

**Duplicates are still possible.** If the app stops after the mail server accepts an email but before
the result is saved, the email is sent again. Reuse the event ID as the `Message-ID` for tracing, but
don't rely on it to prevent duplicates. A provider's idempotency key can help within its time limit.
Emails must be safe to receive twice, and links must **only open a page, never change anything**.
Emails can also arrive out of order, so each one must make sense on its own.

### 3. Checks before sending

- **Recipient:** skip if the account isn't `ACTIVE`, `deleted_at` is set, the email is missing or the
  address ends in `@seed.campustours.local`.
- **Unverified email:** skip for the MVP. `email_verified` isn't updated after the account is created,
  so check how many accounts are unverified before launch. They may need a way to update it.
- **Still relevant:** send `booking.requested` only while the booking is waiting for the guide and the
  deadline hasn't passed. Send `reschedule.proposed` only while the proposal is pending, not expired,
  and its booking is still confirmed.
- **Too old:** skip events more than 24 hours old (configurable). This also prevents a flood of old
  emails when sending is turned on or comes back after an outage.

### Why not the alternatives?

| Option | Why not |
|---|---|
| Send inside the booking transaction | A slow mail server holds database locks, and a rollback can't unsend an email. |
| `@TransactionalEventListener(AFTER_COMMIT)` alone | A crash after the commit loses the email, with no record to retry. |
| Read `booking_status_history` | It doesn't cover reschedules or reviews, and would tie email delivery to the history format. |
| Use `notifications` as the queue | It would need retry fields, and it stores message text. Keep it for a future in-app inbox. |
| Message broker | More infrastructure than this needs. The outbox leaves room to add one later. |

## Running it safely

- **Use a separate scheduler thread.** On the shared thread, a slow mail server would delay booking
  expiry. Adding a custom scheduler can turn off Spring Boot's default one, so **test that existing
  jobs still run on their own scheduler**: all four listed in [What exists today](#what-exists-today).
  Poll about every 15 seconds.
- **Set all three SMTP timeouts:** `mail.smtp.connectiontimeout`, `mail.smtp.timeout` and
  `mail.smtp.writetimeout`. [Spring warns that some defaults are infinite][spring-mail].
- **Require TLS and verify the mail server.** Outside local development, never send over plain SMTP.
  Use STARTTLS on port 587 with `mail.smtp.starttls.enable=true` and `mail.smtp.starttls.required=true`,
  so the connection fails instead of falling back to plain text, or TLS from the start on port 465
  with `mail.smtp.ssl.enable=true`. Set `mail.smtp.ssl.checkserveridentity=true` so the certificate
  must match the host name, and never set `mail.smtp.ssl.trust` to `*`. In Spring Boot these go under
  `spring.mail.properties.`. If sending is on and TLS isn't required for a host other than
  `localhost`/`127.0.0.1`, the app should fail at startup. Only the local Mailpit uses plain SMTP.
- **Set `management.health.mail.enabled=false`.** It's on by default, so a mail outage could make
  `/actuator/health` report the whole app as down. Monitor email separately.
- **Keep sending off by default.** Use `notifications.email.enabled=false` until an environment is set
  up. Events are still saved while it's off. If sending is on but a required setting is missing, the
  app should fail at startup.
- **Use an allowlist outside production**, so test environments can't email real users.
- **Monitor** the oldest due event, failed events and retries. Log event IDs and safe error codes, not
  addresses, email content or raw provider responses.
- **Delete old events.** Suggested: sent and skipped after 30 days, failed after 90. Deleting an event
  also deletes its duplicate protection, so old changes must never be replayed.

## Email content and privacy

- Use English plain text for the MVP. Show times in the recipient's `users.timezone`, **with the time
  zone name**. New accounts default to Pacific time, so it may not be the user's actual time zone.
- Include only what's needed: the event, tour, time and a link. Users must sign in to see more.
- Leave out cancellation and reschedule reasons, review text and private feedback. Users write these,
  so they could contain spam or phishing links. Tour titles and names are also written by users:
  limit their length and remove line breaks and other control characters. Escape them if HTML is added.
- Build links from a configured public app URL, never from request headers. Don't include tokens.
- Use one fixed sender address, and decide whether replies go to a monitored inbox.
- **Preferences:** none for booking and reschedule emails in the MVP. Before launch, the team should
  confirm the unsubscribe rules for each email type, especially `review.received`.

## Provider

Because the code uses SMTP, the provider doesn't block most of the work. **Choose one based on where
production runs, who can manage the domain's DNS, and the expected number of emails.** This repo
doesn't show where production runs. Prices and limits change, so check them before signing up.

| Option | Benefits | Check first |
|---|---|---|
| **Amazon SES** | SMTP, pay per use. A good fit if production is on AWS. | [New accounts start in a sandbox][ses-sandbox], separately in each region, so request production access early. [Pricing plans changed in July 2026][ses-plans]. |
| **Resend** | Simple setup. [SMTP][resend-smtp] with a `Resend-Idempotency-Key` header; [keys last 24 hours][resend-keys]. | Current limits and cost. Its docs say it has no SMTP server logs for debugging. |
| **SendGrid** | Named in the ticket. | [Current plans and trial terms][sendgrid]. Third-party sources say its permanent free plan has ended. |

**Suggested default:** SES if production runs on AWS; otherwise, try Resend first. Both need a verified
sending domain. Set up SPF, DKIM and DMARC before launch. Processing bounces and complaints
automatically isn't part of the MVP, so **someone must check them in the provider's dashboard**, and
the provider should block repeat sends to bad addresses.

**Secrets:** provide the SMTP username and password through environment variables or the production
secret store. Never commit or log them. `.env.example` should contain only blank or local values.
Use separate credentials for each environment, with only the access needed to send email.

**Local development:** add Mailpit to `docker-compose.yml`, available only on `127.0.0.1` (SMTP on 1025
and its web page on 8025). Pin its version. No account or real email is needed.

## Database change

One migration for `outbox_events`:

- Add `dedupe_key text NOT NULL` with a unique constraint. Current code doesn't write to this table,
  but **check that it's empty in every shared environment first**. If it isn't, fill in the existing
  rows before adding `NOT NULL`.
- Add `last_error_code text` for skip reasons and safe error codes, not raw provider responses.
- Limit `status` to `PENDING`, `PUBLISHED`, `SKIPPED` and `FAILED`.

The existing pending index supports claims. **Choose the version number just before merging:** #86
uses V7, and CTL-148 will also need a migration. Check `SavedToursMigrationUpgradeTest` too, because
in the reviewed version of #86 (`e826ec3`), adding V8 makes that test fail.

## Tests

- **Saving events (real Postgres):** a rollback removes both the change and its event. Repeated
  requests create one event. When accept and expire race, only the change that wins creates an event.
- **Dispatcher (real Postgres, fake sender, fixed clock):** two workers never claim the same event at
  the same time. Also test expired leases, late results from slow workers, retries, the attempt limit
  after crashes and a crash just after sending. Check that no database transaction is open during a send.
- **Checks before sending:** outdated requests, old events, deleted or suspended accounts, missing or
  unverified emails and seed addresses are skipped.
- **Content:** time zones and daylight saving time, line breaks in titles, and no private feedback.
- **App:** email is off by default. A blocked email send doesn't delay booking expiry, and a mail
  outage doesn't change the app's health status. The app refuses to start if sending is on without
  required TLS for a non-local mail server. Test SMTP against a local mail server in CI, never a
  real provider.

## Open decisions

| # | Decision | Suggestion | Needed for |
|---|---|---|---|
| 1 | Are the outbox approach, possible duplicates and dispatcher OK, and do they match design §22? | Yes, after someone checks §22 | **Blocks all code** |
| 2 | Are the event list and recipients right? | Use the table above | **Blocks ticket C** |
| 3 | Should unanswered requests expire (as on `develop`) or be approved automatically (CTL-46)? | Decide before writing this email | Blocks only `booking.expired` |
| 4 | Which provider and sending domain, and who manages DNS, credentials and bounces? | See [Provider](#provider) | Blocks production launch |
| 5 | Are the 24-hour limit, five attempts and deletion times OK? | Start with these values | **Blocks ticket B** |
| 6 | What are the unsubscribe and preference rules, and what about unverified addresses? | Skip unverified addresses; confirm the rest | Blocks production launch |

With a 90-minute response window, the 60-minute retry is often too late for `booking.requested`. The
relevance check skips it after the deadline. An earlier final retry is an option under decision 5.

## Proposed tickets

These are drafts. Create them after the review.

| | Ticket | Scope | Depends on |
|---|---|---|---|
| A | `[API]` Notification outbox | Migration, `NotificationOutbox`, duplicate and rollback tests. Doesn't create any booking events yet. | 1 |
| B | `[API]` Email dispatcher | Claims, retries, checks, cleanup, separate scheduler, SMTP sender with required TLS, configuration, Mailpit and basic monitoring. Off by default. | A, 5 |
| C | `[API]` Booking emails | `booking.requested` first, then the other booking events. `booking.expired` waits for decision 3. | B, 2 |
| D | `[API]` Reschedule emails | `reschedule.proposed`, then accepted and declined after CTL-51. | B, 2; CTL-51 for the last two |
| E | `[API]` Review email | `review.received`, with no review text or private feedback. | B, 2, 6 |
| F | `[Ops]` Production email | Provider account, domain, SPF/DKIM/DMARC, secrets, alerts, someone to handle bounces, and a test send. | 4, 6 |

**Rollout:** A → B → `booking.requested` from C. Test it with Mailpit, then with an allowlist in a
shared environment. Turn it on in production after F. Add the other emails after that. To stop
sending, set `notifications.email.enabled=false` and restart or redeploy. Emails already being sent may
still go out.

[spring-mail]: https://docs.spring.io/spring-boot/reference/io/email.html
[ses-sandbox]: https://docs.aws.amazon.com/console/ses/sandbox
[ses-plans]: https://aws.amazon.com/about-aws/whats-new/2026/07/amazon-ses-pricing-plans/
[resend-smtp]: https://www.resend.com/docs/send-with-smtp.md
[resend-keys]: https://resend.com/docs/dashboard/emails/idempotency-keys
[sendgrid]: https://www.twilio.com/en-us/products/email-api/pricing
