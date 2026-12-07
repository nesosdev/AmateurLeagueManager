CREATE TABLE notifications (
    id VARCHAR(40) PRIMARY KEY,
    user_id VARCHAR(40) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    league_id VARCHAR(40) REFERENCES leagues(id) ON DELETE SET NULL,
    message VARCHAR(200) NOT NULL,
    link VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    read_at TIMESTAMP
);

CREATE INDEX idx_notifications_user ON notifications(user_id, created_at);
