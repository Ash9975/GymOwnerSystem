# Step 8a — Multi-gym tenancy audit

Read-only audit of how far the codebase is from running two gyms side by
side. No code, schema or data was changed; the findings below were the
basis for Step 8b-1.

**Legend:** ✅ scoped correctly · ⚠️ works today, breaks with gyms>1 · 🛑
blocks multi-gym · ❌ cross-gym leak/write

## Main table

| # | Area | Current behaviour | Scoped to gym/owner? | Fix needed (for 8b) |
|---|------|-------------------|----------------------|---------------------|
| **1a** | Schema: `owners` | V4 `uq_owners_single_row ON owners((1))` enforces exactly one owner; `UNIQUE(email)` and `UNIQUE(phone_number)` are global | 🛑 single-row index blocks owner #2 entirely; global phone unique also blocks two owners sharing a phone (WhatsApp identity depends on it) | Drop index (V10). Decide: keep global email/phone uniques as login/WhatsApp identity (document), or scope them |
| **1b** | Schema: `gyms` | `UNIQUE(name)` global | ⚠️ two branches can't share a name ("Gold's Gym") | Drop in V10 (cosmetic) |
| **1c** | Schema: `members` | `UNIQUE(phone_number, gym_id)` — already correct per-gym | ✅ (but `gym_id` nullable → Postgres NULLs escape the unique) | `SET NOT NULL` after backfill (V11) |
| **1d** | Schema: `membership_plans`, `memberships`, `payments`, `owners` | have `gym_id` but nullable | ⚠️ rows can exist outside any gym | NOT NULL + backfill to existing gym (V11) |
| **1e** | Schema: `public_registration_requests` | `gym_id` added in V3, nullable; `resolveGym` accepts unknown/null ids | ⚠️ null-gym rows are permanently unapprovable (`activateRegistration` throws on `gym==null`) dead rows; member row created with `gym=null` is invisible to every scoped query | NOT NULL; reject null/unknown gym at submit (V11 + code) |
| **1f** | Schema: `gym_settings` | **no unique on `(gym_id, setting_key)`**; repo comment admits it; `insertIgnore`'s `ON CONFLICT DO NOTHING` is a no-op without a constraint, so a race stacks duplicate rows and `read` returns an arbitrary one | ⚠️ wrong-credential read possible under concurrency | Dedupe + unique index (V12) |
| **1g** | Schema: no `gym_id` column at all | `reminders`, `whatsapp_message_logs`, `audit_logs`, `webhook_events`, `whatsapp_authorized_numbers` | ⚠️ derivable via `member_id` for member-addressed rows; **not** derivable for bare sends (owner-command replies, payment-reminder scheduler path) and audit rows | Add `gym_id` (nullable-for-history) to `reminders`, `whatsapp_message_logs`, `audit_logs` (V13); drop dead `webhook_events` + `whatsapp_authorized_numbers` (V14) |
| **1h** | Schema: indexes | Payment/member sweeps have only non-gym indexes (`idx_reminders_status`, etc.) | ⚠️ perf only | Optional composite indexes `(gym_id, …)` (V15) |
| **2a** | Repos/services: controllers | **Every** authenticated controller passes `userDetails.getGymId()` (29 call sites grepped); `UserDetailsImpl.gymId` comes from the owner row at token-auth time; owner with `gym_id=null` gets empty results, never another gym's rows | ✅ | none |
| **2b** | Repos/services: row-level guards | `MemberService.get/update/delete`, `PaymentService.get/update/delete/create`, `MembershipPlanService.get/update/delete`, `MembershipRenewalService.renew`, `QRRegistrationService.activateRegistration` all load-by-id **then** compare `row.gym == caller gym` | ✅ blocks cross-gym read/write (throws `SecurityException`) | Map `SecurityException` → 403/404 (today: **no handler → generic 500**, `GlobalExceptionHandler` lacks it) — cosmetic, not a leak |
| **2c** | Repos/services: plan attach | `MemberService.createMember` L39 and `updateMember` L119 load `planRepository.findById(planId)` with **no gym check** — owner A can attach gym B's plan (reads B's name/price, writes `membership.plan_id` cross-gym) | ❌ cross-gym read + wrong money | Verify `plan.gym == gymId` in both |
| **2d** | Repos/services: approval plan | `QRRegistrationService.activateRegistration` L358 re-loads plan by id with no gym check (only guarded indirectly by the submit-time check, which itself is skipped when `plan.gym==null`) | ⚠️ | Verify plan belongs to `registration.gym` |
| **2e** | Repos/services: dashboard/reports | `DashboardService` (all tiles + recent payments), `ExpiringMembersController`, `WhatsAppCommandService.report/dueToday/paid` all take caller `gymId` | ✅ | none (note: monthly revenue uses `YearMonth.now()` server-zone while "today" uses IST — inconsistent; `gyms.timezone` unused) |
| **2f** | Repos/services: audit log | Write-only: `AuditLogService.record` has no `gym_id`; `AuditLogRepository.findTop50ByOrderByTimestampDesc` / `findByEntityTypeAndEntityId` have **no callers** — no endpoint exposes audit rows to any owner | ✅ no leak today (nothing reads it) | Add `gym_id` on write + scope any future read (V13) |
| **2g** | Repos/services: unscoped queries with callers | `findExpiringSoonAllGyms`, `ReminderRepository.findDueReminders`, `PaymentRepository.findByTransactionId/findByRegistrationId/findByRazorpayOrderId`, `memberRepository.findByPaymentToken/findByRazorpayOrderId`, `ownerRepository.findAll` (WhatsApp phone lookup) | ✅ by design (scheduler/webhook/possession flows; each resolves gym from the row afterwards) | none — keep, they are the system-level paths |
| **2h** | Repos/services: dead unscoped queries (no caller in main sources) | `WhatsAppMessageLogRepository.findByRecipientPhone/findByStatus/findByMessageType`, entire `WhatsAppAuthorizedNumberRepository`, `AuditLogRepository.findTop50…`, `ReminderRepository.findByStatus/findByScheduledTimeBetween`, `MembershipRepository.findByMemberId/findByStatusAndExpiryDate*`, `PublicRegistrationRequestRepository.findByQrCodeToken/findByPhoneNumber`, `PaymentRepository.findByMemberId/countByGymIdAndPaymentStatus`, `OwnerRepository.findByPhoneNumber/existsByEmail`, `MemberService.activateRegistration(id)` (no gym check!) | ⚠️ no leak *today* — one future `save()` call turns any of them into an IDOR | Delete, or scope, before 8b ships |
| **3a** | Public: QR → gym identity | QR encodes `publicBaseUrl + "/register?gym=<uuid>"` (`getRegistrationUrl` L320); frontend reads `?gym=` and posts it back as `gymId`; **no signature** — gym id is client-controlled | ⚠️ UUIDs are unguessable in practice, but anyone who learns a gym's UUID can POST join requests into its pending queue (spam), and `resolveGym(null)` yields null-gym dead rows | Sign the URL (HMAC'd gym token) or accept the UUID risk explicitly; reject null gym |
| **3b** | Public: plan-vs-gym check | `createRegistrationRequest` L84 rejects a plan from another gym — **unless** `plan.gym == null \|\| gym == null` (check skipped) | ⚠️ edge case only | Check unconditionally (`plan.gym` must equal resolved gym) |
| **3c** | Public: renewal-prompt PII | Submitting any phone number on a gym's public register page returns `RENEWAL_REQUIRED` with that member's **full name, expiry date, plan and amount due** (`renewalPrompt` L177) — the controller comment claims the opposite ("never leaks whether the phone exists") | ❌ member-PII disclosure to strangers (same gym; no OTP proves number possession) | Strip name/expiry from the anonymous response, or OTP the number before revealing |
| **3d** | Public: `/api/public/plans?gymId=` and `/razorpay/status?gymId=` | Client-supplied gym id, returns only that gym's active plans / configured flag | ✅ (public by design; plans are the poster) | none |
| **3e** | Public: join order/verify | `registrationId` (UUID) → that registration only; **amount computed server-side from the plan** (L68); order created with *that gym's* Razorpay keys; signature verified with *that gym's* webhook/key secret (`verifyPaymentSignature(gymId,…)`); order id bound to the registration | ✅ gym A's flow can't price, sign or record against gym B | none |
| **3f** | Public: `/api/public/pay/{token}` | Token = 24 random bytes (V7 partial unique index); resolves to **exactly one member**; details expose first name + masked phone + own gym name/plan/amount; order uses own gym's keys; amount from own plan; signature verified with own gym's secret; unknown token = 404 | ✅ possession-of-token is the auth model; no path from A's token to B's member | none |
| **3g** | Webhook: Razorpay | Order → member/registration → **gym** → that gym's webhook secret (`gymIdForOrder` L246); unknown order falls back to env secret (refuses if unset); payment id idempotency global via V8 unique index (correct — Razorpay ids are global) | ✅ | none (see 6 for env-fallback caveat) |
| **4a** | WhatsApp: owner identification | `resolveOwner` iterates `owners.findAll()` matching `phone_number` (globally unique → at most one match); env `OWNER_WHATSAPP_NUMBER` fallback **only when `owners.size()==1`** (L278) | ✅ today; ⚠️ global phone unique is load-bearing — if it's ever dropped, first-match wins and owner A could command gym B's data | Keep the unique through 8b (or key auth on `whatsapp_authorized_numbers` with `owner_id`, currently dead) |
| **4b** | WhatsApp: stranger silence | Unknown sender → `log.warn` + return, no reply, nothing logged against a member | ✅ with multiple owners (loop covers all owners) | none |
| **4c** | WhatsApp: message content | Welcome/expiry/receipt compose gym name from `member.getGym().getName()`, plan from `member.getPlan()`, amount from the member's own row | ✅ correct gym always | none |
| **4d** | WhatsApp: **owner expiry alerts** | Recipient = env `app.owner.whatsapp-number` **first**, else `member.gym.phoneNumber` (`WhatsAppService` L153) | ❌ when env is set (it is, in production): gym B's member name/phone/expiry/amount is sent to the *single* configured number — gym A's owner | Resolve per member's gym/owner; env only as last-resort default for the single-gym case |
| **4e** | WhatsApp: provider/credentials | `providerFactory.resolve(member.gym.id)` per gym; creds in `gym_settings` (plaintext), falling back to shared env Meta/Twilio creds; `gymId==null` path uses global env provider | ⚠️ per-gym works; env fallback = one gym's traffic can go out on another gym's account | See 6 |
| **4f** | WhatsApp: test endpoint | Recipient = signed-in owner's own phone; driver = own gym's settings | ✅ | none |
| **5a** | Scheduler: sweep scope | `ExpiryAlertService.runSweep` uses `findExpiringSoonAllGyms` deliberately (comment L123); `ReminderScheduler` uses global `findDueReminders` | ✅ runs across all gyms by design | none |
| **5b** | Scheduler: failure isolation | Per-member `try/catch` in the sweep (L83/96); per-reminder `try/catch` → `FAILED` status (L38) | ✅ one gym's provider failure never blocks another gym | none — but `runSweep` is one big `@Transactional`: a DB error *outside* the catches rolls back dedup markers for messages already sent → re-send next hour |
| **5c** | Scheduler: idempotency | Keyed on `(member, expiry date, offset)` marker in `whatsapp_message_logs.metadata` — i.e. per member+date ✓, but it is an application check, **not a DB unique constraint**, and the scheduler assumes a single instance (no lock) | ✅ single-instance; ⚠️ two replicas = double messages | Optional unique index on the marker; document single-scheduler assumption |
| **5d** | Scheduler: timezone | `LocalDate.now()`/`LocalDateTime.now()` in server zone; `gyms.timezone` column exists but is never read | ⚠️ wrong "day" for gyms not in the server's zone (compounds the Step 6.1 IST fix) | Use `gym.timezone` per member's gym (or deployment zone) |
| **6a** | Credentials: Razorpay | Per gym: `razorpay_key_id/key_secret/webhook_secret` in `gym_settings`, **plaintext TEXT**; masked on read (never echoed full); fallback to global `app.razorpay.*` env | ⚠️ per-gym rows scoped correctly, but an unconfigured gym silently inherits the deployment-wide Razorpay account (money + webhook secret shared across gyms); plaintext at rest | Require per-gym keys when >1 gym exists (fail closed); consider encryption at rest |
| **6b** | Credentials: WhatsApp | Per gym: `whatsapp_meta_access_token`, Twilio sid/token in `gym_settings`, plaintext; fallback to global env; **webhook `app.whatsapp.app-secret` + verify token are global env only** (one Meta app per deployment) | ⚠️ same shared-account fallback; webhook secret necessarily global per Meta app — fine if one Meta app, wrong if each gym brings its own | Same fail-closed rule; document one-Meta-app-per-deployment |
| **6c** | Credentials: JWT | `JWT_SECRET` global | ✅ correct (signing key is deployment-level) | none |
| **7a** | Onboarding: new gym owner | **Does not exist.** `OwnerInitializer` runs only when `owners` is empty (env `OWNER_EMAIL/PASSWORD` one-shot); no signup/invite endpoint anywhere (`anyRequest().authenticated()`); even a manual insert fails on V4 | 🛑 no path to owner #2 | After V10: define invite/admin-created-owner flow (feature decision for 8b) |
| **7b** | Auth: email/PIN | `owners.email` globally unique (one account per email — same person can't own two gyms with one login); password login per-owner; Step 6.1 PIN login verifies against the emailed owner only, per-owner lockout, `auth_method=pin` scoping | ✅ confirmed multi-gym-ready | Decide whether one email may own several gyms (keep unique = one gym per login) |
| **7c** | Auth: JWT → tenant | `gymId` taken from the owner row on every authenticated request (not from the token payload, not from the client) | ✅ client can't claim another gym | none |

---

## Proposed Flyway migrations (V10+, in order)

| Ver | Migration | Rationale |
|-----|-----------|-----------|
| **V10** | `DROP INDEX uq_owners_single_row;` + `DROP INDEX gyms_name_key;` | Removes the single-owner blocker and global gym-name unique (both safe: no data depends on them) |
| **V11** | Backfill `gym_id` on `owners`, `membership_plans`, `memberships`, `payments`, `public_registration_requests`, `gym_settings`, `members` where NULL → the deployment's existing gym; then `SET NOT NULL` on all seven; reject-null at the app layer | Kills the "row outside any gym" class (incl. null-gym dead registrations and NULL-escaping member uniqueness) |
| **V12** | Dedupe `gym_settings` (keep newest per `(gym_id, setting_key)`), then `CREATE UNIQUE INDEX uq_gym_settings_key ON gym_settings (gym_id, setting_key);` | Makes the existing upsert logic actually conflict-safe; prevents a gym reading a stale duplicate credential row |
| **V13** | `ALTER TABLE reminders ADD COLUMN gym_id UUID REFERENCES gyms(id)` (backfill via `members.gym_id`); same for `whatsapp_message_logs` (backfill via member; bare-send rows stay NULL until app writes it); `audit_logs ADD COLUMN gym_id` (history stays NULL; app writes it from 8b on) + indexes | Gives every read path a first-class tenant column instead of a join |
| **V14** | `DROP TABLE webhook_events;` `DROP TABLE whatsapp_authorized_numbers;` | Both are dead (entity/repository never called); `whatsapp_authorized_numbers` also carries a global `UNIQUE(phone_number)` that would confuse a future WhatsApp-auth redesign — rebuild with `owner_id` only if 8b chooses that design |
| **V15** (optional) | `CREATE INDEX idx_members_gym_expiry ON members (gym_id, membership_expiry_date);` `CREATE INDEX idx_payments_gym_date ON payments (gym_id, payment_date);` | Sweep/report performance at multi-gym volume |

Out of schema scope but decided alongside V10: keep `owners.email` and
`owners.phone_number` globally unique through 8b (they are the login
identity and the WhatsApp command identity), and document "one gym per
login email".

## Proposed code-fix list, by risk

**Data leak (cross-tenant / cross-user read)**

1. `WhatsAppService.sendExpiryReminder(toOwner)` L153 — owner alerts to the **global env number** deliver gym B's member PII to gym A's owner. Resolve the recipient per member's gym/owner; env only for single-gym fallback.
2. `QRRegistrationService.renewalPrompt` — public endpoint returns member name/expiry/plan/amount for any phone typed. Reduce the anonymous payload (or OTP before reveal). *(Same-gym, but stranger-readable.)*
3. QR `?gym=` unsigned — HMAC-sign the registration URL so only a scan of the printed QR can target a gym; reject unknown/null gym instead of writing dead rows.

**Wrong money / cross-tenant write**

4. `MemberService.createMember` L39 + `updateMember` L119 — attach any gym's plan by id. Verify `plan.gym == gymId`.
5. `QRRegistrationService.activateRegistration` L358 — same check at approval time.
6. Env credential fallback (Razorpay/WhatsApp) — with >1 gym, fail closed instead of falling back to the deployment-wide account; per-gym keys mandatory.
7. `gym_settings` duplicate-key race — V12 constraint (code already assumes it exists).

**Cosmetic / robustness**

8. `SecurityException` → 500 (no handler) — add a handler returning 403 (or 404 to avoid confirming existence).
9. Delete or scope the dead unscoped queries (2h list), esp. `MemberService.activateRegistration(id)`.
10. `gyms.timezone` unused; sweep + monthly revenue use server zone — use per-gym zone.
11. Null-gym registrations unapprovable — reject at submit (with V11).
12. Scheduler assumes single instance; `runSweep` single transaction — note or harden.
13. **Feature:** new-gym-owner onboarding (invite/admin-created) — no path exists; needs a product decision before multi-gym can go live.

## Test plan — proving two gyms cannot cross-read or cross-pay

Setup: after V10, create gym B + owner B (own password + own PIN), seed B
with its own plan/member/payment/registration; configure different Razorpay
keys and WhatsApp settings for A and B.

1. **Read isolation (matrix):** login as A and as B; GET `/api/members`,
   `/api/plans`, `/api/payments`, `/api/dashboard/stats`,
   `/api/members/expiring`, `/api/qr/pending` — assert every returned row's
   `gym_id` equals the caller's gym, and counts equal SQL run with that
   `gym_id` alone. Cross-check WhatsApp `report` numbers equal the
   dashboard numbers for the same gym.
2. **IDOR probes:** as A, GET/PUT/DELETE `/api/members/{B-member}`,
   GET/PUT/DELETE `/api/payments/{B-payment}`,
   GET/PUT/DELETE `/api/plans/{B-plan}`,
   POST `/api/members/{B-member}/renew`, POST `/api/qr/activate/{B-registration}`
   — each must fail with **no body data** (expect 403 after fix #8; today
   500), and B's rows must be byte-identical in the DB afterwards (expiry,
   amount, status unchanged).
3. **Plan attach:** as A, create/update a member with B's `planId` →
   rejected (fix #4); DB has no membership row pointing at B's plan.
4. **Public registration:** `GET /api/public/plans?gymId=B` → only B's
   plans; POST `/api/public/register` with `gymId=B` + B's plan → appears
   only in B's `/api/qr/pending` (A's unchanged); same POST with A's
   `planId` → 400; unknown/null gym → 400 (no dead row). Privacy: POST
   with a phone belonging to an A member → response must not contain
   name/expiry after fix #2.
5. **Join payment:** open an order for B's registration → `keyId` = B's
   Razorpay key, amount = B's plan price; POST
   `/api/public/razorpay/verify` with A's secret → 400 (signature fails);
   replay same payload → idempotent `alreadyPaid`, one payment row.
6. **Renewal payment:** `GET/POST /api/public/pay/{A-token}` → returns only
   A-member data (first name, masked phone, A's gym name), order priced
   from A's plan with A's `keyId`; verify signed with B's secret → 400;
   webhook for that order signed with B's secret → 403 invalid signature;
   webhook signed with A's secret but referencing an unknown order →
   refused/no state change; verify `payments.transaction_id` still yields
   exactly one renewal per payment (V8).
7. **WhatsApp commands:** text from A's owner phone: `report`/`due today`
   list only A members; `paid <B-member-name>` → "No active member found"
   and B's expiry unchanged; text from an unknown number → silence (no
   reply, no log row against a member); after fix #1, owner expiry alert
   for a B member arrives at B's number/owner, never A's env number.
8. **Message content:** trigger welcome/receipt/expiry for one member per
   gym → assert each message contains its **own** gym's name and plan, and
   B's gym name never appears in A's `whatsapp_message_logs`.
9. **Scheduler isolation:** seed expiring members in both gyms; configure
   A's provider with bad credentials → one sweep run: B's rows `SENT`,
   A's rows `FAILED`, B's message still delivered (failure isolation); run
   sweep twice → dedup markers prevent duplicates (idempotency).
10. **Settings isolation:** as A, save Razorpay keys + WhatsApp token → as
    B, GET both settings endpoints show B's (masked/empty) values and never
    A's material; concurrent double-save of one key → exactly one row after
    V12.
11. **Auth regression:** owner B password + PIN login work post-V10; A's
    PIN lockout doesn't affect B; `GET /auth/pin` per owner; email
    uniqueness enforced (second owner with A's email → rejected).
12. **Cleanup:** delete owner B, gym B, and all seeded rows; re-verify
    V11/V12 constraints and single-gym smoke test (dashboard, register,
    pay) — mirroring the Step 6.1 cleanup discipline.
