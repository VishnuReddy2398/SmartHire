CREATE INDEX IF NOT EXISTS idx_notif_recipient_created ON notifications(recipient_id, created_at DESC);
