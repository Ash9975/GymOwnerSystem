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
  "expiredMemberships": 8
}
```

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

Meta WhatsApp webhook.

---

## QR Registration

### GET /api/qr/code

Download QR code for gym registration.

### GET /api/qr/info

Get registration URL info.

### POST /api/qr/register

Submit registration from QR scan.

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

### 404 Not Found
```json
{
  "error": "Not Found",
  "message": "Member not found with id: xyz"
}
```

### 500 Internal Server Error
```json
{
  "error": "Internal Server Error",
  "message": "An unexpected error occurred"
}
```

---

## Authentication Flow

1. Login with email/password → Receive JWT token
2. Include `Authorization: Bearer <token>` header in all requests
3. Token expires after 24 hours
4. Use `/api/auth/me` to get current user info