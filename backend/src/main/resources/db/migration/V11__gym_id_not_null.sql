-- Step 8b-1: a row that belongs to no gym is invisible to every scoped
-- query, and on members it is worse than invisible — UNIQUE (phone_number,
-- gym_id) treats NULL as "unknown", so two rows with the same number and no
-- gym both fit.
--
-- Where a row can be traced to a member it inherits that member's gym.
-- Anything left over is assigned to the only gym there is, which is the only
-- defensible answer on a single-gym install. On an install that already
-- runs several gyms we refuse to guess: the SET NOT NULL below fails and
-- names the table, rather than filing a row under the wrong gym.

UPDATE public_registration_requests r
   SET gym_id = m.gym_id
  FROM members m
 WHERE r.gym_id IS NULL
   AND r.member_id = m.id
   AND m.gym_id IS NOT NULL;

UPDATE payments p
   SET gym_id = m.gym_id
  FROM members m
 WHERE p.gym_id IS NULL
   AND p.member_id = m.id
   AND m.gym_id IS NOT NULL;

UPDATE memberships ms
   SET gym_id = m.gym_id
  FROM members m
 WHERE ms.gym_id IS NULL
   AND ms.member_id = m.id
   AND m.gym_id IS NOT NULL;

DO $$
DECLARE
    only_gym UUID;
BEGIN
    IF (SELECT count(*) FROM gyms) <> 1 THEN
        RETURN;
    END IF;

    SELECT id INTO only_gym FROM gyms;

    UPDATE owners                      SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE membership_plans            SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE members                     SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE memberships                 SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE payments                    SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE public_registration_requests SET gym_id = only_gym WHERE gym_id IS NULL;
    UPDATE gym_settings                SET gym_id = only_gym WHERE gym_id IS NULL;
END $$;

ALTER TABLE owners                      ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE membership_plans            ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE members                     ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE memberships                 ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE payments                    ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE public_registration_requests ALTER COLUMN gym_id SET NOT NULL;
ALTER TABLE gym_settings                ALTER COLUMN gym_id SET NOT NULL;
