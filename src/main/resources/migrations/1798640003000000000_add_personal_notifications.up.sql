-- a notification is for everyone with a role, or for one person, such as "you drive trip ..."
ALTER TABLE notifications ALTER COLUMN role DROP NOT NULL;
ALTER TABLE notifications ADD COLUMN user_id uuid REFERENCES users (id);
ALTER TABLE notifications ADD CONSTRAINT notifications_reader_check CHECK (num_nonnulls(role, user_id) = 1);
CREATE INDEX notifications_user_id_idx ON notifications (user_id, id) WHERE user_id IS NOT NULL;
