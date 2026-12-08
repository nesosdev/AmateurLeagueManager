package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TournamentService {

    public record Tournament(String id, String leagueId, String name, String season, String commissioner, String status, List<String> teamIds, boolean manageable) {}

    public record TournamentInput(String name, String season, List<String> teamIds) {}

    private record Row(String id, String leagueId, String name, String season, String commissioner, String commissionerEmail, String status) {}

    private static final int TEAMS = 4;

    private final JdbcTemplate db;
    private final LeagueService league;
    private final NotificationService notifications;

    public TournamentService(JdbcTemplate db, LeagueService league, NotificationService notifications) {
        this.db = db;
        this.league = league;
        this.notifications = notifications;
    }

    public List<Tournament> forLeague(String leagueId, String email, boolean leagueCommissioner) {
        return rows("t.league_id = ?", leagueId)
            .stream()
            .filter(row -> row.status().equals("APPROVED") || email.equals(row.commissionerEmail()) || (leagueCommissioner && row.status().equals("PENDING")))
            .map(row -> tournament(row, leagueCommissioner || email.equals(row.commissionerEmail())))
            .toList();
    }

    public Tournament require(String id, String email) {
        Row row = rows("t.id = ?", id)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Tournament not found."));
        return tournament(row, email.equals(row.commissionerEmail()) || league.isLeagueCommissioner(email, row.leagueId()));
    }

    private List<Row> rows(String condition, String value) {
        return db.query(
            """
            SELECT t.*, COALESCE(u.display_name, '') AS commissioner_name, u.email AS commissioner_email
            FROM tournaments t
            LEFT JOIN users u ON u.id = t.commissioner_id
            WHERE
            """ +
                condition +
                " ORDER BY t.created_at, t.name",
            (r, n) -> new Row(r.getString("id"), r.getString("league_id"), r.getString("name"), r.getString("season"), r.getString("commissioner_name"), r.getString("commissioner_email"), r.getString("status")),
            value
        );
    }

    private Tournament tournament(Row row, boolean manageable) {
        List<String> teamIds = db.queryForList("SELECT team_id FROM tournament_teams WHERE tournament_id = ? ORDER BY team_id", String.class, row.id());
        return new Tournament(row.id(), row.leagueId(), row.name(), row.season(), row.commissioner(), row.status(), teamIds, manageable);
    }

    @Transactional
    public void decide(Tournament tournament, boolean approve) {
        if (db.update("UPDATE tournaments SET status = ? WHERE id = ? AND status = 'PENDING'", approve ? "APPROVED" : "DENIED", tournament.id()) == 0) {
            throw new ResponseStatusException(CONFLICT, "This tournament has already been reviewed. Refresh the page.");
        }
        String message =
            tournament.name() +
            (approve ? (tournament.teamIds().size() == TEAMS ? " was approved. You can schedule its matches now." : " was approved. Fill all four team slots before scheduling matches.") : " was denied by the league commissioner.");
        db.queryForList("SELECT commissioner_id FROM tournaments WHERE id = ? AND commissioner_id IS NOT NULL", String.class, tournament.id()).forEach(userId -> notifications.notifyUser(userId, tournament.leagueId(), message, "#tournaments"));
    }

    @Transactional
    public void create(String leagueId, TournamentInput input, String email) {
        league.requireLeague(leagueId);
        String name = LeagueService.text(input.name(), "Tournament name", 60);
        String season = LeagueService.text(input.season(), "Season", 30);
        List<String> teamIds = Objects.requireNonNullElse(input.teamIds(), List.of());
        if (new HashSet<>(teamIds).size() != teamIds.size() || teamIds.size() > TEAMS || teamIds.stream().anyMatch(id -> !leagueId.equals(league.requireTeam(id).leagueId()))) {
            LeagueService.fail("Choose up to four different teams from this league.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM tournaments WHERE league_id = ? AND LOWER(name) = LOWER(?) AND status <> 'DENIED'", Integer.class, leagueId, name) > 0) {
            LeagueService.fail("This league already has a tournament with that name.");
        }
        String id = UUID.randomUUID().toString();
        String status = league.isLeagueCommissioner(email, leagueId) ? "APPROVED" : "PENDING";
        db.update("INSERT INTO tournaments (id, league_id, name, season, commissioner_id, status, created_at) SELECT ?, ?, ?, ?, id, ?, ? FROM users WHERE email = ?", id, leagueId, name, season, status, LocalDateTime.now(ZoneOffset.UTC), email);
        for (String teamId : teamIds) {
            db.update("INSERT INTO tournament_teams (tournament_id, team_id) VALUES (?, ?)", id, teamId);
        }
    }

    @Transactional
    public void update(Tournament tournament, TournamentInput input) {
        String name = LeagueService.text(input.name(), "Tournament name", 60);
        String season = LeagueService.text(input.season(), "Season", 30);
        List<String> teamIds = Objects.requireNonNullElse(input.teamIds(), List.of());
        if (new HashSet<>(teamIds).size() != teamIds.size() || teamIds.size() > TEAMS || teamIds.stream().anyMatch(id -> !tournament.leagueId().equals(league.requireTeam(id).leagueId()))) {
            LeagueService.fail("Choose up to four different teams from this league.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM tournaments WHERE league_id = ? AND id <> ? AND LOWER(name) = LOWER(?) AND status <> 'DENIED'", Integer.class, tournament.leagueId(), tournament.id(), name) > 0) {
            LeagueService.fail("This league already has a tournament with that name.");
        }

        List<String> removedTeamIds = db
            .queryForList("SELECT team_id FROM tournament_teams WHERE tournament_id = ?", String.class, tournament.id())
            .stream()
            .filter(id -> !teamIds.contains(id))
            .toList();
        if (!removedTeamIds.isEmpty()) {
            String placeholders = String.join(",", java.util.Collections.nCopies(removedTeamIds.size(), "?"));
            List<Object> parameters = new java.util.ArrayList<>();
            parameters.add(tournament.id());
            parameters.addAll(removedTeamIds);
            parameters.addAll(removedTeamIds);
            db.update("UPDATE games SET status = 'CANCELLED', home_score = NULL, away_score = NULL WHERE tournament_id = ? AND status <> 'FINAL' AND (home_id IN (" + placeholders + ") OR away_id IN (" + placeholders + "))", parameters.toArray());
            db.update(
                "UPDATE games SET status = 'CANCELLED', home_score = NULL, away_score = NULL WHERE tournament_id = ? AND phase = 'CHAMPIONSHIP' AND status <> 'FINAL' AND (home_id IN (" +
                    placeholders +
                    ") OR away_id IN (" +
                    placeholders +
                    ") OR EXISTS (SELECT 1 FROM games s WHERE s.tournament_id = games.tournament_id AND s.phase = 'SEMIFINAL' AND s.status = 'CANCELLED'))",
                parameters.toArray()
            );
        }

        db.update("UPDATE tournaments SET name = ?, season = ? WHERE id = ?", name, season, tournament.id());
        db.update("DELETE FROM tournament_teams WHERE tournament_id = ?", tournament.id());
        for (String teamId : teamIds) {
            db.update("INSERT INTO tournament_teams (tournament_id, team_id) VALUES (?, ?)", tournament.id(), teamId);
        }
    }
}
