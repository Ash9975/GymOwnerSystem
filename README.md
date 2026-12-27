# Gym Owner Management & WhatsApp Automation System

A production-ready gym management application with WhatsApp automation for tracking members, memberships, payments, and automated reminders.

## Table of Contents

- [Features](#features)
- [Technology Stack](#technology-stack)
- [Prerequisites](#prerequisites)
- [Installation](#installation)
- [Configuration](#configuration)
- [API Documentation](#api-documentation)
- [Deployment](#deployment)
- [WhatsApp Integration](#whatsapp-integration)
- [Razorpay Integration](#razorpay-integration)
- [Database Schema](#database-schema)
- [Development](#development)

## Features

### Core Features

- ✅ Owner authentication with JWT
- ✅ Member registration and management
- ✅ Membership plan management
- ✅ Payment tracking (Cash & Online)
- ✅ Dashboard with real-time statistics
- ✅ QR-based member registration

### WhatsApp Automation

- ✅ Welcome messages on member registration
- ✅ Automatic expiry reminders (3 days before, on expiry, follow-up)
- ✅ Payment confirmation messages
- ✅ Owner commands via WhatsApp:
  - `paid <name>` - Record payment
  - `report` - Get financial report
  - `pending` - Get members with pending fees
  - `members` - Get active member count
  - `help` - View available commands

### Payment Integration

- ✅ Razorpay payment gateway
- ✅ Webhooks for payment verification
- ✅ Payment receipt generation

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

### Integrations

- **Meta WhatsApp Business Cloud API**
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

Flyway migrations (`V1__create_initial_tables.sql`, `V2__...`) run automatically on first startup.

#### 2. Configure environment variables (PowerShell)

```powershell
cd backend

# Required for local development — use your own values, never commit them
$env:DB_URL      = "jdbc:postgresql://localhost:5432/gym_db"
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "<your-database-password>"
$env:JWT_SECRET  = "<random-string-of-at-least-32-characters>"
```

All supported variables are documented in `backend/.env.example`.
Optional integrations (WhatsApp, Razorpay) fall back to empty strings if not set.

#### 3. Build, test and run

```powershell
# Compile
mvn -U clean compile

# Run tests
mvn test

# Start the application (http://localhost:8080)
mvn spring-boot:run
```

#### 4. Build a runnable JAR (alternative)

```powershell
mvn clean package
java -jar target/gym-owner-system-1.0.0.jar
```

> **Note:** `.env` files are not read automatically by Spring Boot. Export the
> variables in your shell (as above), set them in your IDE run configuration,
> or use your deployment platform's environment settings.

#### Owner account (single-owner setup)

This is a **single-gym, single-owner** application: exactly one owner account
can ever exist (enforced at the database level by a unique index — see Flyway
migration `V4`). There is **no registration endpoint**, no member login, and no
way to create additional owners through the API.

On startup, `OwnerInitializer` runs automatically:

- **No owner exists** → the initial owner is created from the `OWNER_EMAIL` /
  `OWNER_PASSWORD` environment variables. The password is hashed with BCrypt
  (strength 12) before saving — plaintext is never stored.
- **An owner already exists** → nothing is created and existing credentials are
  **never overwritten** (safe to restart any number of times).
- **No owner exists and the variables are missing/invalid** → the application
  fails fast with a clear configuration error instead of starting unusable.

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
-- Generate one with Spring Security's BCryptPasswordEncoder, e.g. via
-- jshell --class-path <spring-security-crypto.jar>:
--   new BCryptPasswordEncoder(12).encode("new-password")
UPDATE owners SET password = '<bcrypt-hash>' WHERE email = 'owner@example.com';
```

> Never store or commit plaintext passwords. The `OWNER_PASSWORD` value is
> used only at first-run initialization and is not persisted anywhere except
> as a BCrypt hash.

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

Copy `backend/.env.example` and use it as a reference for the variables you need to set:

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
| `WHATSAPP_*` | Meta WhatsApp Business API credentials (optional) | empty |
| `RAZORPAY_*` | Razorpay API credentials (optional) | empty |
| `OWNER_WHATSAPP_NUMBER` | Owner's WhatsApp number for commands (optional) | empty |

> Never commit real credentials. Set `DB_PASSWORD`, `JWT_SECRET` and
> `OWNER_PASSWORD` from your environment or secret manager in production.
> `OWNER_*` values are only read when the `owners` table is empty and are
> never used to overwrite an existing owner.

### Frontend Environment Variables

```bash
cp .env.example .env
```

| Variable | Description |
|----------|-------------|
| `VITE_API_URL` | Backend API base URL |
| `VITE_APP_NAME` | Application name |
| `VITE_APP_VERSION` | Application version |

## API Documentation

### Authentication

#### Login
```http
POST /api/auth/login
Content-Type: application/json

{
  "email": "owner@example.com",
  "password": "password123"
}
```

Response:
```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "ownerId": "a1b2c3d4-...",
  "name": "John Doe",
  "email": "owner@example.com",
  "phoneNumber": "+919876543210"
}
```

#### Change Password (authenticated)
```http
PUT /api/auth/change-password
Authorization: Bearer <token>
Content-Type: application/json

{
  "currentPassword": "current-password",
  "newPassword": "new-strong-password-min-8-chars"
}
```

Requires a valid JWT **and** the current password. Returns `200` on success,
`400` if the current password is wrong or the new password is invalid,
`401` if the token is missing/expired.

### Members

#### Create Member
```http
POST /api/members
Authorization: Bearer <token>
Content-Type: application/json

{
  "fullName": "Rahul Sharma",
  "phoneNumber": "9876543210",
  "email": "rahul@example.com",
  "planId": "uuid-of-plan",
  "membershipStartDate": "2024-01-15",
  "notes": "Premium member"
}
```

#### Get Members (Paginated)
```http
GET /api/members?page=0&size=10&search=rahul
Authorization: Bearer <token>
```

### Memberships

#### Get All Plans
```http
GET /api/plans
Authorization: Bearer <token>
```

#### Create Plan
```http
POST /api/plans
Authorization: Bearer <token>
Content-Type: application/json

{
  "name": "Monthly",
  "durationMonths": 1,
  "basePrice": 2500.00
}
```

### Payments

#### Record Payment
```http
POST /api/payments
Authorization: Bearer <token>
Content-Type: application/json

{
  "memberId": "member-uuid",
  "amount": 2500.00,
  "paymentMethod": "CASH",
  "transactionId": "txn_12345",
  "notes": "January 2024"
}
```

### Dashboard

#### Get Statistics
```http
GET /api/dashboard/stats
Authorization: Bearer <token>
```

Response:
```json
{
  "totalActiveMembers": 127,
  "membersWithPendingFees": 23,
  "totalPendingAmount": 12500,
  "newMembers": 12,
  "monthlyRevenue": 78500
}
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

Use a managed PostgreSQL service (Supabase, Render PostgreSQL, or AWS RDS):

1. Create a database
2. Create the `gym_db` database
3. Set connection URL in environment variables

## WhatsApp Integration

### Setup Steps

1. **Get WhatsApp Business Account ID**
   - Go to Meta Business Manager
   - Navigate to WhatsApp Manager
   - Copy your Business Account ID

2. **Get Phone Number ID**
   - In WhatsApp Manager, go to Phone Numbers
   - Click on your number and copy the ID

3. **Get Access Token**
   - Generate a permanent access token from Meta Dashboard
   - Copy to `WHATSAPP_ACCESS_TOKEN`

4. **Verify Webhook**
   - Set up webhook endpoint: `https://your-api.com/api/webhook/whatsapp`
   - Configure callback URL and verify token

5. **Add Owner's WhatsApp Number**
   - Add your WhatsApp number to `OWNER_WHATSAPP_NUMBER`

### Webhook Verification

Meta verifies webhook signatures automatically. The backend includes signature verification in `WebhookVerificationService`.

Enable message templates for business-initiated messages in Meta's message template approval.

## Razorpay Integration

### Setup Steps

1. **Get API Keys**
   - Login to Razorpay Dashboard
   - Navigate to Developer Settings
   - Note down Key ID and Secret

2. **Configure Webhook**
   - In Razorpay Dashboard, go to Webhooks
   - Add endpoint: `https://your-api.com/api/webhooks/razorpay`
   - Copy webhook secret

3. **Copy Webhook Events**
   - Enable these events:
     - `payment.success`
     - `payment.failed`
     - `payment.refund`

### Payment Flow

1. Frontend creates order via Razorpay
2. User completes payment
3. Razorpay sends webhook to backend
4. Backend verifies signature and updates payment status
5. Membership status updated automatically

## Database Schema

### Main Entities

| Table | Description |
|-------|-------------|
| `gyms` | Gym information |
| `owners` | Gym owner accounts |
| `members` | Gym members |
| `membership_plans` | Membership plan templates |
| `memberships` | Individual membership records |
| `payments` | Payment transactions |
| `reminders` | Scheduled WhatsApp reminders |
| `whatsapp_message_logs` | Sent message history |
| `whatsapp_authorized_numbers` | Authorized WhatsApp numbers |
| `public_registration_requests` | QR scan registrations |
| `audit_logs` | System audit trail |
| `gym_settings` | Gym configuration |
| `webhook_events` | Webhook event log |

Run migrations with:
```bash
# Migrations run automatically on startup
# Check flyway schema history table
```

## Development

### Project Structure

```
gym-owner-system/
├── backend/
│   ├── src/main/java/com/gym/backend/
│   │   ├── config/           # Configuration classes
│   │   ├── controller/         # REST controllers
│   │   ├── dto/                # Data transfer objects
│   │   ├── entity/             # JPA entities
│   │   ├── exception/          # Exception handling
│   │   ├── integration/        # External API integrations
│   │   ├── mapper/             # DTO mappers
│   │   ├── repository/         # JPA repositories
│   │   ├── security/           # JWT security
│   │   ├── scheduler/          # Background jobs
│   │   ├── security/           # Authentication
│   │   └── GymOwnerSystemApplication.java
│   └── src/main/resources/
│       ├── db/migration/       # Flyway migrations
│       └── application.yml
└── frontend/
    ├── public/
    ├�─ src/
    │   ├── components/         # React components
    │   ├── hooks/              # Custom hooks
    │   ├── lib/                # Utility functions
    │   ├── pages/              # Page components
    │   ├── services/           # API services
    │   ├── types/              # TypeScript types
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

# Frontend tests
cd frontend
npm run test
```

### API Testing with curl

```bash
# Login
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"owner@example.com","password":"password123"}'

# Get members (with auth)
curl -X GET http://localhost:8080/api/members \
  -H "Authorization: Bearer YOUR_TOKEN"
```

## License

This project is for commercial use by gym owners. All rights reserved.

## Support

For issues and questions, contact the development team or create an issue in the repository.#   G y m O w n e r S y s t e m  
 