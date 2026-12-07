package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LeagueRequestService {

    public record LeagueRequest(String id, String leagueId, String leagueName, String teamId, String teamName, String status) {}

    private final JdbcTemplate db;
    private final LeagueService league;

    public LeagueRequestService(JdbcTemplate db, LeagueService league) {
        this.db = db;
        this.league = league;
    }

    public List<LeagueRequest> forManager(String email) {
        return db.query(
            """
            SELECT r.*, l.name AS league_name, t.name AS team_name
            FROM league_requests r
            JOIN leagues l ON l.id = r.league_id
            JOIN teams t ON t.id = r.team_id
            WHERE r.team_id IN (SELECT m.team_id FROM team_memberships m JOIN users u ON u.id = m.user_id WHERE u.email = ? AND m.role = 'MANAGER')
            ORDER BY r.requested_at DESC, r.id
            """,
            (r, n) -> new LeagueRequest(r.getString("id"), r.getString("league_id"), r.getString("league_name"), r.getString("team_id"), r.getString("team_name"), r.getString("status")),
            email
        );
    }

    public String teamOf(String requestId) {
        return db
            .queryForList("SELECT team_id FROM league_requests WHERE id = ?", String.class, requestId)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "League request not found."));
    }

    @Transactional
    public void submit(String leagueId, String teamId) {
        league.requireLeague(leagueId);
        if (db.queryForObject("SELECT league_id FROM teams WHERE id = ? FOR UPDATE", String.class, teamId) != null) {
            throw new ResponseStatusException(BAD_REQUEST, "This team is already in a league.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM league_requests WHERE team_id = ? AND status = 'PENDING'", Integer.class, teamId) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, "This team already has a pending league request.");
        }
        db.update("INSERT INTO league_requests (id, league_id, team_id, status, requested_at) VALUES (?, ?, ?, 'PENDING', ?)", UUID.randomUUID().toString(), leagueId, teamId, LocalDateTime.now(ZoneOffset.UTC));
    }

    public void withdraw(String requestId) {
        if (db.update("DELETE FROM league_requests WHERE id = ? AND status = 'PENDING'", requestId) == 0) {
            throw new ResponseStatusException(CONFLICT, "This request has already been decided. Refresh the page.");
        }
    }
}
