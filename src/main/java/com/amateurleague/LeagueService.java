package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import io.swagger.v3.oas.annotations.media.Schema;
import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LeagueService {

    public record League(String id, String name, String sport, String season, String commissioner, int teamCount, boolean inviteOnly) {}

    public record LeagueInput(String name, String sport, String season) {}

    public record Team(String id, String name, String abbreviation, String color, String manager, @Schema(types = { "string", "null" }) String leagueId) {}

    public record Membership(String teamId, String teamName, String role) {}

    private record AccountIdentity(String id, String displayName) {}

    public record Player(String id, String teamId, String name, String position, int number) {}

    public record Game(
        String id,
        String leagueId,
        @Schema(types = { "string", "null" }) String tournamentId,
        String homeId,
        String awayId,
        String kickoff,
        String location,
        int week,
        String phase,
        String status,
        @Schema(types = { "integer", "null" }) Integer homeScore,
        @Schema(types = { "integer", "null" }) Integer awayScore
    ) {}

    public record Standing(String teamId, int played, int wins, int losses, int ties, int pointsFor, int pointsAgainst, double percentage) {}

    public record GameInput(
        String homeId,
        String awayId,
        String kickoff,
        String location,
        Integer week,
        String phase,
        String status,
        @Schema(types = { "integer", "null" }) Integer homeScore,
        @Schema(types = { "integer", "null" }) Integer awayScore
    ) {}

    public record TeamInput(String name, String abbreviation, String color, String manager) {}

    public record PlayerInput(String name, String position, Integer number) {}

    public record ScoreSubmission(
        String id,
        String gameId,
        String submittedBy,
        Integer submittedHomeScore,
        Integer submittedAwayScore,
        @Schema(types = { "integer", "null" }) Integer disputedHomeScore,
        @Schema(types = { "integer", "null" }) Integer disputedAwayScore,
        String status,
        LocalDateTime submittedAt,
        @Schema(types = { "string", "null" }) LocalDateTime confirmedAt,
        @Schema(types = { "string", "null" }) String resolvedBy
    ) {}

    public record ProfilePicture(ByteBuffer data, String contentType) {}

    private static final ZoneId LEAGUE_TIME = ZoneId.of("America/New_York");
    private final JdbcTemplate db;

    public LeagueService(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional
    public void saveProfilePicture(String username, byte[] image, String contentType) {
        if (contentType == null || !Set.of("image/jpeg", "image/png", "image/gif", "image/webp").contains(contentType)) {
            fail("Please upload a JPEG, PNG, GIF, or WebP image.");
        }
        if (image == null || image.length == 0) {
            fail("Please select an image.");
        }

        if (image.length > 5 * 1024 * 1024) {
            fail("Profile pictures must be smaller than 5 MB.");
        }

        if (!Set.of("image/jpeg", "image/png", "image/gif", "image/webp").contains(contentType)) {
            fail("Please upload a JPEG, PNG, GIF, or WebP image.");
        }

        int updated = db.update("UPDATE user_profiles SET profile_picture = ?, image_content_type = ? WHERE username = ?", image, contentType, username);

        if (updated == 0) {
            db.update("INSERT INTO user_profiles (username, profile_picture, image_content_type) VALUES (?, ?, ?)", username, image, contentType);
        }
    }

    public ProfilePicture getProfilePicture(String username) {
        List<ProfilePicture> pictures = db.query(
            "SELECT profile_picture, image_content_type FROM user_profiles WHERE username = ?",
            (r, n) -> new ProfilePicture(ByteBuffer.wrap(r.getBytes("profile_picture")), r.getString("image_content_type")),
            username
        );

        return pictures.stream().findFirst().orElse(null);
    }

    public static Team mapTeam(ResultSet r, int rowNum) throws SQLException {
        return new Team(r.getString("id"), r.getString("name"), r.getString("abbreviation"), r.getString("color"), r.getString("manager"), r.getString("league_id"));
    }

    public List<Team> teams() {
        return db.query("SELECT * FROM teams ORDER BY name", LeagueService::mapTeam);
    }

    public List<Team> teams(String leagueId) {
        return db.query("SELECT * FROM teams WHERE league_id = ? ORDER BY name", LeagueService::mapTeam, leagueId);
    }

    private List<League> queryLeagues(String where, Object... args) {
        return db.query(
            """
            SELECT l.*, COALESCE(u.display_name, '') AS commissioner_name, (SELECT COUNT(*) FROM teams t WHERE t.league_id = l.id) AS team_count
            FROM leagues l
            LEFT JOIN users u ON u.id = l.commissioner_id
            WHERE %s
            ORDER BY l.created_at, l.name
            """.formatted(where),
            (r, n) -> new League(r.getString("id"), r.getString("name"), r.getString("sport"), r.getString("season"), r.getString("commissioner_name"), r.getInt("team_count"), r.getBoolean("invite_only")),
            args
        );
    }

    public List<League> leagues(String email) {
        return queryLeagues(
            """
            NOT l.invite_only
            OR EXISTS (SELECT 1 FROM users v WHERE v.email = ? AND (v.commissioner OR v.id = l.commissioner_id))
            OR l.id IN (SELECT t.league_id FROM teams t JOIN team_memberships m ON m.team_id = t.id JOIN users v ON v.id = m.user_id WHERE v.email = ?)
            OR l.id IN (SELECT t.league_id FROM teams t JOIN players p ON p.team_id = t.id JOIN users v ON v.id = p.user_id WHERE v.email = ?)
            """,
            email,
            email,
            email
        );
    }

    public Optional<League> findLeague(String id) {
        return queryLeagues("l.id = ?", id).stream().findFirst();
    }

    public League firstLeague() {
        return queryLeagues("TRUE").getFirst();
    }

    public League requireLeague(String id) {
        return findLeague(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "League not found."));
    }

    public League leagueByInvite(String code) {
        return queryLeagues("l.invite_code = ?", code)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "This invite link isn't valid. Check it with the league commissioner."));
    }

    public String inviteCode(String leagueId) {
        return db.queryForObject("SELECT invite_code FROM leagues WHERE id = ?", String.class, leagueId);
    }

    public void setInviteOnly(String leagueId, boolean inviteOnly) {
        db.update("UPDATE leagues SET invite_only = ? WHERE id = ?", inviteOnly, leagueId);
    }

    @Transactional
    public League createLeague(LeagueInput input, String email) {
        String name = text(input.name(), "League name", 60);
        String sport = text(input.sport(), "Sport", 40);
        String season = text(input.season(), "Season", 30);
        if (db.queryForObject("SELECT COUNT(*) FROM leagues WHERE LOWER(name) = LOWER(?)", Integer.class, name) > 0) {
            fail("A league with that name already exists.");
        }
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO leagues (id, name, sport, season, commissioner_id, created_at) SELECT ?, ?, ?, ?, id, ? FROM users WHERE email = ?", id, name, sport, season, LocalDateTime.now(ZoneId.of("UTC")), email);
        return requireLeague(id);
    }

    public boolean isLeagueCommissioner(String email, String leagueId) {
        return isCommissioner(email) || db.queryForObject("SELECT COUNT(*) FROM leagues l JOIN users u ON u.id = l.commissioner_id WHERE l.id = ? AND u.email = ?", Integer.class, leagueId, email) > 0;
    }

    public List<Membership> memberships(String email) {
        return db.query(
            """
            SELECT t.id AS team_id, t.name AS team_name, tm.role
            FROM users u
            JOIN team_memberships tm ON tm.user_id = u.id
            JOIN teams t ON t.id = tm.team_id
            WHERE u.email = ?
            UNION
            SELECT t.id, t.name, 'PLAYER'
            FROM users u
            JOIN players p ON p.user_id = u.id
            JOIN teams t ON t.id = p.team_id
            WHERE u.email = ?
            ORDER BY role, team_name
            """,
            (r, n) -> new Membership(r.getString("team_id"), r.getString("team_name"), r.getString("role")),
            email,
            email
        );
    }

    public String displayName(String email) {
        return db.queryForList("SELECT display_name FROM users WHERE email = ?", String.class, email).stream().findFirst().orElse("");
    }

    @Transactional
    public void updateDisplayName(String email, String displayName) {
        String name = text(displayName, "Display name", 60);

        int updated = db.update(
            "UPDATE users SET display_name = ? WHERE email = ?",
            name,
            email
        );

        if (updated == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Account not found.");
        }
    }

    public boolean isCommissioner(String email) {
        return db.queryForObject("SELECT COUNT(*) FROM users WHERE email = ? AND commissioner", Integer.class, email) > 0;
    }

    public boolean isManagerOfTeam(String email, String teamId) {
        return (
            db.queryForObject(
                """
                SELECT COUNT(*)
                FROM users u
                JOIN team_memberships tm ON tm.user_id = u.id
                WHERE u.email = ?
                AND tm.team_id = ?
                AND tm.role = 'MANAGER'
                """,
                Integer.class,
                email,
                teamId
            ) > 0
        );
    }

    public List<Player> players() {
        return db.query("SELECT * FROM players ORDER BY jersey_number, name", (r, n) -> new Player(r.getString("id"), r.getString("team_id"), r.getString("name"), r.getString("position"), r.getInt("jersey_number")));
    }

    public List<Game> games(String leagueId) {
        return queryGames("league_id = ?", leagueId);
    }

    private List<Game> queryGames(String condition, String value) {
        return db.query("SELECT * FROM games WHERE " + condition + " ORDER BY kickoff, id", LeagueService::mapGame, value);
    }

    private static Game mapGame(ResultSet r, int rowNum) throws SQLException {
        return new Game(
            r.getString("id"),
            r.getString("league_id"),
            r.getString("tournament_id"),
            r.getString("home_id"),
            r.getString("away_id"),
            r.getString("kickoff"),
            r.getString("location"),
            r.getInt("week"),
            r.getString("phase"),
            r.getString("status"),
            r.getObject("home_score", Integer.class),
            r.getObject("away_score", Integer.class)
        );
    }

    public List<ScoreSubmission> scoreSubmissions(String leagueId) {
        return db.query("SELECT s.* FROM score_submissions s JOIN games g ON g.id = s.game_id WHERE g.league_id = ? ORDER BY s.submitted_at DESC", LeagueService::mapSubmission, leagueId);
    }

    private ScoreSubmission requireSubmission(String id) {
        List<ScoreSubmission> rows = db.query("SELECT * FROM score_submissions WHERE id = ?", LeagueService::mapSubmission, id);
        return rows
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Score submission not found."));
    }

    public String gameIdForSubmission(String submissionId) {
        return requireSubmission(submissionId).gameId();
    }

    private static ScoreSubmission mapSubmission(ResultSet r, int rowNum) throws SQLException {
        return new ScoreSubmission(
            r.getString("id"),
            r.getString("game_id"),
            r.getString("submitted_by"),
            r.getObject("submitted_home_score", Integer.class),
            r.getObject("submitted_away_score", Integer.class),
            r.getObject("disputed_home_score", Integer.class),
            r.getObject("disputed_away_score", Integer.class),
            r.getString("status"),
            r.getTimestamp("submitted_at").toLocalDateTime(),
            r.getTimestamp("confirmed_at") == null ? null : r.getTimestamp("confirmed_at").toLocalDateTime(),
            r.getString("resolved_by")
        );
    }

    public List<Standing> standings(String leagueId) {
        List<Game> games = games(leagueId);
        List<Standing> result = new ArrayList<>();
        for (Team team : teams(leagueId)) {
            int wins = 0;
            int losses = 0;
            int ties = 0;
            int pf = 0;
            int pa = 0;
            for (Game game : games) {
                if (!game.phase().equals("REGULAR") || !game.status().equals("FINAL")) {
                    continue;
                }
                if (!game.homeId().equals(team.id()) && !game.awayId().equals(team.id())) {
                    continue;
                }
                int own = game.homeId().equals(team.id()) ? game.homeScore() : game.awayScore();
                int other = game.homeId().equals(team.id()) ? game.awayScore() : game.homeScore();
                pf += own;
                pa += other;
                if (own > other) {
                    wins++;
                } else if (own < other) {
                    losses++;
                } else {
                    ties++;
                }
            }
            int played = wins + losses + ties;
            result.add(new Standing(team.id(), played, wins, losses, ties, pf, pa, played == 0 ? 0 : (wins + ties * 0.5) / played));
        }
        result.sort(
            Comparator.comparingDouble(Standing::percentage)
                .reversed()
                .thenComparing(Comparator.comparingInt((Standing s) -> s.pointsFor() - s.pointsAgainst()).reversed())
                .thenComparing(Standing::teamId)
        );
        return result;
    }

    public Team requireTeam(String id) {
        return db
            .query("SELECT * FROM teams WHERE id = ?", LeagueService::mapTeam, id)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Team not found."));
    }

    public Game requireGame(String id) {
        return queryGames("id = ?", id)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Game not found."));
    }

    @Transactional
    public void submitScore(String gameId, String username, String teamId, Integer homeScore, Integer awayScore) {
        Game game = requireGame(gameId);

        // Checks the manager belongs to one of the teams playing
        if (!game.homeId().equals(teamId) && !game.awayId().equals(teamId)) {
            fail("You can only submit scores for games involving your team.");
        }

        // Checks game has started
        LocalDateTime kickoff = LocalDateTime.parse(game.kickoff());
        if (LocalDateTime.now(LEAGUE_TIME).isBefore(kickoff)) {
            fail("You cannot submit a score before the game starts.");
        }
        // Validate the scores
        if (homeScore == null || awayScore == null || homeScore < 0 || awayScore < 0 || homeScore > 200 || awayScore > 200) {
            fail("Scores must be whole numbers between 0 and 200.");
        }
        // Checks for winner
        if (!game.phase().equals("REGULAR") && homeScore.equals(awayScore)) {
            fail("Tournament games must have a winner.");
        }
        // Checks if the game has already been finalized
        if (game.status().equals("FINAL")) {
            fail("This game already has an official result.");
        }

        // Prevents multiple pending or disputed submissions of the same game
        Integer existing = db.queryForObject("SELECT COUNT(*) FROM score_submissions WHERE game_id = ? AND status IN ('PENDING', 'DISPUTED')", Integer.class, gameId);

        if (existing != null && existing > 0) {
            fail("This game already has a pending or disputed score submission.");
        }

        db.update(
            "INSERT INTO score_submissions (id, game_id, submitted_by, submitted_home_score, submitted_away_score, status, submitted_at) VALUES (?, ?, ?, ?, ?, 'PENDING', ?)",
            UUID.randomUUID().toString(),
            gameId,
            username,
            homeScore,
            awayScore,
            LocalDateTime.now(LEAGUE_TIME)
        );
    }

    @Transactional
    public void respondToScore(String submissionId, String username, String teamId, boolean confirm, Integer disputedHomeScore, Integer disputedAwayScore) {
        ScoreSubmission submission = requireSubmission(submissionId);

        Game game = requireGame(submission.gameId());

        // Only the opposing team's manager can respond.
        if (!game.homeId().equals(teamId) && !game.awayId().equals(teamId)) {
            fail("You are not part of this game.");
        }

        if (!isManagerOfTeam(username, teamId)) {
            fail("Only your team's manager can respond.");
        }
        if (submission.submittedBy().equalsIgnoreCase(username)) {
            fail("You cannot respond to your own score submission.");
        }

        if (!submission.status().equals("PENDING")) {
            fail("This score submission is no longer pending.");
        }
        if (confirm) {
            db.update("UPDATE score_submissions SET status = 'CONFIRMED', confirmed_at = ? WHERE id = ?", LocalDateTime.now(LEAGUE_TIME), submissionId);

            db.update("UPDATE games SET status = 'FINAL', home_score = ?, away_score = ? WHERE id = ?", submission.submittedHomeScore(), submission.submittedAwayScore(), submission.gameId());
        } else {
            if (disputedHomeScore == null || disputedAwayScore == null || disputedHomeScore < 0 || disputedAwayScore < 0 || disputedHomeScore > 200 || disputedAwayScore > 200) {
                fail("Disputed scores must be between 0 and 200.");
            }

            if (!game.phase().equals("REGULAR") && disputedHomeScore.equals(disputedAwayScore)) {
                fail("Tournament games must have a winner.");
            }

            db.update("UPDATE score_submissions SET status = 'DISPUTED', disputed_home_score = ?, disputed_away_score = ? WHERE id = ?", disputedHomeScore, disputedAwayScore, submissionId);
        }
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void autoConfirmExpiredSubmissions() {
        LocalDateTime deadline = LocalDateTime.now(LEAGUE_TIME).minusHours(24);

        List<ScoreSubmission> expired = db.query("SELECT * FROM score_submissions WHERE status = 'PENDING' AND submitted_at <= ?", LeagueService::mapSubmission, deadline);

        for (ScoreSubmission submission : expired) {
            db.update("UPDATE games SET status = 'FINAL', home_score = ?, away_score = ? WHERE id = ? AND status = 'SCHEDULED'", submission.submittedHomeScore(), submission.submittedAwayScore(), submission.gameId());

            db.update("UPDATE score_submissions SET status = 'CONFIRMED', confirmed_at = ? WHERE id = ? AND status = 'PENDING'", LocalDateTime.now(LEAGUE_TIME), submission.id());
        }
    }

    @Transactional
    public void resolveDisputedScore(String submissionId, String commissioner, Integer homeScore, Integer awayScore) {
        ScoreSubmission submission = requireSubmission(submissionId);

        if (!submission.status().equals("DISPUTED")) {
            fail("Only disputed scores can be resolved.");
        }

        Game game = requireGame(submission.gameId());

        if (homeScore == null || awayScore == null || homeScore < 0 || awayScore < 0 || homeScore > 200 || awayScore > 200) {
            fail("Scores must be whole numbers between 0 and 200.");
        }

        if (!game.phase().equals("REGULAR") && homeScore.equals(awayScore)) {
            fail("Tournament games must have a winner.");
        }

        db.update("UPDATE games SET status = 'FINAL', home_score = ?, away_score = ? WHERE id = ?", homeScore, awayScore, game.id());

        db.update("UPDATE score_submissions SET status = 'RESOLVED', confirmed_at = ?, resolved_by = ? WHERE id = ?", LocalDateTime.now(LEAGUE_TIME), commissioner, submissionId);
    }

    @Transactional
    public String createTeam(String leagueId, TeamInput input) {
        String name = text(input.name(), "Team name", 60);
        String abbreviation = text(input.abbreviation(), "Abbreviation", 3).toUpperCase(Locale.ROOT);
        if (!abbreviation.matches("[A-Z]{2,3}")) {
            fail("Use two or three letters for the abbreviation.");
        }
        if (input.color() == null || !input.color().matches("#[0-9a-fA-F]{6}")) {
            fail("Choose a valid team color.");
        }
        if (
            teams()
                .stream()
                .anyMatch(t -> t.name().equalsIgnoreCase(name))
        ) {
            fail("A team with that name already exists.");
        }
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO teams (id, name, abbreviation, color, manager, league_id) VALUES (?, ?, ?, ?, ?, ?)", id, name, abbreviation, input.color(), text(input.manager(), "Manager", 60), leagueId);
        return id;
    }

    @Transactional
    public Team createManagedTeam(TeamInput input, String email) {
        String id = createTeam(null, new TeamInput(input.name(), input.abbreviation(), input.color(), displayName(email)));
        assignTeamManager(id, email);
        return requireTeam(id);
    }

    @Transactional
    public void updateTeam(String id, TeamInput input) {
        // Checks the team exists
        requireTeam(id);

        // Validate the team details
        String name = text(input.name(), "Team name", 60);
        String abbreviation = text(input.abbreviation(), "Abbreviation", 3).toUpperCase(Locale.ROOT);
        if (!abbreviation.matches("[A-Z]{2,3}")) {
            fail("Use two or three letters for the abbreviation.");
        }
        if (input.color() == null || !input.color().matches("#[0-9a-fA-F]{6}")) {
            fail("Choose a valid team color.");
        }
        // Prevents taking another team's name, but lets the team keep its own
        if (
            teams()
                .stream()
                .anyMatch(t -> !t.id().equals(id) && t.name().equalsIgnoreCase(name))
        ) {
            fail("A team with that name already exists.");
        }

        // The team id never changes, so its players and games stay attached
        // The manager is left alone because it is changed by assigning a manager account
        db.update("UPDATE teams SET name = ?, abbreviation = ?, color = ? WHERE id = ?", name, abbreviation, input.color(), id);
    }

    @Transactional
    public void addPlayer(String teamId, PlayerInput input) {
        requireTeam(teamId);
        String name = text(input.name(), "Player name", 60);
        String position = text(input.position(), "Position", 30);
        if (!position.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} /+.-]{0,29}")) {
            fail("Position may contain letters, numbers, spaces, slashes, plus signs, periods, or hyphens.");
        }
        if (input.number() == null || input.number() < 0 || input.number() > 99) {
            fail("Jersey number must be between 0 and 99.");
        }
        if (
            players()
                .stream()
                .anyMatch(p -> p.teamId().equals(teamId) && p.number() == input.number())
        ) {
            fail("That jersey number is already on this roster.");
        }
        db.update("INSERT INTO players (id, team_id, name, position, jersey_number) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID().toString(), teamId, name, position, input.number());
    }

    public void removePlayer(String teamId, String playerId) {
        if (db.update("DELETE FROM players WHERE id = ? AND team_id = ?", playerId, teamId) == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Player not found.");
        }
    }

    @Transactional
    public void linkPlayerAccount(String teamId, String playerId, String email) {
        String normalizedEmail = Objects.toString(email, "").trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            fail("Enter the account email address.");
        }
        Integer accountExists = db.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, normalizedEmail);
        if (accountExists == null || accountExists == 0) {
            fail("No account exists for that email address.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM players WHERE user_id = (SELECT id FROM users WHERE email = ?) AND id <> ?", Integer.class, normalizedEmail, playerId) > 0) {
            fail("That account is already linked to another roster entry.");
        }
        if (db.update("UPDATE players SET user_id = (SELECT id FROM users WHERE email = ?) WHERE id = ? AND team_id = ?", normalizedEmail, playerId, teamId) == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Roster entry not found.");
        }
    }

    @Transactional
    public void assignTeamManager(String teamId, String email) {
        requireTeam(teamId);
        String normalizedEmail = Objects.toString(email, "").trim().toLowerCase(Locale.ROOT);
        List<AccountIdentity> accounts = db.query("SELECT id, display_name FROM users WHERE email = ?", (rs, row) -> new AccountIdentity(rs.getString("id"), rs.getString("display_name")), normalizedEmail);
        if (accounts.isEmpty()) {
            fail("No account exists for that email address.");
        }
        AccountIdentity account = accounts.getFirst();
        db.update("DELETE FROM team_memberships WHERE team_id = ? AND role = 'MANAGER'", teamId);
        db.update("MERGE INTO team_memberships (id, user_id, team_id, role, created_at) KEY (user_id, team_id) VALUES (?, ?, ?, 'MANAGER', ?)", UUID.randomUUID().toString(), account.id(), teamId, LocalDateTime.now(ZoneId.of("UTC")));
        db.update("UPDATE teams SET manager = ? WHERE id = ?", account.displayName(), teamId);
    }

    @Transactional
    public void saveGame(String leagueId, String tournamentId, String id, GameInput input) {
        if (!leagueId.equals(requireTeam(input.homeId()).leagueId()) || !leagueId.equals(requireTeam(input.awayId()).leagueId())) {
            fail("Both teams must be in this league.");
        }
        if (input.homeId().equals(input.awayId())) {
            fail("Choose two different teams.");
        }
        String kickoff = text(input.kickoff(), "Kickoff", 30);
        try {
            LocalDateTime.parse(kickoff);
        } catch (Exception e) {
            fail("Enter a valid date and time.");
        }
        String location = text(input.location(), "Location", 100);
        if (input.week() == null || input.week() < 1 || input.week() > 30) {
            fail("Week must be between 1 and 30.");
        }
        if (!Set.of("REGULAR", "SEMIFINAL", "CHAMPIONSHIP").contains(Objects.toString(input.phase(), ""))) {
            fail("Choose a valid competition stage.");
        }
        if (input.phase().equals("REGULAR") != (tournamentId == null)) {
            fail(tournamentId == null ? "Schedule semifinals and championships from the tournament." : "Tournament matches are semifinals or a championship.");
        }
        if (tournamentId != null) {
            requireTournamentTeams(tournamentId, input.homeId(), input.awayId());
        }
        if (!Set.of("SCHEDULED", "FINAL", "POSTPONED", "CANCELLED").contains(Objects.toString(input.status(), ""))) {
            fail("Choose a valid game status.");
        }
        Integer home = null;
        Integer away = null;
        if (input.status().equals("FINAL")) {
            home = input.homeScore();
            away = input.awayScore();
            if (home == null || away == null || home < 0 || away < 0 || home > 200 || away > 200) {
                fail("Final scores must be whole numbers between 0 and 200.");
            }
            if (!input.phase().equals("REGULAR") && home.equals(away)) {
                fail("Tournament games must have a winner.");
            }
        }
        List<Game> proposed = new ArrayList<>(
            games(leagueId)
                .stream()
                .filter(g -> !g.id().equals(id) && Objects.equals(g.tournamentId(), tournamentId))
                .toList()
        );
        proposed.add(new Game(id == null ? "new" : id, leagueId, tournamentId, input.homeId(), input.awayId(), kickoff, location, input.week(), input.phase(), input.status(), home, away));
        validateTournament(proposed);
        if (id == null) {
            db.update(
                "INSERT INTO games (id, league_id, tournament_id, home_id, away_id, kickoff, location, week, phase, status, home_score, away_score) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(),
                leagueId,
                tournamentId,
                input.homeId(),
                input.awayId(),
                kickoff,
                location,
                input.week(),
                input.phase(),
                input.status(),
                home,
                away
            );
            return;
        }
        int updated = db.update(
            "UPDATE games SET home_id=?, away_id=?, kickoff=?, location=?, week=?, phase=?, status=?, home_score=?, away_score=? WHERE id=?",
            input.homeId(),
            input.awayId(),
            kickoff,
            location,
            input.week(),
            input.phase(),
            input.status(),
            home,
            away,
            id
        );
        if (updated == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Game not found.");
        }
    }

    private void requireTournamentTeams(String tournamentId, String homeId, String awayId) {
        if (db.queryForObject("SELECT COUNT(*) FROM tournaments WHERE id = ? AND status = 'APPROVED'", Integer.class, tournamentId) == 0) {
            fail("Matches can be scheduled once the league commissioner approves the tournament.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM tournament_teams WHERE tournament_id = ?", Integer.class, tournamentId) < 4) {
            fail("Fill all four tournament slots before scheduling matches.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM tournament_teams WHERE tournament_id = ? AND team_id IN (?, ?)", Integer.class, tournamentId, homeId, awayId) < 2) {
            fail("Both teams must be in this tournament.");
        }
    }

    private void validateTournament(List<Game> proposed) {
        List<Game> semifinals = proposed
            .stream()
            .filter(g -> g.phase().equals("SEMIFINAL") && !g.status().equals("CANCELLED"))
            .toList();
        List<Game> championships = proposed
            .stream()
            .filter(g -> g.phase().equals("CHAMPIONSHIP") && !g.status().equals("CANCELLED"))
            .toList();
        if (semifinals.size() > 2 || championships.size() > 1) {
            fail("A tournament has two semifinals and one championship. Edit an existing game instead.");
        }
        Set<String> entrants = new HashSet<>();
        for (Game g : semifinals) {
            if (!entrants.add(g.homeId()) || !entrants.add(g.awayId())) {
                fail("A team can only appear in one semifinal.");
            }
        }
        if (!championships.isEmpty()) {
            if (semifinals.size() != 2 || semifinals.stream().anyMatch(g -> !g.status().equals("FINAL"))) {
                fail("Finalize both semifinals before scheduling the championship.");
            }
            Set<String> winners = new HashSet<>();
            for (Game g : semifinals) {
                winners.add(g.homeScore() > g.awayScore() ? g.homeId() : g.awayId());
            }
            Game finalGame = championships.getFirst();
            if (!winners.equals(Set.of(finalGame.homeId(), finalGame.awayId()))) {
                fail("The championship must feature the two semifinal winners. Cancel the championship before changing a semifinal winner.");
            }
            if (semifinals.stream().anyMatch(g -> !LocalDateTime.parse(g.kickoff()).isBefore(LocalDateTime.parse(finalGame.kickoff())))) {
                fail("The championship must start after both semifinals.");
            }
        }
    }

    static String text(String value, String label, int max) {
        if (value == null || value.isBlank() || value.strip().length() > max) {
            fail(label + " is required (maximum " + max + " characters).");
        }
        return value.strip();
    }

    static void fail(String message) {
        throw new ResponseStatusException(BAD_REQUEST, message);
    }
}
