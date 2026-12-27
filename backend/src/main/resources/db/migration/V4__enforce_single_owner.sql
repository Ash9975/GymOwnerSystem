-- Single-owner invariant: this is a single-gym, single-owner application.
-- The unique expression index guarantees at most one row can ever exist
-- in the owners table, regardless of application bugs or manual inserts.
CREATE UNIQUE INDEX IF NOT EXISTS uq_owners_single_row ON owners ((1));
