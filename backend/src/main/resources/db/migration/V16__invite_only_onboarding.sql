-- Step 8b-2: invite-only onboarding. There is no public signup and no OTP:
-- a platform admin creates the gym and its owner in one step, and the owner
-- activates the account by choosing a password on a one-time setup link.
--
-- account_status is the login gate. An INVITED owner has a BCrypt hash of a
-- random value nobody knows, and the login path refuses the state explicitly
-- as well, so even a leaked hash could not open the account.
--
-- is_platform_admin is what the invite endpoints check. Every owner that
-- already exists predates invite-only onboarding and is bootstrapped as an
-- admin below; owners created from an invite are ordinary owners.

ALTER TABLE owners ADD COLUMN account_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE owners ADD COLUMN is_platform_admin BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE owners SET is_platform_admin = TRUE;

-- One row per invite. The raw token is never stored: the owner types it from
-- the link once, and only its SHA-256 is kept, so a database dump cannot be
-- replayed into an account. gym_id and owner_id are created with the invite,
-- so a rejected or expired link always points at something real for the
-- audit trail to name.
CREATE TABLE owner_invites (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    token_hash    VARCHAR(64)  NOT NULL UNIQUE,
    email         VARCHAR(255) NOT NULL,
    owner_name    VARCHAR(255) NOT NULL,
    phone_number  VARCHAR(32),
    gym_name      VARCHAR(255) NOT NULL,
    gym_id        UUID         NOT NULL REFERENCES gyms (id),
    owner_id      UUID         NOT NULL REFERENCES owners (id),
    created_by    UUID         REFERENCES owners (id),
    expires_at    TIMESTAMP    NOT NULL,
    used_at       TIMESTAMP,
    revoked_at    TIMESTAMP,
    created_at    TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE INDEX idx_owner_invites_owner ON owner_invites (owner_id);
CREATE INDEX idx_owner_invites_expires ON owner_invites (expires_at);
