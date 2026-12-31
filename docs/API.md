# API Documentation

## Authentication

### POST /api/auth/login

Authenticate gym owner and receive JWT token.

**Request Body:**
```json
{
  "email": "owner@example.com",
  "password": "password123"
}
```

**Response:**
```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "ownerId": "a1b2c3d4-...",
  "name": "John Doe",
  "email": "owner@example.com",
  "phoneNumber": "+919876543210"
}
```

### POST /api/auth/pin/login

Sign in with the owner's email + dashboard PIN instead of email +
password. **Unauthenticated** (signing in is the point). The email
identifies which owner the PIN is checked against — never any other
owner's row.

**Request Body:**
```json
{
  "email": "owner@example.com",
  "pin": "<your-4-6-digit-pin>"
}
```

**Response:** same `AuthResponse` shape as password login, with a
**scoped** token (see below).

| Case | Response |
|---|---|
| Correct email + PIN | `200` + token (`auth_method=pin`, expires ≤ 12h) |
| Unknown email | `400` `"Incorrect email or PIN."` |
| Owner with no PIN set | `400` `"Incorrect email or PIN."` (byte-identical body) |
| Wrong PIN | `400` `"Incorrect email or PIN."` (byte-identical body) |
| 5 wrong PINs for one owner | that owner's PIN sign-in is locked for 10 minutes: further attempts answer `400` `"Too many wrong PINs. Wait 10 minutes, or sign in with your email and password."` — the correct PIN is refused too while the lock lasts. The counter and lock-until timestamp are stored on the owner row, so the lock **survives a backend restart**, applies **only to that owner**, and never affects password login or another owner. A successful PIN or password sign-in clears it |
| Malformed (not 4–6 digits) | `400` validation error |

The three generic cases return identical bodies, and the unknown-email
and no-PIN paths run a dummy BCrypt compare so the response time does
not reveal which case it was. The PIN is stored as a BCrypt hash and
never logged or echoed. Each attempt (outcome included) is written to
`audit_logs` (`PIN_LOGIN`, `PIN_LOGIN_FAILED`, `PIN_LOCKED`).

**Scoped token.** The JWT from this endpoint carries `auth_method=pin`
and expires after **at most 12 hours** (password login keeps the normal
24-hour token). A PIN token can use the dashboard, members and the PIN
endpoints (`GET`/`PUT /api/auth/pin` — changing the PIN still requires
the current PIN), but these credential-change endpoints answer `403`:

```json
{ "error": "Forbidden", "message": "Sign in with your password to change this." }
```

- `PUT /api/auth/change-password`
- `PUT /api/settings/razorpay` (Razorpay credential update)
- `PUT /api/settings/whatsapp` (WhatsApp credential update)

### GET /api/auth/pin

Whether a PIN exists yet — the Settings screen uses this to show "Choose a
PIN" vs "Change PIN".

**Headers:** `Authorization: Bearer <token>`

**Response:**
```json
{ "configured": true }
```

### PUT /api/auth/pin

Set the first PIN or change an existing one.

**Headers:** `Authorization: Bearer <token>`

**Request Body:**
```json
{
  "pin": "<new-4-6-digit-pin>",
  "currentPin": "<current-pin>"
}
```

| Field | Rule |
|---|---|
| `pin` | Required, 4–6 digits (pattern `\\d{4,6}`) |
| `currentPin` | Required only when a PIN already exists; changing without it (or with a wrong one) returns `400` |

Returns `200` with an empty body on success. Audit actions: `PIN_SET`
(first time), `PIN_CHANGED`, `PIN_CHANGE_FAILED`. The PIN itself is never
written to the audit log. There is deliberately **no unauthenticated
reset** — a forgotten PIN is recovered by signing in with email + password
and setting a new one in Settings.

---

## Dashboard

### GET /api/dashboard/stats

Get dashboard statistics.

**Headers:**
- `Authorization: Bearer <token>`

**Response:**
```json
{
  "totalActiveMembers": 127,
  "membersWithPendingFees": 23,
  "totalPendingAmount": 12500.00,
  "newMembers": 12,
  "monthlyRevenue": 78500.00,
  "todayRevenue": 6000.00,
  "expiredMemberships": 8,
  "expiringThisWeek": 5
}
```

| Field | Meaning |
|---|---|
| `todayRevenue` | Completed payments since local midnight |
| `monthlyRevenue` | Completed payments since the 1st of the month |
| `expiringThisWeek` | Active memberships expiring within the next 7 days |
| `expiredMemberships` | Memberships past their expiry date |

`todayRevenue`, `monthlyRevenue` and `expiringThisWeek` are the same
numbers the WhatsApp `report` command returns — both read the same
repositories.

---

## Members

### POST /api/members

Create a new member.

**Headers:**
- `Authorization: Bearer <token>`
- `Content-Type: application/json`

**Request Body:**
```json
{
  "fullName": "Rahul Sharma",
  "phoneNumber": "9876543210",
  "email": "rahul@example.com",
  "planId": "uuid-of-plan",
  "membershipStartDate": "2024-01-15",
  "notes": "Premium member"
}
```

**Response:**
```json
{
  "id": "uuid",
  "fullName": "Rahul Sharma",
  "phoneNumber": "9876543210",
  "email": "rahul@example.com",
  "membershipStartDate": "2024-01-15",
  "membershipExpiryDate": "2024-02-15",
  "membershipAmount": 2500.00,
  "paymentStatus": "PENDING_PAYMENT",
  "notes": "Premium member",
  "isActive": true,
  "planId": "uuid",
  "planName": "Monthly"
}
```

### GET /api/members

Get paginated list of members.

**Query Parameters:**
- `search` (optional): Search by name or phone
- `page` (optional): Page number (default: 0)
- `size` (optional): Page size (default: 10)

**Response:**
```json
{
  "data": [
    {
      "id": "uuid",
      "fullName": "Rahul Sharma",
      "phoneNumber": "9876543210",
      "paymentStatus": "ACTIVE",
      "membershipExpiryDate": "2024-02-15"
    }
  ],
  "total": 127,
  "page": 0,
  "limit": 10,
  "hasNext": true
}
```

### GET /api/members/{id}

Get a specific member.

### PUT /api/members/{id}

Update member details.

### DELETE /api/members/{id}

Delete (deactivate) a member.

---

## Membership Plans

### POST /api/plans

Create a membership plan.

**Request Body:**
```json
{
  "name": "Monthly",
  "durationMonths": 1,
  "basePrice": 2500.00
}
```

### GET /api/plans

Get all active plans.

### GET /api/plans/{id}

Get a specific plan.

---

## Payments

### POST /api/payments

Record a payment.

**Request Body:**
```json
{
  "memberId": "member-uuid",
  "amount": 2500.00,
  "paymentMethod": "CASH",
  "transactionId": "txn_12345",
  "notes": "January 2024"
}
```

### GET /api/payments

Get paginated list of payments.

### PUT /api/payments/{id}/status

Update payment status (for verified Razorpay payments).

If `transactionId` is supplied it must be unique — a repeat returns
`400 Bad Request` rather than a database error (the column is enforced
unique by migration V8).

---

## Webhooks

### POST /api/webhooks/razorpay

Razorpay server-to-server callback. No authentication header — the proof
is the `X-Razorpay-Signature` header: HMAC-SHA256 of the **raw request
body** under the gym's Razorpay webhook secret (falling back to
`RAZORPAY_WEBHOOK_SECRET`). Configure the same secret in the Razorpay
dashboard under *Settings → Webhooks*.

Point Razorpay at this URL and subscribe to `payment.captured` (also
handles `payment.success`, `payment.failed`, `payment.refund`).

| Response | Meaning |
|---|---|
| `200` | Event understood and handled (or recognised as a replay, or nothing of ours to act on) — do not retry |
| `400` | Malformed payload |
| `403` | Missing/invalid signature, **or no webhook secret configured** (verification fails closed) |
| `500` | Processing failed transiently — Razorpay will retry |

Behaviour of `payment.captured`:

- **Renewal order** → payment recorded, membership extended from
  `max(today, current expiry)`, WhatsApp receipt queued, `AuditLog`
  written (`ONLINE_RENEWAL`). Idempotent by Razorpay's payment id: a
  replay returns `200 "Already processed"` and never extends twice —
  enforced both in service code and by a unique index on
  `payments.transaction_id`.
- **Join-request order** → payment recorded against the registration
  (`razorpay_payment_id` set); the owner still approves the join as
  usual. The browser-side confirmation, if it arrives too, is a no-op.
- **Unknown order** → `200` with a warning in the log.

### POST /api/webhook/whatsapp

Meta WhatsApp inbound webhook — the owner's command desk.

Verification is two-layered and both layers fail closed:

1. **Transport** — `X-Hub-Signature-256` (or `X-Hub-Signature`) must be the
   HMAC-SHA256 of the raw body under the Meta app secret
   (`WHATSAPP_APP_SECRET`). No secret configured → every delivery refused
   with `403`.
2. **Sender** — the message's `from` must match an owner's phone number
   (country-code-insensitive). Anyone else gets silence: no reply, no log
   entry, nothing.

| Response | Meaning |
|---|---|
| `200 EVENT_RECEIVED` | Verified and dispatched (including "ignored: not an owner") |
| `400` | Malformed payload, or GET challenge with a wrong verify token |
| `403` | Missing/invalid signature, or no app secret configured |
| `500` | Processing failed — Meta will retry |

The GET on the same path is Meta's subscription challenge: it echoes
`hub.challenge` only when `hub.mode=subscribe` and `hub.verify_token`
match `WHATSAPP_VERIFY_TOKEN`.

Owner commands (each answer is logged as `OWNER_COMMAND_RESPONSE`):

| Command | Reply |
|---|---|
| `report` | Collected today, collected this month, active members, expiring this week, pending fees |
| `due today` | Members whose membership expires today or already has (capped at 15) |
| `paid <member name>` | Unique match → cash payment recorded via the same renewal service the dashboard uses (payment row, `OWNER_RENEWAL` audit, membership extended, member confirmation sent) → reply with new expiry. Several matches → numbered options, resend with the full name. No match → spelling hint |
| `help` | Command list |
| anything else (incl. `yes`, non-text) | "I didn't understand that" + command list |

A failed command replies with an error sentence and records nothing — the
webhook itself still returns `200` so Meta does not redeliver.

---

## Public Registration (QR flow)

All endpoints under `/api/public/**` are unauthenticated — they exist for a
visitor who scanned the gym's QR code and has no account. The landing page
(`frontend/src/pages/register.tsx`) calls these in order.

Every one of them takes the gym as a **signed token**, not a bare id:

```
gymId = "<uuid><hex HMAC-SHA256 of the uuid, keyed by QR_SIGNING_SECRET>"
```

That is exactly the value in the printed QR (`/register?gym=…`), and the
form echoes it back unchanged. A missing, unsigned, tampered or unknown
gym is `400` with `This gym link is not valid — scan the QR code again.`,
and nothing is written — there is no path that creates a row belonging to
no gym. Rotating `QR_SIGNING_SECRET` invalidates every printed code.

### GET /api/public/plans?gymId={signed-token}

Active membership plans for the gym the QR code points at.

**Response:** array of
```json
{
  "id": "uuid",
  "name": "Monthly",
  "durationMonths": 1,
  "basePrice": 2500.00
}
```

### GET /api/public/razorpay/status?gymId={signed-token}

Whether online payment can be offered on this install.

```json
{ "configured": true }
```

`false` (this gym has no `razorpay_key_id`/`razorpay_key_secret`) → the
form shows "pay at the desk" instead of opening checkout.

### POST /api/public/register

Submit a join request. **The endpoint the QR flow is built around.**

**Request Body:**
```json
{
  "fullName": "Priya Nair",
  "phoneNumber": "9876543210",
  "email": "priya@example.com",
  "selectedPlanId": "uuid-of-plan",
  "gymId": "<signed-token>",
  "paymentMethod": "CASH"
}
```

The phone is validated with libphonenumber (Indian mobiles only,
E.164-normalized before storage) — a landline or foreign number returns
`400` with a message saying which number was rejected. The plan must belong
to the gym the token names; another gym's plan id is `400`.

**Response — new member (`201`):**
```json
{
  "status": "REGISTERED",
  "registrationId": "uuid",
  "memberId": "uuid",
  "message": "Registration received — check your WhatsApp for your welcome message.",
  "whatsappStatus": "QUEUED",
  "whatsappLink": "https://wa.me/...",
  "expiryDate": "2027-01-29",
  "planName": "Monthly",
  "amountDue": 2500.00
}
```

| `whatsappStatus` | Meaning |
|---|---|
| `SENT` | Delivered to the provider |
| `QUEUED` | No provider configured — message logged for manual send; `whatsappLink` opens a pre-filled wa.me chat |
| `FAILED` | Provider error — logged, registration still succeeds |

**Response — same phone already in this gym (`200`):**
```json
{
  "status": "RENEWAL_REQUIRED",
  "registrationId": null,
  "memberId": null,
  "message": "This number is already registered at this gym. Check WhatsApp for your payment link, or contact the gym to renew.",
  "whatsappStatus": null,
  "whatsappLink": null,
  "expiryDate": null,
  "planName": null,
  "amountDue": null
}
```

No second member row is ever created, and **nothing about the existing
member is disclosed** — no name, expiry date, plan or amount. The form is
public, so anything in this response would be one typed number away from a
stranger; the member who owns the number already has those details on
WhatsApp. The form switches to a renewal prompt showing `message` only.

### POST /api/public/razorpay/order

Open a Razorpay order for the join request (`registrationId` from the
register response). The amount is computed from the plan server-side.

**Response:**
```json
{
  "registrationId": "uuid",
  "orderId": "order_...",
  "amount": 250000,
  "currency": "INR",
  "keyId": "rzp_test_...",
  "name": "Monthly",
  "description": "Gym membership"
}
```

`amount` is in **paise** (Razorpay's minor unit).

### POST /api/public/razorpay/verify

Browser-side confirmation after checkout succeeds. Signature verified
server-side against the stored secret — a forged body changes nothing.
The authoritative renewal still happens on the webhook
(`/api/webhooks/razorpay`, `payment.captured`); this endpoint only
confirms what the browser saw.

## Member Payment Page (`/pay/{token}`)

Unauthenticated by necessity — the member has no account, only the token
in their reminder WhatsApp. A token that does not exist returns `404`
(not a different error), so walking tokens teaches a stranger nothing.

### GET /api/public/pay/{token}

What the page renders. First name only and a masked phone — the link may
have been forwarded.

```json
{
  "memberName": "Priya",
  "phoneMasked": "*****43210",
  "gymName": "Demo Gym",
  "planName": "Monthly",
  "amount": 2500.00,
  "expiryDate": "2027-03-26",
  "daysLeft": 87,
  "expired": false,
  "razorpayConfigured": true
}
```

### POST /api/public/pay/{token}/order

Open a Razorpay order for this renewal. Amount computed from the member's
plan server-side — the browser can only ever be asked to pay the gym's
real price. Same `RazorpayOrderResponseDTO` shape as above.

### POST /api/public/pay/{token}/verify

Confirm a completed checkout; signature verified server-side, membership
extended from `max(today, current expiry)`.

**Request Body:**
```json
{
  "razorpayPaymentId": "pay_...",
  "razorpayOrderId": "order_...",
  "razorpaySignature": "..."
}
```

Idempotent: the webhook processes the same payment id at most once (unique
index on `payments.transaction_id`), so verify + webhook racing can never
extend twice.

## Owner-Side QR Helpers

Authenticated endpoints the dashboard uses to *manage* QR registration
(the visitor-facing flow above is `/api/public/register`).

### GET /api/qr/code

Download QR code image for gym registration.

### GET /api/qr/info

Get the signed registration URL (for displaying/sharing the QR):
`{origin}/register?gym=<uuid><hmac>`. Byte-identical to the URL encoded in
the PNG from `/api/qr/code`, and to the value the join form echoes back —
see the signed-token note in the public section.

### GET /api/qr/pending

List pending registrations awaiting owner approval.

### POST /api/qr/register

Owner-side registration submission.

### POST /api/qr/activate/{id}

Approve (activate) a pending registration.

---

## Error Responses

### 400 Bad Request
```json
{
  "error": "Bad Request",
  "message": "Validation failed"
}
```

### 401 Unauthorized
```json
{
  "error": "Authentication required"
}
```

### 403 Forbidden
```json
{
  "error": "Forbidden",
  "message": "Access denied"
}
```
A PIN session (`auth_method=pin`) calling a credential-change endpoint
(`PUT /api/auth/change-password`, `PUT /api/settings/razorpay`,
`PUT /api/settings/whatsapp`) gets:
```json
{
  "error": "Forbidden",
  "message": "Sign in with your password to change this."
}
```

### 404 Not Found
```json
{
  "error": "Not Found",
  "message": "Member not found with id: xyz"
}
```

The same status and shape answer a row that belongs to **another gym** —
reached by id from an owner of a different gym (`GET/PUT/DELETE`
`/api/members/{id}`, `/api/payments/{id}`, `/api/plans/{id}`,
`POST /api/members/{id}/renew`, `POST /api/qr/activate/{id}`, or a plan id
from another gym's price list). The body is deliberately identical to a row
that never existed:

```json
{
  "error": "Not Found",
  "message": "The requested resource was not found"
}
```

No entity data, and no way to tell "exists elsewhere" from "does not exist".

### 500 Internal Server Error
```json
{
  "error": "Internal Server Error",
  "message": "An unexpected error occurred"
}
```

---

## Authentication Flow

1. Login with email/password (24-hour token) or the dashboard PIN
   (`POST /api/auth/pin/login` — email + PIN, token carries
   `auth_method=pin` and expires after at most 12 hours)
2. Include `Authorization: Bearer <token>` header in all requests
3. Password tokens expire after 24 hours; PIN tokens after at most 12
4. Use `/api/auth/me` to get current user info
5. PIN management (`GET`/`PUT /api/auth/pin`) requires the token and
   works from a PIN session too (changing the PIN still requires the
   current PIN); there is no unauthenticated PIN reset
6. A PIN session cannot change credentials: `PUT /api/auth/change-password`,
   `PUT /api/settings/razorpay` and `PUT /api/settings/whatsapp` answer
   `403 "Sign in with your password to change this."`
