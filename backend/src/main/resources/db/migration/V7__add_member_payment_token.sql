-- A member needs a link they can be sent on WhatsApp that opens their own
-- renewal page. Carrying the member's primary key would let anyone with a
-- forwarded message enumerate the table, so the link carries a random token
-- instead and the id never leaves the server.
ALTER TABLE members
    ADD COLUMN IF NOT EXISTS payment_token VARCHAR(64);

-- The Razorpay order currently open for this member. Storing it is what lets
-- the signature check prove the payment was made against the order we
-- created for *this* member, rather than any order the caller names.
ALTER TABLE members
    ADD COLUMN IF NOT EXISTS razorpay_order_id VARCHAR(64);

-- Partial, because most rows will never have one: a plain unique index would
-- collapse every NULL into a single permitted slot under PostgreSQL's rules.
CREATE UNIQUE INDEX IF NOT EXISTS idx_members_payment_token
    ON members (payment_token) WHERE payment_token IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_members_razorpay_order_id
    ON members (razorpay_order_id);
