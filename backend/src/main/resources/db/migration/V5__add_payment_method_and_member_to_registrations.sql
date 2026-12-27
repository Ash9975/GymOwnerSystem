-- Approving a join request must turn it into a real member, so the registration
-- needs to remember how the member said they'd pay and which member it became.

ALTER TABLE public_registration_requests
    ADD COLUMN IF NOT EXISTS payment_method VARCHAR(20) DEFAULT 'CASH',
    ADD COLUMN IF NOT EXISTS member_id UUID REFERENCES members(id);

CREATE INDEX IF NOT EXISTS idx_public_registration_requests_member_id
    ON public_registration_requests (member_id);
