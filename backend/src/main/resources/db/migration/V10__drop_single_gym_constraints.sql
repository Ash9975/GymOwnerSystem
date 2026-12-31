-- Step 8b-1: the application is no longer a single-gym installation.
--
-- uq_owners_single_row was the hard blocker: an expression unique index on
-- owners((1)) that made a second owner row impossible to insert no matter
-- what the application did. gyms_name_key is the softer one — two branches
-- of the same chain legitimately share a name, and a name is not identity.
--
-- owners.email and owners.phone_number are deliberately left alone: they
-- are the login identity and the WhatsApp command identity, and one gym
-- per login is the rule being kept.
DROP INDEX IF EXISTS uq_owners_single_row;

ALTER TABLE gyms DROP CONSTRAINT IF EXISTS gyms_name_key;
