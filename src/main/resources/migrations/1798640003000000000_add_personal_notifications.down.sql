DELETE FROM notifications WHERE role IS NULL;
DROP INDEX IF EXISTS notifications_user_id_idx;
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_reader_check;
ALTER TABLE notifications DROP COLUMN IF EXISTS user_id;
ALTER TABLE notifications ALTER COLUMN role SET NOT NULL;
