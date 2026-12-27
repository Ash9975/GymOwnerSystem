-- Align members.payment_status with the application enum (Member.PaymentStatus).
-- The application enum defines: ACTIVE, EXPIRED, PENDING_PAYMENT, PAID
-- (there is no 'PENDING' value, which was previously the column default).

UPDATE members SET payment_status = 'PENDING_PAYMENT' WHERE payment_status = 'PENDING';

ALTER TABLE members ALTER COLUMN payment_status SET DEFAULT 'PENDING_PAYMENT';
