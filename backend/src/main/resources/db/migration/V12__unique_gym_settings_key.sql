-- Step 8b-1: gym_settings never had a unique on (gym_id, setting_key), so a
-- concurrent save could stack two rows for one key and a later read would
-- pick an arbitrary one — for a credential, that is the wrong kind of
-- arbitrary. The application already writes as if the constraint existed
-- (update first, insert only when nothing matched); this makes that true,
-- and makes the repository's ON CONFLICT DO NOTHING actually fire.
--
-- Newest row of each duplicate group wins: highest (updated_at/created_at,
-- id) so the tie-break is deterministic even when two rows share a stamp.

DELETE FROM gym_settings a
 USING gym_settings b
 WHERE a.gym_id IS NOT NULL
   AND a.gym_id = b.gym_id
   AND a.setting_key = b.setting_key
   AND (COALESCE(a.updated_at, a.created_at, TIMESTAMPTZ 'epoch'), a.id)
       < (COALESCE(b.updated_at, b.created_at, TIMESTAMPTZ 'epoch'), b.id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_gym_settings_gym_id_setting_key
    ON gym_settings (gym_id, setting_key);
