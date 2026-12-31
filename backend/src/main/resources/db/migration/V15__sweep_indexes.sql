-- Step 8b-1: the hourly expiry sweep reads members across every gym, and
-- the dashboard reads a gym's payments by day. Both currently walk the
-- non-gym indexes; at one gym's volume that does not matter, at ten it does.

CREATE INDEX IF NOT EXISTS idx_members_gym_expiry
    ON members (gym_id, membership_expiry_date);

CREATE INDEX IF NOT EXISTS idx_payments_gym_date
    ON payments (gym_id, payment_date);
