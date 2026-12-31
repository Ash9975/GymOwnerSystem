-- Step 8b-1: reminders, whatsapp_message_logs and audit_logs had no tenant
-- column at all, so nothing could be scoped without joining back through
-- the member — and for a message sent to a bare number (a WhatsApp command
-- reply) there is no member to join through.
--
-- Kept nullable: history predates the column, and inventing a gym for an
-- audit row we cannot trace would be worse than leaving it NULL. New rows
-- carry it from the application.

ALTER TABLE reminders
    ADD COLUMN IF NOT EXISTS gym_id UUID REFERENCES gyms(id);

ALTER TABLE whatsapp_message_logs
    ADD COLUMN IF NOT EXISTS gym_id UUID REFERENCES gyms(id);

ALTER TABLE audit_logs
    ADD COLUMN IF NOT EXISTS gym_id UUID REFERENCES gyms(id);

-- Backfill wherever the row still points at a member.
UPDATE reminders r
   SET gym_id = m.gym_id
  FROM members m
 WHERE r.gym_id IS NULL
   AND r.member_id = m.id
   AND m.gym_id IS NOT NULL;

UPDATE whatsapp_message_logs l
   SET gym_id = m.gym_id
  FROM members m
 WHERE l.gym_id IS NULL
   AND l.member_id = m.id
   AND m.gym_id IS NOT NULL;

-- audit_logs stores its entity id as text, so only rows that name a member
-- or a payment can be traced back. Everything else keeps NULL: history is
-- not worth guessing a tenant for.
UPDATE audit_logs a
   SET gym_id = m.gym_id
  FROM members m
 WHERE a.gym_id IS NULL
   AND lower(a.entity_type) = 'member'
   AND a.entity_id = m.id::text;

UPDATE audit_logs a
   SET gym_id = p.gym_id
  FROM payments p
 WHERE a.gym_id IS NULL
   AND lower(a.entity_type) = 'payment'
   AND a.entity_id = p.id::text;

CREATE INDEX IF NOT EXISTS idx_reminders_gym_id ON reminders (gym_id);
CREATE INDEX IF NOT EXISTS idx_whatsapp_message_logs_gym_id ON whatsapp_message_logs (gym_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_gym_id ON audit_logs (gym_id);
