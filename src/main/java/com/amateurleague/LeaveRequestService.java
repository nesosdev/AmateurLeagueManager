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
public class LeaveRequestService {

    public record LeaveRequest(String id, String teamId, String teamName, String participantName, String status, LocalDateTime requestedAt) {}

    private record RequestDetails(String teamId, String userId, String playerId) {}

    private final JdbcTemplate db;
    private final LeagueService league;

    public LeaveRequestService(JdbcTemplate db, LeagueService league) {
        this.db = db;
        this.league = league;
    }

    public List<LeaveRequest> history(String email) {
        return requests("u.email = ?", email);
    }

    public List<LeaveRequest> pendingForTeam(String email, String teamId) {
        if (!league.isManagerOfTeam(email, teamId)) {
            throw new ResponseStatusException(FORBIDDEN, "Only this team's assigned manager can view its leave requests.");
        }
        return requests("r.team_id = ? AND r.status = 'PENDING'", teamId);
    }

    private List<LeaveRequest> requests(String condition, String value) {
        return db.query(
            """
            SELECT r.*, t.name AS team_name, u.display_name
            FROM team_leave_requests r
            JOIN teams t ON t.id = r.team_id
            JOIN users u ON u.id = r.user_id
            WHERE
            """ +
                condition +
                " ORDER BY r.requested_at DESC, r.id",
            (r, n) -> new LeaveRequest(r.getString("id"), r.getString("team_id"), r.getString("team_name"), r.getString("display_name"), r.getString("status"), r.getTimestamp("requested_at").toLocalDateTime()),
            value
        );
    }

    @Transactional
    public void submit(String email, String teamId) {
        List<String> accounts = db.query("SELECT id FROM users WHERE email = ? FOR UPDATE", (r, n) -> r.getString("id"), email);
        if (accounts.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "Sign in to request to leave your team.");
        }
        if (teamId == null || teamId.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose your team.");
        }
        List<String> players = db.query("SELECT id FROM players WHERE team_id = ? AND user_id = ?", (r, n) -> r.getString("id"), teamId, accounts.getFirst());
        if (players.isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "You are not linked to this team's roster.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM team_leave_requests WHERE user_id = ? AND team_id = ? AND status = 'PENDING'", Integer.class, accounts.getFirst(), teamId) > 0) {
            throw new ResponseStatusException(CONFLICT, "You already have a pending leave request for this team.");
        }
        db.update("INSERT INTO team_leave_requests (id, user_id, team_id, status, requested_at) VALUES (?, ?, ?, 'PENDING', ?)", UUID.randomUUID().toString(), accounts.getFirst(), teamId, LocalDateTime.now(ZoneOffset.UTC));
    }

    @Transactional
    public void decide(String managerEmail, String requestId, boolean approve) {
        List<RequestDetails> rows = db.query(
            """
            SELECT r.team_id, r.user_id, p.id AS player_id
            FROM team_leave_requests r
            LEFT JOIN players p ON p.team_id = r.team_id AND p.user_id = r.user_id
            WHERE r.id = ?
            """,
            (r, n) -> new RequestDetails(r.getString("team_id"), r.getString("user_id"), r.getString("player_id")),
            requestId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND, "Leave request not found.");
        }
        RequestDetails request = rows.getFirst();
        if (!league.isManagerOfTeam(managerEmail, request.teamId())) {
            throw new ResponseStatusException(FORBIDDEN, "Only this team's assigned manager can approve or deny its leave requests.");
        }
        if (db.update("UPDATE team_leave_requests SET status = ? WHERE id = ? AND status = 'PENDING'", approve ? "APPROVED" : "DENIED", requestId) == 0) {
            throw new ResponseStatusException(CONFLICT, "This leave request has already been decided. Refresh the list.");
        }
        if (approve && request.playerId() != null) {
            db.update("DELETE FROM players WHERE id = ? AND team_id = ? AND user_id = ?", request.playerId(), request.teamId(), request.userId());
        }
    }
}
