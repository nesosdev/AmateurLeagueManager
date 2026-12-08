package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TournamentJoinRequestService {

    public record Request(String id, String tournamentId, String tournamentName, String teamId, String teamName, String requestedBy, String status, LocalDateTime requestedAt) {}

    public record Decision(Boolean approve, String replaceTeamId) {
        boolean approved() {
            if (approve == null) {
                throw new ResponseStatusException(BAD_REQUEST, "Choose approve or deny.");
            }
            return approve;
        }
    }

    private record Details(String tournamentId, String teamId, String teamName, String userId) {}

    private final JdbcTemplate db;
    private final LeagueService league;
    private final TournamentService tournaments;
    private final NotificationService notifications;

    public TournamentJoinRequestService(JdbcTemplate db, LeagueService league, TournamentService tournaments, NotificationService notifications) {
        this.db = db;
        this.league = league;
        this.tournaments = tournaments;
        this.notifications = notifications;
    }

    public List<Request> forLeague(String leagueId, String email, boolean leagueCommissioner) {
        return db.query(
            """
            SELECT r.*, tr.name AS tournament_name, t.name AS team_name, u.display_name AS requester_name
            FROM tournament_join_requests r
            JOIN tournaments tr ON tr.id = r.tournament_id
            JOIN teams t ON t.id = r.team_id
            JOIN users u ON u.id = r.requested_by
            WHERE tr.league_id = ? AND (
                EXISTS (SELECT 1 FROM team_memberships m JOIN users manager ON manager.id = m.user_id WHERE m.team_id = r.team_id AND m.role = 'MANAGER' AND manager.email = ?)
                OR (r.status = 'PENDING' AND ? = TRUE)
                OR (r.status = 'PENDING' AND EXISTS (SELECT 1 FROM users owner WHERE owner.id = tr.commissioner_id AND owner.email = ?))
            )
            ORDER BY r.requested_at DESC, r.id
            """,
            (r, n) ->
                new Request(
                    r.getString("id"),
                    r.getString("tournament_id"),
                    r.getString("tournament_name"),
                    r.getString("team_id"),
                    r.getString("team_name"),
                    r.getString("requester_name"),
                    r.getString("status"),
                    r.getTimestamp("requested_at").toLocalDateTime()
                ),
            leagueId,
            email,
            leagueCommissioner,
            email
        );
    }

    public Request require(String requestId) {
        return db
            .query(
                "SELECT r.*, tr.name AS tournament_name, t.name AS team_name, u.display_name AS requester_name FROM tournament_join_requests r JOIN tournaments tr ON tr.id = r.tournament_id JOIN teams t ON t.id = r.team_id JOIN users u ON u.id = r.requested_by WHERE r.id = ?",
                (r, n) ->
                    new Request(
                        r.getString("id"),
                        r.getString("tournament_id"),
                        r.getString("tournament_name"),
                        r.getString("team_id"),
                        r.getString("team_name"),
                        r.getString("requester_name"),
                        r.getString("status"),
                        r.getTimestamp("requested_at").toLocalDateTime()
                    ),
                requestId
            )
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Tournament join request not found."));
    }

    @Transactional
    public void submit(String email, String tournamentId, String teamId) {
        if (teamId == null || teamId.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose a team.");
        }
        List<String> users = db.queryForList("SELECT id FROM users WHERE email = ? FOR UPDATE", String.class, email);
        if (users.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "Create and sign in to an account to request tournament entry.");
        }
        db.queryForList("SELECT id FROM tournaments WHERE id = ? FOR UPDATE", String.class, tournamentId);
        TournamentService.Tournament tournament = tournaments.require(tournamentId, email);
        if (!"APPROVED".equals(tournament.status())) {
            throw new ResponseStatusException(CONFLICT, "Only approved tournaments accept join requests.");
        }
        LeagueService.Team team = league.requireTeam(teamId);
        if (!tournament.leagueId().equals(team.leagueId())) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose a team in this tournament's league.");
        }
        if (!league.isManagerOfTeam(email, teamId)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the team's assigned manager can request tournament entry.");
        }
        if (tournament.teamIds().contains(teamId)) {
            throw new ResponseStatusException(CONFLICT, "This team is already in the tournament.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM tournament_join_requests WHERE tournament_id = ? AND team_id = ? AND status = 'PENDING'", Integer.class, tournamentId, teamId) > 0) {
            throw new ResponseStatusException(CONFLICT, "This team already has a pending request for this tournament.");
        }
        String requestId = UUID.randomUUID().toString();
        db.update("INSERT INTO tournament_join_requests (id, tournament_id, team_id, requested_by, status, requested_at) VALUES (?, ?, ?, ?, 'PENDING', ?)", requestId, tournamentId, teamId, users.getFirst(), LocalDateTime.now(ZoneOffset.UTC));
        List<String> reviewerIds = db.queryForList(
            "SELECT commissioner_id FROM tournaments WHERE id = ? AND commissioner_id IS NOT NULL UNION SELECT commissioner_id FROM leagues WHERE id = ? AND commissioner_id IS NOT NULL",
            String.class,
            tournamentId,
            tournament.leagueId()
        );
        reviewerIds
            .stream()
            .distinct()
            .forEach(id -> notifications.notifyUser(id, tournament.leagueId(), team.name() + " requested to join " + tournament.name() + ".", "#tournaments"));
    }

    @Transactional
    public void decide(TournamentService.Tournament tournament, String requestId, Decision decision) {
        db.queryForList("SELECT id FROM tournaments WHERE id = ? FOR UPDATE", String.class, tournament.id());
        List<String> currentTeamIds = db.queryForList("SELECT team_id FROM tournament_teams WHERE tournament_id = ? ORDER BY team_id", String.class, tournament.id());
        tournament = new TournamentService.Tournament(tournament.id(), tournament.leagueId(), tournament.name(), tournament.season(), tournament.commissioner(), tournament.status(), currentTeamIds, tournament.manageable());
        List<Details> details = db.query(
            """
            SELECT r.tournament_id, r.team_id, t.name AS team_name, r.requested_by
            FROM tournament_join_requests r
            JOIN teams t ON t.id = r.team_id
            WHERE r.id = ? AND r.status = 'PENDING'
            FOR UPDATE
            """,
            (r, n) -> new Details(r.getString("tournament_id"), r.getString("team_id"), r.getString("team_name"), r.getString("requested_by")),
            requestId
        );
        if (details.isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND, "Pending tournament request not found.");
        }
        Details request = details.getFirst();
        if (!tournament.id().equals(request.tournamentId())) {
            throw new ResponseStatusException(BAD_REQUEST, "This request belongs to another tournament.");
        }
        if (!"APPROVED".equals(tournament.status())) {
            throw new ResponseStatusException(CONFLICT, "Only approved tournaments can accept teams.");
        }
        if (decision.approved()) {
            if (tournament.teamIds().contains(request.teamId())) {
                throw new ResponseStatusException(CONFLICT, "This team is already in the tournament.");
            }
            List<String> teamIds = new ArrayList<>(tournament.teamIds());
            String replacedTeamId = null;
            if (teamIds.size() < 4) {
                teamIds.add(request.teamId());
            } else {
                if (decision.replaceTeamId() == null || !teamIds.contains(decision.replaceTeamId())) {
                    throw new ResponseStatusException(BAD_REQUEST, "Choose one of the current tournament teams to replace.");
                }
                replacedTeamId = decision.replaceTeamId();
                teamIds.set(teamIds.indexOf(replacedTeamId), request.teamId());
            }
            tournaments.update(tournament, new TournamentService.TournamentInput(tournament.name(), tournament.season(), teamIds));
            decision = new Decision(true, replacedTeamId);
        }
        if (db.update("UPDATE tournament_join_requests SET status = ? WHERE id = ? AND status = 'PENDING'", decision.approved() ? "APPROVED" : "DENIED", requestId) == 0) {
            throw new ResponseStatusException(CONFLICT, "This request has already been decided. Refresh the page.");
        }
        String result = decision.approved() ? "joined" : "was not selected for";
        notifications.notifyUser(request.userId(), tournament.leagueId(), request.teamName() + " " + result + " " + tournament.name() + ".", "#tournaments");
        if (decision.approved() && decision.replaceTeamId() != null) {
            notifications.notifyTeamManagers(decision.replaceTeamId(), tournament.leagueId(), "Your team was replaced in " + tournament.name() + " after a team entry request was approved. Its unplayed matches were cancelled.", "#tournaments");
        }
    }
}
