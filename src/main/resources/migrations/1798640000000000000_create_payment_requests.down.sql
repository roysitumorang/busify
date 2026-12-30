-- without the gateway its payments count as bank transfers
UPDATE payments SET method = 'bank_transfer' WHERE method = 'kasera';
ALTER TABLE payments DROP CONSTRAINT IF EXISTS payments_method_check;
ALTER TABLE payments ADD CONSTRAINT payments_method_check CHECK (method IN ('cash', 'bank_transfer'));
DROP TABLE IF EXISTS payment_requests;
