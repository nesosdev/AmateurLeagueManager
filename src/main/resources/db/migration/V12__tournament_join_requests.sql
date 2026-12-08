CREATE TABLE tournament_join_requests (
    id VARCHAR(40) PRIMARY KEY,
    tournament_id VARCHAR(40) NOT NULL REFERENCES tournaments(id) ON DELETE CASCADE,
    team_id VARCHAR(40) NOT NULL REFERENCES teams(id),
    requested_by VARCHAR(40) NOT NULL REFERENCES users(id),
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    requested_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_tournament_join_requests_tournament ON tournament_join_requests(tournament_id, status);
CREATE INDEX idx_tournament_join_requests_team ON tournament_join_requests(team_id, requested_at);
