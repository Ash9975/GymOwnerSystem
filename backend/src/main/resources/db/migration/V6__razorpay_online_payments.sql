-- Online payments can land before the owner approves the join request, so a
-- payment row may exist with no member yet. Approval attaches it to the member
-- that request turned into.
ALTER TABLE payments ALTER COLUMN member_id DROP NOT NULL;

-- Razorpay identifiers for a join that was paid for online.
ALTER TABLE public_registration_requests
    ADD COLUMN IF NOT EXISTS razorpay_order_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS razorpay_payment_id VARCHAR(64);

-- Lets approval find the payment that already came in instead of recording
-- the fee a second time.
ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS registration_id UUID;

CREATE INDEX IF NOT EXISTS idx_public_registration_requests_razorpay_order_id
    ON public_registration_requests (razorpay_order_id);

CREATE INDEX IF NOT EXISTS idx_payments_registration_id
    ON payments (registration_id);
