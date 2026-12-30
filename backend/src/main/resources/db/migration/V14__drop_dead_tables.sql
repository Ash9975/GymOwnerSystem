-- Step 8b-1: both tables are dead. Neither has a row, and neither has an
-- entity read path — WebhookEvent and WhatsAppAuthorizedNumber are mapped
-- but never saved, queried or returned by anything.
--
-- whatsapp_authorized_numbers also carries a global UNIQUE(phone_number)
-- that would fight the per-gym identity the rest of the schema uses; if a
-- WhatsApp sender-verification design is ever built it should be rebuilt
-- with an owner_id, not inherited from here.

DROP TABLE IF EXISTS webhook_events;
DROP TABLE IF EXISTS whatsapp_authorized_numbers;
