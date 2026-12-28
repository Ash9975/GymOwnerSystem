-- Razorpay delivers the webhook and the browser posts its confirmation
-- callback within the same second. The service already checks for an existing
-- payment row before recording, but two racing checks can both come up empty;
-- this index makes the second insert fail instead of granting a second
-- renewal for one payment.
--
-- Partial (transaction_id IS NOT NULL): owner-recorded cash payments have no
-- transaction id and must keep stacking as NULLs, which the unique index
-- would otherwise reject.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_transaction_id
    ON payments (transaction_id)
    WHERE transaction_id IS NOT NULL;
