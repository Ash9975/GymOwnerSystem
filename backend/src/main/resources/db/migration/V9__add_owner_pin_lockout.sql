-- Per-owner PIN lockout: wrong-attempt count and lock expiry live on the
-- owner row itself, so a backend restart can never clear a lock that is
-- still in force, and one owner's lockout is invisible to every other owner.
ALTER TABLE owners ADD COLUMN IF NOT EXISTS pin_failed_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE owners ADD COLUMN IF NOT EXISTS pin_locked_until TIMESTAMP WITH TIME ZONE;
