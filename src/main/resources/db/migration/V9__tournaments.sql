CREATE TABLE tournaments (
    id VARCHAR(40) PRIMARY KEY,
    league_id VARCHAR(40) NOT NULL REFERENCES leagues(id),
    name VARCHAR(60) NOT NULL,
    season VARCHAR(30) NOT NULL,
    commissioner_id VARCHAR(40) REFERENCES users(id) ON DELETE SET NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_tournaments_league ON tournaments(league_id, status);

CREATE TABLE tournament_teams (
    tournament_id VARCHAR(40) NOT NULL REFERENCES tournaments(id),
    team_id VARCHAR(40) NOT NULL REFERENCES teams(id),
    PRIMARY KEY (tournament_id, team_id)
);

INSERT INTO tournaments (id, league_id, name, season, status, created_at)
SELECT l.id || '-cup', l.id, CASE WHEN l.id = 'oakwood' THEN 'Oakwood Cup' ELSE LEFT(l.name, 56) || ' Cup' END, l.season, 'APPROVED', CAST(CURRENT_TIMESTAMP AT TIME ZONE 'UTC' AS TIMESTAMP)
FROM leagues l
WHERE l.id = 'oakwood' OR EXISTS (SELECT 1 FROM games g WHERE g.league_id = l.id AND g.phase <> 'REGULAR');

INSERT INTO tournament_teams (tournament_id, team_id)
SELECT DISTINCT league_id || '-cup', team_id FROM (
    SELECT league_id, home_id AS team_id FROM games WHERE phase = 'SEMIFINAL'
    UNION
    SELECT league_id, away_id FROM games WHERE phase = 'SEMIFINAL'
) AS semifinalists;

INSERT INTO tournament_teams (tournament_id, team_id)
SELECT tournament_id, team_id FROM (
    SELECT tr.id AS tournament_id, t.id AS team_id,
        ROW_NUMBER() OVER (PARTITION BY tr.id ORDER BY CASE WHEN t.id IN ('wolves', 'bears', 'hawks', 'tigers') THEN 0 ELSE 1 END, t.id) AS pick,
        (SELECT COUNT(*) FROM tournament_teams x WHERE x.tournament_id = tr.id) AS chosen
    FROM tournaments tr
    JOIN teams t ON t.league_id = tr.league_id
    WHERE NOT EXISTS (SELECT 1 FROM tournament_teams x WHERE x.tournament_id = tr.id AND x.team_id = t.id)
) AS candidates
WHERE pick <= 4 - chosen;

ALTER TABLE games ADD COLUMN tournament_id VARCHAR(40) REFERENCES tournaments(id);

UPDATE games SET tournament_id = league_id || '-cup' WHERE phase <> 'REGULAR';
