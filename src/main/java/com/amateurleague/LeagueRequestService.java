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
    private final NotificationService notifications;

    public LeagueRequestService(JdbcTemplate db, LeagueService league, NotificationService notifications) {
        this.db = db;
        this.league = league;
        this.notifications = notifications;
    }

    private List<LeagueRequest> query(String where, Object... args) {
        return db.query(
            """
            SELECT r.*, l.name AS league_name, t.name AS team_name
            FROM league_requests r
            JOIN leagues l ON l.id = r.league_id
            JOIN teams t ON t.id = r.team_id
            WHERE %s
            ORDER BY r.requested_at DESC, r.id
            """.formatted(where),
            (r, n) -> new LeagueRequest(r.getString("id"), r.getString("league_id"), r.getString("league_name"), r.getString("team_id"), r.getString("team_name"), r.getString("status")),
            args
        );
    }

    public List<LeagueRequest> forManager(String email) {
        return query("r.team_id IN (SELECT m.team_id FROM team_memberships m JOIN users u ON u.id = m.user_id WHERE u.email = ? AND m.role = 'MANAGER')", email);
    }

    public List<LeagueRequest> pendingForLeague(String leagueId) {
        return query("r.league_id = ? AND r.status = 'PENDING'", leagueId);
    }

    public LeagueRequest require(String requestId) {
        return query("r.id = ?", requestId)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "League request not found."));
    }

    @Transactional
    public void decide(LeagueRequest request, boolean approve) {
        if (db.update("UPDATE league_requests SET status = ? WHERE id = ? AND status = 'PENDING'", approve ? "APPROVED" : "DENIED", request.id()) == 0) {
            throw new ResponseStatusException(CONFLICT, "This request has already been decided. Refresh the page.");
        }
        if (!approve) {
            notifications.notifyTeamManagers(request.teamId(), null, request.leagueName() + " declined the request from " + request.teamName() + " to join.", "#leagues");
            return;
        }
        if (db.update("UPDATE teams SET league_id = ? WHERE id = ? AND league_id IS NULL", request.leagueId(), request.teamId()) == 0) {
            throw new ResponseStatusException(CONFLICT, "This team is already in a league.");
        }
        notifications.notifyTeamManagers(request.teamId(), request.leagueId(), request.leagueName() + " accepted " + request.teamName() + " into the league.", "#team/" + request.teamId());
    }

    @Transactional
    public void submit(String leagueId, String teamId, String inviteCode) {
        if (league.requireLeague(leagueId).inviteOnly() && !league.inviteCode(leagueId).equals(inviteCode)) {
            throw new ResponseStatusException(FORBIDDEN, "This league is private. Ask its commissioner for an invite link.");
        }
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
