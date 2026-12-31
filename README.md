# Gym Owner Management & WhatsApp Automation System

WhatsApp-first gym fee management. A member scans the gym's QR code, joins,
and gets their welcome — with the expiry date — on WhatsApp. An hourly
sweep warns everyone about to lapse (3 days, 1 day, the day itself — each
warning once per date) with a personal Razorpay payment link; paying
extends the membership and sends a receipt, with no dashboard visit
required. The owner runs the gym from a chat thread, and the dashboard is
the PIN-protected live view behind it all.

## Table of Contents

- [Architecture](#architecture)
- [Features](#features)
- [WhatsApp Commands](#whatsapp-commands)
- [Technology Stack](#technology-stack)
- [Prerequisites](#prerequisites)
- [Installation](#installation)
- [Configuration](#configuration)
- [Webhooks & Security](#webhooks--security)
- [API Documentation](#api-documentation)
- [Deployment](#deployment)
- [Database Schema](#database-schema)
- [Development](#development)

## Architecture

```
  MEMBER                                   SYSTEM                             OWNER

  QR scan ──▶ POST /api/public/register ──▶ member row created
                                                │
  same phone again ──▶ renewal prompt           ├──▶ welcome WhatsApp (plan, expiry)
  (no duplicate member)                         │
                                     sweep ─────┤  hourly at :17 — warns at 3d / 1d / today,
                                                │  each warning once per date
                                                ▼
                                  WhatsApp reminder + personal /pay/<token> link
                                                ▼
                                     member opens Razorpay checkout
                                                ▼
                             POST /api/webhooks/razorpay  (HMAC verified,
                             idempotent by payment id — replay is a no-op)
                                                │
                          ┌─────────────────────┼──────────────────────┐
                          ▼                     ▼                      ▼
                   payment recorded      expiry extended          receipt WhatsApp
                   + AuditLog            + AuditLog               + WhatsAppMessageLog

  OWNER ── WhatsApp: "report" / "due today" / "paid <name>" / "help" ──▶
                 │  same services the dashboard reads — one source of numbers
                 │  stranger's number → silence (no reply, nothing logged)
                 ▼
  DASHBOARD ── password ──▶ 24h JWT ──▶ live view:
       └── PIN: email + PIN ──▶ scoped JWT (auth_method=pin, ≤ 12h):
        collected today · revenue this month · expiring (7 days) ·
        active members · pending fees · new this month

  every WhatsApp message → whatsapp_message_logs
  every payment, renewal, owner command and PIN action → audit_logs
```

Design rules the whole system follows:

- **One source of numbers.** `report` in the chat, the dashboard tiles and
  the scheduled reminders read the same repositories; `paid <name>` runs the
  same renewal service as the dashboard's renew button.
- **WhatsApp is sent only through `WhatsAppService`.** With no provider
  configured every message is logged as `QUEUED` (tap it out manually) and
  nothing fails — local development needs no credentials.
- **Webhooks fail closed.** Missing secret = refused request, never
  "accept and hope". Signatures are HMAC-SHA256 over the raw body.
- **Credentials are encrypted at rest.** Per-gym secrets (Razorpay key
  secret and webhook secret, per-gym WhatsApp tokens) are stored in
  `gym_settings` as AES-256-GCM ciphertext under `CREDENTIALS_MASTER_KEY`
  and are decrypted only where they are used — never in a settings response.
  A missing or wrong key fails closed with a clear error instead of falling
  back to plaintext or to the environment. Nothing sensitive is hardcoded or
  committed; see `backend/.env.example`.
- **Accounts are invite-only.** There is no public signup: the platform
  admin creates a gym and its owner in one step, and the owner activates the
  account from a one-time setup link (hashed token, 7-day expiry, single use).

## Features

### Registration & Members

- ✅ QR-based public registration (name, phone, plan) → member created and
  an instant WhatsApp welcome quoting plan and expiry
- ✅ Duplicate phone in the same gym → renewal prompt, never a second member
- ✅ Indian mobile validation and E.164 normalization (libphonenumber)
- ✅ Pending members are approved by the owner before they are active

### WhatsApp Automation

- ✅ Welcome message on registration
- ✅ Expiry reminders to the member at **3 days, 1 day and the day of**
  expiry, each carrying a personal Razorpay payment link
- ✅ Owner alerts when a member is down to 1 day or expiring today
- ✅ Payment receipt after an online renewal
- ✅ Owner commands (see below) answered from live gym data
- ✅ Every outbound message recorded in `whatsapp_message_logs`

### Payments

- ✅ Razorpay checkout for join requests and renewals
- ✅ Webhook `payment.captured` → payment recorded, membership extended,
  receipt queued — signature-verified and idempotent by payment id
- ✅ Cash payments recorded from the dashboard or with `paid <name>` in chat
- ✅ Every payment and renewal written to `audit_logs`

### Dashboard (PIN live view)

- ✅ PIN sign-in: the owner's email + a 4–6 digit PIN (BCrypt-hashed), a
  fast alternative to email + password — the device remembers the email
  after the first success, so the desk tablet only types the PIN
- ✅ Generic failure: unknown email, owner with no PIN and wrong PIN all
  answer the identical `"Incorrect email or PIN."` — a dummy BCrypt
  compare on the unknown-email path keeps the timing identical too
- ✅ Persistent per-owner lockout: 5 wrong PINs lock that owner's PIN
  sign-in for 10 minutes; the counter and lock-until timestamp live on
  the owner row (migration `V9`), so the lock survives a backend restart
  and never affects password login or any other owner
- ✅ Scoped token: PIN sign-in issues a JWT with `auth_method=pin`
  expiring after at most 12 hours; with it the dashboard, members and
  PIN change work, while `change-password` and the Razorpay / WhatsApp
  credential updates answer `403 "Sign in with your password to change
  this."`
- ✅ Live tiles: collected today, revenue this month, expiring this week,
  active members, pending fees, new this month — "today" and the
  expiring window computed in the gym's own timezone (default
  Asia/Kolkata), not the server's zone
- ✅ PIN management in Settings: set the first PIN from a password
  session, change it with the current PIN; every PIN action audited
  (never the PIN)

### Core

- ✅ Owner authentication with JWT
- ✅ Member and membership plan management
- ✅ Payment tracking (cash & online)
- ✅ Flyway migrations; per-gym tenancy enforced at the database level
  (`V10`–`V15`: one owner row no longer blocked, every row owns a gym,
  `gym_settings` keys unique per gym, log tables carry `gym_id`)

## WhatsApp Commands

Text these to the gym's WhatsApp number. Only the owner's number is
answered — anyone else gets **silence** (no reply, nothing logged), so a
stranger learns nothing by probing the line.

| Command | Reply |
|---|---|
| `report` | Collected today, collected this month, active members, expiring this week, pending fees (n members) |
| `due today` | Memberships expiring today or already expired, with name, date and amount (max 15, then "…more — see the dashboard") |
| `paid <member name>` | One match → cash payment recorded through the same renewal service the dashboard uses (payment row, audit entry, membership extended, member confirmed) and a reply with the new expiry. Several matches → numbered options, resend with the full name. No match → spelling hint. Matching is case-insensitive |
| `help` | Command list |
| anything else (incl. `yes`, `cancel`, non-text) | "I didn't understand that" + command list |

Notes:

- The sender is matched against `owners.phone_number` only (country-code
  insensitive); there is no configured-number fallback, so the same text
  from the same number resolves to one owner in a multi-gym install. It
  identifies the *sender* only — it is never a recipient: every reply and
  every expiry alert is addressed from the row it belongs to (the member's
  own gym, its owner's own number), so one gym's member details can never
  reach another gym's owner.
- A failed command replies with an error sentence and records nothing; the
  webhook still returns `200` so Meta does not redeliver.

## Technology Stack

### Frontend

- **React 18** with TypeScript
- **Vite** for build tool
- **Tailwind CSS** for styling
- **Shadcn UI** components
- **React Router** for routing
- **Recharts** for charts

### Backend

- **Java 21** with Spring Boot 3.x
- **Spring Security** with JWT
- **Spring Data JPA** with Hibernate
- **PostgreSQL** database
- **Flyway** for database migrations
- **libphonenumber** for Indian mobile validation

### Integrations

- **Meta WhatsApp Business Cloud API** (pluggable: Meta / Twilio / wa.me
  link — selected by provider factory, none required for local dev)
- **Razorpay Payment Gateway**

## Prerequisites

### Backend

- **Java 21 JDK** (tested with Eclipse Temurin 21.0.11)
- **Apache Maven 3.9+** (tested with 3.10.3)
- **PostgreSQL 14+** (running on `localhost:5432` or a remote instance)

### Frontend

- Node.js 18+
- npm 9+ or yarn

## Installation

### Backend

#### 1. Create the database

```sql
-- Connect to PostgreSQL and create the database
CREATE DATABASE gym_db;
```

Flyway migrations (`V1__create_initial_tables.sql` …) run automatically on
first startup.

#### 2. Configure environment variables (PowerShell)

```powershell
cd backend

# Required for local development — use your own values, never commit them
$env:DB_URL      = "jdbc:postgresql://localhost:5432/gym_db"
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "<your-database-password>"
$env:JWT_SECRET  = "<random-string-of-at-least-32-characters>"
$env:QR_SIGNING_SECRET = "<long-random-string-signing-the-printed-QR>"
```

All supported variables are documented in `backend/.env.example`.
Optional integrations (WhatsApp, Razorpay) fall back to empty strings if
not set — messages are then logged as `QUEUED` instead of sent. The one
exception is `QR_SIGNING_SECRET`: without it no join link is generated and
none is accepted, because a link anyone could forge is worse than no link.
`CREDENTIALS_MASTER_KEY` is the other one worth setting before real
credentials exist: without it a stored (encrypted) credential cannot be
read, and using it fails closed with an error naming the variable.

#### 3. Build and run

```powershell
# Compile
mvn -U clean compile

# Start the application (http://localhost:8080)
mvn spring-boot:run
```

#### 4. Build a runnable JAR (alternative)

```powershell
mvn clean package
java -jar target/gym-owner-system-1.0.0.jar
```

> **Note:** `.env` files are not read automatically by Spring Boot. Export
> the variables in your shell (as above), set them in your IDE run
> configuration, or use your deployment platform's environment settings.

#### Owner account (one gym per login)

One login belongs to one gym: `owners.email` and `owners.phone_number` stay
globally unique, so the same person who runs two gyms signs in twice, with
two addresses. There is **no registration endpoint** and no member login.

Onboarding is **invite-only**: a platform admin creates a gym and its owner
in one step from the **Invite gym owners** screen (or `POST /api/admin/invites`),
which hands back a one-time setup link. The owner opens the link, chooses a
password, and the account becomes active. Only the platform admin can create,
list or revoke invites — a PIN session or a non-admin owner gets a `403`.
The first owner of a fresh install is bootstrapped as the platform admin by
migration `V16`, and `OwnerInitializer` still creates that first owner from
the environment when the `owners` table is empty.

On startup, `OwnerInitializer` runs automatically:

- **No owner exists** → the initial owner is created from the
  `OWNER_EMAIL` / `OWNER_PASSWORD` environment variables. The password is
  hashed with BCrypt (strength 12) before saving — plaintext is never
  stored.
- **An owner already exists** → nothing is created and existing
  credentials are **never overwritten** (safe to restart any number of
  times).
- **No owner exists and the variables are missing/invalid** → the
  application fails fast with a clear configuration error instead of
  starting unusable.

```powershell
# First run only (fresh database)
$env:OWNER_EMAIL    = "owner@example.com"
$env:OWNER_PASSWORD = "<strong-password-min-8-chars>"
# Optional: $env:OWNER_NAME, $env:OWNER_GYM_NAME
mvn spring-boot:run
```

The local development database created during setup verification already
contains a demo owner (the initializer skips because an owner exists):

```
email:    owner@example.com
password: password123        (local demo only — change it, see below)
```

#### Changing the owner's password

**Option 1 — API (recommended, requires a valid JWT):**

```http
PUT /api/auth/change-password
Authorization: Bearer <token>
Content-Type: application/json

{
  "currentPassword": "password123",
  "newPassword": "my-new-strong-password"
}
```

**Option 2 — direct database update** (e.g. if the password is forgotten):

```sql
-- Replace '<bcrypt-hash>' with a fresh BCrypt hash of the new password.
UPDATE owners SET password = '<bcrypt-hash>' WHERE email = 'owner@example.com';
```

> Never store or commit plaintext passwords. The `OWNER_PASSWORD` value is
> used only at first-run initialization and is not persisted anywhere
> except as a BCrypt hash.

#### Setting the dashboard PIN

After signing in with email and password, open **Settings → Dashboard
PIN** and choose a 4–6 digit PIN. From then on the login screen's **PIN**
tab signs you in with the owner's email + that PIN:

- **Owner identification.** `POST /api/auth/pin/login` takes the email
  and the PIN and verifies the PIN against the owner row that matches
  that email — never any other owner's. Unknown email, owner with no PIN
  and wrong PIN all return the identical generic
  `"Incorrect email or PIN."`; the unknown-email and no-PIN paths run a
  dummy BCrypt compare so the response time cannot tell the cases apart.
- **Remembered email.** After a successful PIN sign-in the device keeps
  the email in `localStorage`, so the desk tablet only types the PIN.
- Stored as a BCrypt hash — never plaintext, never logged.
- **Persistent per-owner lockout.** 5 wrong PINs lock PIN sign-in for
  10 minutes **for that owner only**. The failed-attempt count and the
  lock-until timestamp are stored on the owner row (Flyway migration
  `V9`), so the lock survives a backend restart; a successful PIN or
  password sign-in clears the counter. Password login and every other
  owner are unaffected.
- **Scoped token.** The PIN sign-in JWT carries `auth_method=pin` and
  expires after at most 12 hours. With it the dashboard, members and the
  PIN endpoints keep working; `PUT /api/auth/change-password`,
  `PUT /api/settings/razorpay` and `PUT /api/settings/whatsapp` answer
  `403 "Sign in with your password to change this."`
- Changing an existing PIN requires the current PIN — a PIN session may
  change its own PIN, but the current PIN still has to be typed.
- Every PIN action (set, changed, login, failure, lockout) is written to
  `audit_logs` — the PIN itself never is.
- Forgot the PIN? Sign in with email + password and set a new one in
  Settings; there is deliberately no public reset.

### Frontend

```bash
cd frontend

# Install dependencies
npm install

# Development server
npm run dev

# Production build
npm run build
```

## Configuration

### Backend Environment Variables

Copy `backend/.env.example` and use it as a reference for the variables
you need to set:

```bash
# Reference only — Spring Boot does not read .env files automatically.
# Set these in your shell, IDE run configuration, or deployment platform.
cp backend/.env.example backend/.env
```

Required configurations:

| Variable | Description | Default |
|----------|-------------|---------|
| `DB_URL` | PostgreSQL connection URL | `jdbc:postgresql://localhost:5432/gym_db` |
| `DB_USERNAME` | Database username | `postgres` |
| `DB_PASSWORD` | Database password (**required — no default; startup fails fast if unset**) | none |
| `JWT_SECRET` | Secret key for JWT token signing (min 32 chars) | dev-only placeholder |
| `JWT_EXPIRATION_MS` | Token expiry in milliseconds (default: 24h) | `86400000` |
| `OWNER_EMAIL` | Initial owner login email (**required only when no owner exists**) | empty |
| `OWNER_PASSWORD` | Initial owner password, min 8 chars (**required only when no owner exists**) | empty |
| `OWNER_NAME` | Initial owner display name (optional) | `Gym Owner` |
| `OWNER_GYM_NAME` | Gym name created with the initial owner, if none exists (optional) | `My Gym` |

WhatsApp (all optional — unset means messages are logged `QUEUED`, never
sent, and nothing fails):

| Variable | Description | Default |
|----------|-------------|---------|
| `WHATSAPP_BUSINESS_ACCOUNT_ID` | Meta business account id | empty |
| `WHATSAPP_PHONE_NUMBER_ID` | Meta phone number id | empty |
| `WHATSAPP_ACCESS_TOKEN` | Meta permanent access token | empty |
| `WHATSAPP_APP_SECRET` | Meta app secret — inbound webhook is **refused (403) if unset** | empty |
| `WHATSAPP_VERIFY_TOKEN` | Token echoed on Meta's GET webhook challenge — **verification fails closed if unset** | empty |

> **The shared sender.** The Meta credentials above are the *intended sender
> for every gym on this deployment* — the default a gym with no token of its
> own uses. A gym may override them with a token pasted on its own Settings
> screen; that per-gym token is stored **encrypted** (`CREDENTIALS_MASTER_KEY`)
> and wins over the shared sender for that gym alone. If the stored token
> cannot be decrypted, the send fails closed rather than falling back to the
> shared account.

Razorpay (all optional — the join/renew checkout is disabled until each gym
configures **its own** keys):

| Variable | Description | Default |
|----------|-------------|---------|
| `RAZORPAY_API_KEY` | Razorpay key id | empty |
| `RAZORPAY_API_SECRET` | Razorpay key secret | empty |
| `RAZORPAY_WEBHOOK_SECRET` | Webhook secret | empty |

> **First-run seeding only — not a fallback.** On a fresh install with
> exactly one gym, these three are copied into that gym's settings once (the
> secrets encrypted) and the environment is never read again. Every gym after
> that configures its own keys on the Settings screen, and a gym with no keys
> reports `configured:false` and takes no money rather than charging into a
> deployment-wide account. There is no environment fallback at runtime.

Other:

| Variable | Description | Default |
|----------|-------------|---------|
| `APP_TIMEZONE` | Gym timezone | `Asia/Kolkata` |
| `EXPIRY_ALERT_CRON` | Cron for the membership-expiry sweep (default: hourly, at :17) | `0 17 * * * *` |
| `PUBLIC_BASE_URL` | Origin the printed registration QR points at | `http://localhost:5173` |
| `QR_SIGNING_SECRET` | Signs the gym reference inside the printed QR (`/register?gym=<uuid><hmac>`). **Required for the join QR: unset means no link is generated and none is accepted.** Rotating it invalidates every printed code | empty |
| `CREDENTIALS_MASTER_KEY` | Base64 decoding to exactly 32 bytes (`openssl rand -base64 32`). Encrypts per-gym secrets in `gym_settings` at rest as `enc:v1:<iv>:<ciphertext>`; **unset means encrypted credentials cannot be read and their use fails closed with a clear error** — never a fallback to plaintext or to the environment | empty |
| `SPRING_PROFILES_ACTIVE` | Spring profile | `dev` |

> Never commit real credentials. Set `DB_PASSWORD`, `JWT_SECRET` and
> `OWNER_PASSWORD` from your environment or secret manager in
> production. `OWNER_*` values are only read when the `owners` table is
> empty and are never used to overwrite an existing owner.

### Frontend Environment Variables

```bash
cp .env.example .env
```

| Variable | Description |
|----------|-------------|
| `VITE_API_URL` | Backend API base URL |
| `VITE_APP_NAME` | Application name |
| `VITE_APP_VERSION` | Application version |

## Webhooks & Security

Two server-to-server webhooks, both **fail closed** — a missing secret
means the request is refused, never "accept and hope":

| Endpoint | Caller | Verification |
|---|---|---|
| `POST /api/webhooks/razorpay` | Razorpay | `X-Razorpay-Signature` = HMAC-SHA256 of the raw body under **that gym's** webhook secret — no environment fallback, so a gym with no secret has no webhook and a foreign gym's secret never verifies. Idempotent by Razorpay's payment id — a replay returns 200 and never extends twice (also enforced by a unique index on `payments.transaction_id`) |
| `GET/POST /api/webhook/whatsapp` | Meta | GET: echoes `hub.challenge` only when `hub.verify_token` matches `WHATSAPP_VERIFY_TOKEN` (constant-time). POST: `X-Hub-Signature-256` must be the HMAC-SHA256 of the raw body under `WHATSAPP_APP_SECRET`; then the sender must be an owner or the reply is silence |

Point both at your public HTTPS URL (see `docs/API.md` for exact request
and response contracts).

## API Documentation

Full request/response contracts — including the public registration flow,
the member `/pay` page endpoints, PIN sign-in and webhook payloads — are
in [`docs/API.md`](docs/API.md).

Quick start:

```bash
# Login (email + password)
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"owner@example.com","password":"password123"}'

# Login (PIN, once one is set — the email is the owner's login email;
# <your-pin> is whatever 4–6 digit PIN the owner chose in Settings)
curl -X POST http://localhost:8080/api/auth/pin/login \
  -H "Content-Type: application/json" \
  -d '{"email":"owner@example.com","pin":"<your-pin>"}'

# Live stats (with auth)
curl http://localhost:8080/api/dashboard/stats \
  -H "Authorization: Bearer YOUR_TOKEN"
```

## Deployment

### Backend (Render)

1. Create a new Web Service on Render
2. Connect your GitHub repository
3. Build Command: `mvn clean package -DskipTests`
4. Start Command: `java -jar target/gym-owner-system-*.jar`
5. Add environment variables from your `.env` file

### Frontend (Vercel)

1. Import your project on Vercel
2. Build Command: `npm run build`
3. Output Directory: `dist`
4. Add environment variables

### Database

Use a managed PostgreSQL service (Supabase, Render PostgreSQL, or AWS
RDS):

1. Create a database
2. Create the `gym_db` database
3. Set connection URL in environment variables

## Database Schema

### Main Entities

| Table | Description |
|-------|-------------|
| `gyms` | Gym information |
| `owners` | Gym owner accounts (includes the dashboard `pin` hash) |
| `members` | Gym members |
| `membership_plans` | Membership plan templates |
| `memberships` | Individual membership records |
| `payments` | Payment transactions (`transaction_id` unique when present) |
| `reminders` | Scheduled WhatsApp reminders |
| `whatsapp_message_logs` | Sent message history |
| `whatsapp_authorized_numbers` | Authorized WhatsApp numbers |
| `public_registration_requests` | QR scan registrations |
| `audit_logs` | System audit trail |
| `gym_settings` | Gym configuration |
| `webhook_events` | Webhook event log |

Migrations run automatically on startup; history is kept in Flyway's
`flyway_schema_history` table.

## Development

### Project Structure

```
GymOwnerSystem/
├── backend/
│   ├── src/main/java/com/gym/backend/
│   │   ├── config/           # Configuration classes
│   │   ├── controller/       # REST controllers
│   │   ├── dto/              # Data transfer objects
│   │   ├── entity/           # JPA entities
│   │   ├── exception/        # Exception handling
│   │   ├── integration/      # WhatsApp / Razorpay integrations
│   │   ├── mapper/           # DTO mappers
│   │   ├── repository/       # JPA repositories
│   │   ├── scheduler/        # Expiry sweep, reminder delivery
│   │   ├── security/         # JWT auth + SecurityConfig
│   │   ├── service/          # Business logic (renewal, commands, PIN…)
│   │   └── GymOwnerSystemApplication.java
│   └── src/main/resources/
│       ├── db/migration/     # Flyway migrations
│       └── application.yml
└── frontend/
    ├── public/
    ├── src/
    │   ├── components/       # React components
    │   ├── hooks/            # Custom hooks
    │   ├── lib/              # Utility functions
    │   ├── pages/            # Page components
    │   ├── services/         # API services
    │   ├── types/            # TypeScript types
    │   ├── App.tsx
    │   └── main.tsx
    ├── index.html
    ├── vite.config.ts
    ├── tailwind.config.ts
    └── package.json
```

### Running Tests

```bash
# Backend tests
cd backend
mvn test

# Frontend type-check + build
cd frontend
npm run build
```

## License

This project is for commercial use by gym owners. All rights reserved.

## Support

For issues and questions, contact the development team or create an
issue in the repository.
