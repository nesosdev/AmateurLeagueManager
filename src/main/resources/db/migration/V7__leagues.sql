CREATE TABLE leagues (
    id VARCHAR(40) PRIMARY KEY,
    name VARCHAR(60) NOT NULL UNIQUE,
    sport VARCHAR(40) NOT NULL,
    season VARCHAR(30) NOT NULL,
    commissioner_id VARCHAR(40) REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMP NOT NULL
);

INSERT INTO leagues (id, name, sport, season, commissioner_id, created_at)
VALUES ('oakwood', 'Oakwood Football', 'American football', 'Fall 2026', (SELECT id FROM users WHERE commissioner ORDER BY created_at, email LIMIT 1), CAST(CURRENT_TIMESTAMP AT TIME ZONE 'UTC' AS TIMESTAMP));

ALTER TABLE teams ADD COLUMN league_id VARCHAR(40) REFERENCES leagues(id);

UPDATE teams SET league_id = 'oakwood';

ALTER TABLE games ADD COLUMN league_id VARCHAR(40);

UPDATE games SET league_id = 'oakwood';

ALTER TABLE games ALTER COLUMN league_id SET NOT NULL;

ALTER TABLE games ADD CONSTRAINT fk_games_league FOREIGN KEY (league_id) REFERENCES leagues(id);

CREATE INDEX idx_teams_league ON teams(league_id);

CREATE INDEX idx_games_league ON games(league_id);
