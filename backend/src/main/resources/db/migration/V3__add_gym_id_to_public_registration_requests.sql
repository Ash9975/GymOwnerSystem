-- The PublicRegistrationRequest entity maps a gym association (gym_id),
-- but the initial migration did not create this column.

ALTER TABLE public_registration_requests
    ADD COLUMN IF NOT EXISTS gym_id UUID REFERENCES gyms(id);

CREATE INDEX IF NOT EXISTS idx_public_registration_requests_gym_id
    ON public_registration_requests (gym_id);
