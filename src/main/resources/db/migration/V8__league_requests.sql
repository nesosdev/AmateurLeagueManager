CREATE TABLE league_requests (
    id VARCHAR(40) PRIMARY KEY,
    league_id VARCHAR(40) NOT NULL REFERENCES leagues(id),
    team_id VARCHAR(40) NOT NULL REFERENCES teams(id),
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    requested_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_league_requests_league ON league_requests(league_id, status);

CREATE INDEX idx_league_requests_team ON league_requests(team_id, status);
