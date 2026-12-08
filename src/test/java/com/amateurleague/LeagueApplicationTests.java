package com.amateurleague;

import static org.junit.jupiter.api.Assertions.*;

import java.net.*;
import java.net.http.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = { "spring.datasource.url=jdbc:h2:mem:league-tests;DB_CLOSE_DELAY=-1", "server.address=127.0.0.1" })
class LeagueApplicationTests {

    @Value("${local.server.port}")
    int port;

    @Autowired
    LeagueService league;

    @Autowired
    JdbcTemplate db;

    @Autowired
    DemoData demo;

    private final JsonMapper json = new JsonMapper();
    private HttpClient client;
    private String csrf;

    @BeforeEach
    void reset() {
        db.update("DELETE FROM notifications");
        db.update("DELETE FROM team_join_requests");
        db.update("DELETE FROM league_requests");
        db.update("DELETE FROM team_memberships");
        db.update("DELETE FROM score_submissions");
        db.update("DELETE FROM games");
        db.update("DELETE FROM tournament_teams");
        db.update("DELETE FROM tournaments");
        db.update("DELETE FROM players");
        db.update("DELETE FROM teams");
        db.update("DELETE FROM leagues");
        db.update("DELETE FROM users");
        demo.run();
        client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    HttpResponse<String> request(String method, String path, String body, String contentType, boolean token) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (token) {
            builder.header("X-CSRF-TOKEN", csrf);
        }
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return client.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    JsonNode getSession() throws Exception {
        JsonNode result = json.readTree(request("GET", "/api/session", null, null, false).body());
        csrf = result.get("csrf").asString();
        return result;
    }

    void login(String email) throws Exception {
        getSession();
        var response = request("POST", "/api/login", "username=" + email + "&password=neighborhood-demo", "application/x-www-form-urlencoded", true);
        assertEquals(204, response.statusCode());
        assertEquals(email, getSession().get("username").asString());
    }

    void logout() throws Exception {
        assertEquals(204, request("POST", "/api/logout", null, null, true).statusCode());
    }

    void account(String email) {
        db.update("INSERT INTO users (id, email, display_name, password_hash, commissioner, created_at) VALUES (?, ?, 'Test', ?, FALSE, CURRENT_TIMESTAMP)", email, email, new BCryptPasswordEncoder().encode("neighborhood-demo"));
    }

    JsonNode membership() throws Exception {
        JsonNode memberships = getSession().get("memberships");
        assertEquals(1, memberships.size());
        return memberships.get(0);
    }

    HttpResponse<String> post(String path, Object input) throws Exception {
        return request("POST", "/api" + path, json.writeValueAsString(input), "application/json", true);
    }

    JsonNode state(String leagueId) throws Exception {
        return json.readTree(request("GET", "/api/state?league=" + leagueId, null, null, false).body());
    }

    String createLeague(String name) throws Exception {
        var response = post("/leagues", Map.of("name", name, "sport", "Soccer", "season", "Spring 2027"));
        assertEquals(200, response.statusCode());
        return json.readTree(response.body()).get("id").asString();
    }

    LeagueService.GameInput game(String home, String away, String stage, String state, Integer hs, Integer as) {
        return new LeagueService.GameInput(home, away, "2026-11-21T18:00", "Test field", 8, stage, state, hs, as);
    }

    @Test
    void publicCanReadButCannotWriteAndCsrfIsRequired() throws Exception {
        assertEquals(200, request("GET", "/", null, null, false).statusCode());
        assertEquals(200, request("GET", "/api/state", null, null, false).statusCode());
        getSession();
        assertEquals(401, post("/leagues/oakwood/games", game("wolves", "bears", "REGULAR", "SCHEDULED", null, null)).statusCode());
        login("rudra@example.com");
        assertEquals(403, request("POST", "/api/leagues/oakwood/games", "{}", "application/json", false).statusCode());
    }

    void joinAccounts() {
        String hash = new BCryptPasswordEncoder().encode("neighborhood-demo");
        for (String name : new String[] { "participant", "manager", "other" }) {
            db.update("INSERT INTO users (id, email, display_name, password_hash, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)", name, name + "@example.com", name, hash);
        }
        league.assignTeamManager("tigers", "manager@example.com");
    }

    @Test
    void participantsSendPrivateRequestsAndAssignedManagersReceiveThem() throws Exception {
        joinAccounts();
        getSession();
        assertEquals(401, request("GET", "/api/join-requests", null, null, false).statusCode());
        assertEquals(401, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        login("participant@example.com");
        assertEquals(403, request("POST", "/api/join-requests", "{\"teamId\":\"tigers\"}", "application/json", false).statusCode());
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers", "userId", "other", "status", "APPROVED")).statusCode());
        JsonNode history = json.readTree(request("GET", "/api/join-requests", null, null, false).body());
        assertEquals(1, history.size());
        assertEquals("PENDING", history.get(0).get("status").asString());
        assertEquals("participant", history.get(0).get("participantName").asString());
        assertEquals(409, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        assertEquals(403, request("GET", "/api/teams/tigers/join-requests", null, null, false).statusCode());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM team_memberships WHERE user_id = 'participant'", Integer.class));
        login("other@example.com");
        assertEquals(0, json.readTree(request("GET", "/api/join-requests", null, null, false).body()).size());
        assertEquals(403, request("GET", "/api/teams/tigers/join-requests", null, null, false).statusCode());
        login("manager@example.com");
        JsonNode inbox = json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body());
        assertEquals(history, inbox);
        // Delivery follows the team's current manager, including after reassignment.
        league.assignTeamManager("tigers", "other@example.com");
        assertEquals(403, request("GET", "/api/teams/tigers/join-requests", null, null, false).statusCode());
        login("other@example.com");
        assertEquals(1, json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body()).size());
    }

    @Test
    void joinHistoryPreservesDecisionsAndAllowsAnotherRequestAfterDenial() throws Exception {
        joinAccounts();
        login("participant@example.com");
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        // US-14 supplies the decision endpoint; exercise stored decisions without adding it here.
        db.update("UPDATE team_join_requests SET status = 'DENIED'");
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        db.update("UPDATE team_join_requests SET status = 'APPROVED' WHERE status = 'PENDING'");
        var history = json.readTree(request("GET", "/api/join-requests", null, null, false).body());
        assertEquals(2, history.size());
        assertEquals("APPROVED", history.get(0).get("status").asString());
        assertEquals("DENIED", history.get(1).get("status").asString());
        login("manager@example.com");
        assertEquals(0, json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body()).size());
    }

    @Test
    void managersApproveOrDenyJoinRequestsForTheirOwnTeam() throws Exception {
        joinAccounts();
        login("participant@example.com");
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        String first = json
            .readTree(request("GET", "/api/join-requests", null, null, false).body())
            .get(0)
            .get("id")
            .asString();
        assertEquals(403, post("/join-requests/" + first + "/decision", Map.of("approve", true, "position", "WR", "number", 88)).statusCode());
        login("rudra@example.com");
        assertEquals(403, post("/join-requests/" + first + "/decision", Map.of("approve", false)).statusCode());
        login("manager@example.com");
        assertEquals(404, post("/join-requests/missing/decision", Map.of("approve", false)).statusCode());
        assertEquals(200, post("/join-requests/" + first + "/decision", Map.of("approve", false)).statusCode());
        assertEquals(0, json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body()).size());
        assertEquals(409, post("/join-requests/" + first + "/decision", Map.of("approve", true, "position", "WR", "number", 88)).statusCode());
        login("participant@example.com");
        assertEquals("Riverside Tigers declined your request to join.", getSession().get("notifications").get(0).get("message").asString());
        assertEquals(
            "DENIED",
            json
                .readTree(request("GET", "/api/join-requests", null, null, false).body())
                .get(0)
                .get("status")
                .asString()
        );
        assertTrue(getSession().get("memberships").isEmpty());
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        login("manager@example.com");
        JsonNode inbox = json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body());
        assertEquals(1, inbox.size());
        String second = inbox.get(0).get("id").asString();
        assertEquals(400, post("/join-requests/" + second + "/decision", Map.of("approve", true, "position", "WR")).statusCode());
        assertEquals(400, post("/join-requests/" + second + "/decision", Map.of("approve", true, "position", "WR", "number", 7)).statusCode());
        assertEquals(1, json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body()).size());
        assertEquals(200, post("/join-requests/" + second + "/decision", Map.of("approve", true, "position", "WR", "number", 88)).statusCode());
        assertEquals(0, json.readTree(request("GET", "/api/teams/tigers/join-requests", null, null, false).body()).size());
        var added = league
            .players()
            .stream()
            .filter(p -> p.teamId().equals("tigers") && p.number() == 88)
            .findFirst()
            .orElseThrow();
        assertEquals("participant", added.name());
        assertEquals("WR", added.position());
        login("participant@example.com");
        JsonNode history = json.readTree(request("GET", "/api/join-requests", null, null, false).body());
        assertEquals(2, history.size());
        assertTrue(history.toString().contains("APPROVED"));
        assertEquals("tigers", membership().get("teamId").asString());
        assertEquals("PLAYER", membership().get("role").asString());
        league.assignTeamManager("bears", "other@example.com");
        assertEquals(201, post("/join-requests", Map.of("teamId", "bears")).statusCode());
        login("other@example.com");
        String third = json
            .readTree(request("GET", "/api/teams/bears/join-requests", null, null, false).body())
            .get(0)
            .get("id")
            .asString();
        assertEquals(409, post("/join-requests/" + third + "/decision", Map.of("approve", true, "position", "QB", "number", 90)).statusCode());
        assertEquals(1, json.readTree(request("GET", "/api/teams/bears/join-requests", null, null, false).body()).size());
        assertEquals(200, post("/join-requests/" + third + "/decision", Map.of("approve", false)).statusCode());
    }

    @Test
    void joinRequestsRejectMissingTeamsUnmanagedTeamsAndExistingMembers() throws Exception {
        joinAccounts();
        login("participant@example.com");
        assertEquals(400, post("/join-requests", Map.of()).statusCode());
        assertEquals(404, post("/join-requests", Map.of("teamId", "missing")).statusCode());
        assertEquals(409, post("/join-requests", Map.of("teamId", "falcons")).statusCode());
        var available = json.readTree(request("GET", "/api/join-requests/teams", null, null, false).body());
        assertEquals(5, available.size());
        assertTrue(available.toString().contains("tigers"));
        assertFalse(available.toString().contains("falcons"));
        db.update("INSERT INTO team_memberships VALUES ('membership', 'participant', 'tigers', 'PLAYER', CURRENT_TIMESTAMP)");
        assertEquals(409, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        db.update("DELETE FROM team_memberships WHERE id = 'membership'");
        String playerId = league
            .players()
            .stream()
            .filter(player -> player.teamId().equals("tigers"))
            .findFirst()
            .orElseThrow()
            .id();
        league.linkPlayerAccount("tigers", playerId, "participant@example.com");
        assertEquals(409, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
        var remaining = json.readTree(request("GET", "/api/join-requests/teams", null, null, false).body());
        assertEquals(4, remaining.size());
        assertFalse(remaining.toString().contains("tigers"));
        login("rudra@example.com");
        assertEquals(409, post("/join-requests", Map.of("teamId", "wolves")).statusCode());
        assertEquals(201, post("/join-requests", Map.of("teamId", "tigers")).statusCode());
    }

    @Test
    void allFiveDevelopersAreCommissionersWhoManageTheirTeams() throws Exception {
        String[][] developers = { { "rudra", "wolves" }, { "ryan", "bears" }, { "lucas", "hawks" }, { "nebojsa", "tigers" }, { "kiara", "mustangs" } };
        for (String[] developer : developers) {
            login(developer[0] + "@example.com");
            assertTrue(getSession().get("commissioner").asBoolean());
            assertEquals(developer[1], membership().get("teamId").asString());
            assertEquals("MANAGER", membership().get("role").asString());
            logout();
        }
    }

    @Test
    void rolesComeFromMembershipsAndAreEnforcedOnServer() throws Exception {
        account("manager@test.local");
        account("player@test.local");
        login("rudra@example.com");
        var wolves = league
            .players()
            .stream()
            .filter(p -> p.teamId().equals("wolves"))
            .toList();
        var assign = json.writeValueAsString(Map.of("email", "manager@test.local"));
        assertEquals(200, request("PUT", "/api/teams/wolves/manager", assign, "application/json", true).statusCode());
        assertEquals(200, post("/teams/wolves/players/" + wolves.get(0).id() + "/account", Map.of("email", "player@test.local")).statusCode());
        assertEquals(400, post("/teams/wolves/players/" + wolves.get(1).id() + "/account", Map.of("email", "player@test.local")).statusCode());
        assertTrue(getSession().get("memberships").isEmpty());
        assertEquals(200, post("/teams/wolves/players", Map.of("name", "Commissioner Pick", "position", "QB", "number", 97)).statusCode());
        logout();

        login("manager@test.local");
        assertFalse(getSession().get("commissioner").asBoolean());
        assertEquals("wolves", membership().get("teamId").asString());
        assertEquals("MANAGER", membership().get("role").asString());
        assertEquals(403, post("/leagues/oakwood/games", game("wolves", "bears", "REGULAR", "SCHEDULED", null, null)).statusCode());
        assertEquals(403, post("/teams/bears/players", Map.of("name", "Test Player", "position", "QB", "number", 99)).statusCode());
        assertEquals(200, post("/teams/wolves/players", Map.of("name", "Test Player", "position", "QB", "number", 99)).statusCode());
        assertEquals(403, request("PUT", "/api/teams/wolves/manager", assign, "application/json", true).statusCode());
        var bears = league
            .players()
            .stream()
            .filter(p -> p.teamId().equals("bears"))
            .findFirst()
            .orElseThrow();
        assertEquals(403, post("/teams/bears/players/" + bears.id() + "/account", Map.of("email", "player@test.local")).statusCode());
        assertEquals(200, post("/games/week6-0/scores", Map.of("homeScore", 21, "awayScore", 14)).statusCode());
        assertEquals(403, post("/games/week6-1/scores", Map.of("homeScore", 21, "awayScore", 14)).statusCode());
        logout();

        login("player@test.local");
        assertFalse(getSession().get("commissioner").asBoolean());
        assertEquals("wolves", membership().get("teamId").asString());
        assertEquals("PLAYER", membership().get("role").asString());
        assertEquals(403, post("/teams/wolves/players", Map.of("name", "Another Player", "position", "QB", "number", 98)).statusCode());
    }

    @Test
    void anyAccountCanCreateATeamAndBecomesItsManager() throws Exception {
        var team = Map.of("name", "Test Owls", "abbreviation", "TO", "color", "#123456", "manager", "");
        getSession();
        assertEquals(401, post("/teams", team).statusCode());
        account("captain@test.local");
        login("captain@test.local");
        var response = post("/teams", team);
        assertEquals(200, response.statusCode());
        var created = league.requireTeam(json.readTree(response.body()).get("id").asString());
        assertEquals("Test Owls", created.name());
        assertEquals("Test", created.manager());
        assertNull(created.leagueId());
        assertEquals(created.id(), membership().get("teamId").asString());
        assertEquals("MANAGER", membership().get("role").asString());
        assertFalse(getSession().get("commissioner").asBoolean());
        assertEquals(200, post("/teams/" + created.id() + "/players", Map.of("name", "First Player", "position", "QB", "number", 1)).statusCode());
        var duplicate = post("/teams", Map.of("name", "test owls", "abbreviation", "TW", "color", "#123456", "manager", ""));
        assertEquals(400, duplicate.statusCode());
        assertEquals("A team with that name already exists.", json.readTree(duplicate.body()).get("message").asString());
        assertEquals(7, league.teams().size());
        var rename = json.writeValueAsString(Map.of("name", "Oakwood Owls", "abbreviation", "OO", "color", "#123456", "manager", ""));
        assertEquals(200, request("PUT", "/api/teams/" + created.id(), rename, "application/json", true).statusCode());
        var handOff = json.writeValueAsString(Map.of("email", "rudra@example.com"));
        assertEquals(403, request("PUT", "/api/teams/" + created.id() + "/manager", handOff, "application/json", true).statusCode());
    }

    @Test
    void commissionerCanCreateTeamsScheduleAndCorrectResults() throws Exception {
        login("lucas@example.com");
        var team = Map.of("name", "Test Owls", "abbreviation", "TO", "color", "#123456", "manager", "Test");
        assertEquals(200, post("/leagues/oakwood/teams", team).statusCode());
        assertEquals(7, league.teams().size());
        assertEquals("hawks", membership().get("teamId").asString());
        assertEquals(200, post("/leagues/oakwood/games", game("wolves", "bears", "REGULAR", "SCHEDULED", null, null)).statusCode());
        var g = league.games("oakwood").getLast();
        assertNull(g.homeScore());
        var finalScore = json.writeValueAsString(game("wolves", "bears", "REGULAR", "FINAL", 0, 0));
        assertEquals(200, request("PUT", "/api/games/" + g.id(), finalScore, "application/json", true).statusCode());
        assertEquals(
            1,
            league
                .standings("oakwood")
                .stream()
                .filter(s -> s.teamId().equals("wolves"))
                .findFirst()
                .orElseThrow()
                .ties()
        );
    }

    @Test
    void commissionerCanEditTeamsAndInvalidEditsAreRejected() throws Exception {
        login("lucas@example.com");
        var edit = json.writeValueAsString(Map.of("name", "Lakewood Timberwolves", "abbreviation", "lt", "color", "#123456", "manager", "Test"));
        assertEquals(200, request("PUT", "/api/teams/wolves", edit, "application/json", true).statusCode());
        var team = league.requireTeam("wolves");
        assertEquals("Lakewood Timberwolves", team.name());
        assertEquals("LT", team.abbreviation());
        assertEquals("#123456", team.color());
        assertEquals("Rudra", team.manager());
        assertEquals(6, league.teams().size());
        assertEquals(
            6,
            league
                .players()
                .stream()
                .filter(p -> p.teamId().equals("wolves"))
                .count()
        );
        var sameName = json.writeValueAsString(Map.of("name", "lakewood timberwolves", "abbreviation", "LW", "color", "#123456", "manager", "Test"));
        assertEquals(200, request("PUT", "/api/teams/wolves", sameName, "application/json", true).statusCode());
        var takenName = json.writeValueAsString(Map.of("name", "Brookside Bears", "abbreviation", "LW", "color", "#123456", "manager", "Test"));
        assertEquals(400, request("PUT", "/api/teams/wolves", takenName, "application/json", true).statusCode());
        var badColor = json.writeValueAsString(Map.of("name", "Lakewood Wolves", "abbreviation", "LW", "color", "green", "manager", "Test"));
        assertEquals(400, request("PUT", "/api/teams/wolves", badColor, "application/json", true).statusCode());
        assertEquals(404, request("PUT", "/api/teams/missing", edit, "application/json", true).statusCode());
        logout();
        account("player@test.local");
        login("player@test.local");
        assertEquals(403, request("PUT", "/api/teams/wolves", edit, "application/json", true).statusCode());
    }

    @Test
    void managerCanEditOnlyTheirOwnTeam() throws Exception {
        account("manager@test.local");
        login("rudra@example.com");
        var assign = json.writeValueAsString(Map.of("email", "manager@test.local"));
        assertEquals(200, request("PUT", "/api/teams/wolves/manager", assign, "application/json", true).statusCode());
        logout();
        login("manager@test.local");
        var edit = json.writeValueAsString(Map.of("name", "Lakewood Timberwolves", "abbreviation", "LT", "color", "#123456", "manager", "Someone Else"));
        assertEquals(200, request("PUT", "/api/teams/wolves", edit, "application/json", true).statusCode());
        var team = league.requireTeam("wolves");
        assertEquals("Lakewood Timberwolves", team.name());
        assertEquals("Test", team.manager());
        assertEquals("wolves", membership().get("teamId").asString());
        assertEquals(403, request("PUT", "/api/teams/bears", edit, "application/json", true).statusCode());
        assertEquals("Brookside Bears", league.requireTeam("bears").name());
    }

    @Test
    void standingsExcludeTournamentAndUnplayedGamesAndRecalculateCorrections() {
        db.update("DELETE FROM games");
        league.saveGame("oakwood", null, null, game("wolves", "bears", "REGULAR", "FINAL", 14, 7));
        String id = league.games("oakwood").getFirst().id();
        league.saveGame("oakwood", null, null, game("wolves", "hawks", "REGULAR", "FINAL", 0, 0));
        league.saveGame("oakwood", "oakwood-cup", null, game("wolves", "tigers", "SEMIFINAL", "FINAL", 21, 7));
        league.saveGame("oakwood", null, null, game("wolves", "falcons", "REGULAR", "POSTPONED", 100, 0));
        league.saveGame("oakwood", null, null, game("wolves", "mustangs", "REGULAR", "CANCELLED", 100, 0));
        var s = league
            .standings("oakwood")
            .stream()
            .filter(row -> row.teamId().equals("wolves"))
            .findFirst()
            .orElseThrow();
        assertEquals(2, s.played());
        assertEquals(1, s.wins());
        assertEquals(1, s.ties());
        assertEquals(.75, s.percentage());
        assertEquals(14, s.pointsFor());
        league.saveGame("oakwood", null, id, game("wolves", "bears", "REGULAR", "FINAL", 7, 14));
        s = league
            .standings("oakwood")
            .stream()
            .filter(row -> row.teamId().equals("wolves"))
            .findFirst()
            .orElseThrow();
        assertEquals(1, s.losses());
        assertEquals(.25, s.percentage());
        assertEquals(7, s.pointsFor());
        assertTrue(
            league
                .games("oakwood")
                .stream()
                .filter(g -> !g.status().equals("FINAL"))
                .allMatch(g -> g.homeScore() == null)
        );
    }

    @Test
    void invalidGamesAndDuplicateJerseyNumbersAreRejected() {
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", null, null, game("wolves", "wolves", "REGULAR", "FINAL", 7, 0)));
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", null, null, game("wolves", "bears", "REGULAR", "FINAL", null, 0)));
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", null, null, game("wolves", "bears", "REGULAR", "FINAL", -1, 0)));
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", "oakwood-cup", null, game("wolves", "bears", "SEMIFINAL", "FINAL", 7, 7)));
        assertThrows(ResponseStatusException.class, () -> league.addPlayer("wolves", new LeagueService.PlayerInput("New QB", "QB", 7)));
        assertThrows(ResponseStatusException.class, () -> league.createTeam("oakwood", new LeagueService.TeamInput("lakewood wolves", "LW", "#123456", "Rudra")));
    }

    @Test
    void tournamentRequiresDistinctSemifinalTeamsAndActualWinners() {
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", "oakwood-cup", null, game("wolves", "bears", "CHAMPIONSHIP", "SCHEDULED", null, null)));
        league.saveGame("oakwood", "oakwood-cup", null, game("wolves", "bears", "SEMIFINAL", "FINAL", 21, 7));
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", "oakwood-cup", null, game("wolves", "hawks", "SEMIFINAL", "FINAL", 21, 7)));
        league.saveGame("oakwood", "oakwood-cup", null, game("hawks", "tigers", "SEMIFINAL", "FINAL", 14, 7));
        var finalInput = new LeagueService.GameInput("wolves", "hawks", "2026-11-28T18:00", "Test field", 9, "CHAMPIONSHIP", "FINAL", 28, 21);
        league.saveGame("oakwood", "oakwood-cup", null, finalInput);
        assertThrows(ResponseStatusException.class, () -> league.saveGame("oakwood", "oakwood-cup", null, finalInput));
        assertEquals(
            1,
            league
                .games("oakwood")
                .stream()
                .filter(g -> g.phase().equals("CHAMPIONSHIP"))
                .count()
        );
    }

    @Test
    void anyAccountCanCreateALeagueAndBecomesItsCommissioner() throws Exception {
        getSession();
        assertEquals(401, post("/leagues", Map.of("name", "Northside Soccer", "sport", "Soccer", "season", "Spring 2027")).statusCode());
        account("organizer@test.local");
        login("organizer@test.local");
        var blank = post("/leagues", Map.of("name", " ", "sport", "Soccer", "season", "Spring 2027"));
        assertEquals(400, blank.statusCode());
        assertEquals("League name is required (maximum 60 characters).", json.readTree(blank.body()).get("message").asString());
        assertEquals(400, post("/leagues", Map.of("name", "Northside Soccer", "sport", "", "season", "Spring 2027")).statusCode());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM leagues", Integer.class));
        String id = createLeague("Northside Soccer");
        assertEquals(400, post("/leagues", Map.of("name", "northside soccer", "sport", "Soccer", "season", "Fall 2027")).statusCode());
        var state = state(id);
        assertEquals("Northside Soccer", state.get("current").get("name").asString());
        assertEquals("Soccer", state.get("current").get("sport").asString());
        assertEquals("Spring 2027", state.get("current").get("season").asString());
        assertEquals("Test", state.get("current").get("commissioner").asString());
        assertTrue(state.get("commissioner").asBoolean());
        assertEquals(0, state.get("games").size());
        assertEquals(0, state.get("standings").size());
        assertFalse(state("oakwood").get("commissioner").asBoolean());
        assertEquals(2, state("oakwood").get("leagues").size());
        assertEquals("oakwood", state("missing").get("current").get("id").asString());
    }

    @Test
    void leagueCommissionersManageOnlyTheirOwnLeague() throws Exception {
        account("organizer@test.local");
        login("organizer@test.local");
        String id = createLeague("Northside Soccer");
        assertEquals(200, post("/leagues/" + id + "/teams", Map.of("name", "Northside Owls", "abbreviation", "NO", "color", "#123456", "manager", "Sam")).statusCode());
        assertEquals(200, post("/leagues/" + id + "/teams", Map.of("name", "Northside Foxes", "abbreviation", "NF", "color", "#654321", "manager", "Ari")).statusCode());
        assertEquals(403, post("/leagues/oakwood/teams", Map.of("name", "Oakwood Owls", "abbreviation", "OO", "color", "#123456", "manager", "Sam")).statusCode());
        assertEquals(404, post("/leagues/missing/teams", Map.of("name", "Oakwood Owls", "abbreviation", "OO", "color", "#123456", "manager", "Sam")).statusCode());
        var teams = league.teams(id);
        assertEquals(2, teams.size());
        String owls = teams.get(1).id();
        String foxes = teams.get(0).id();
        assertEquals(200, post("/leagues/" + id + "/games", game(owls, foxes, "REGULAR", "FINAL", 21, 14)).statusCode());
        assertEquals(400, post("/leagues/" + id + "/games", game(owls, "wolves", "REGULAR", "SCHEDULED", null, null)).statusCode());
        assertEquals(403, post("/leagues/oakwood/games", game("wolves", "bears", "REGULAR", "SCHEDULED", null, null)).statusCode());
        var edit = json.writeValueAsString(game("wolves", "hawks", "REGULAR", "FINAL", 7, 0));
        assertEquals(403, request("PUT", "/api/games/week6-0", edit, "application/json", true).statusCode());
        assertEquals(404, post("/leagues/missing/games", game(owls, foxes, "REGULAR", "SCHEDULED", null, null)).statusCode());
        assertEquals(403, post("/teams/wolves/players", Map.of("name", "Test Player", "position", "QB", "number", 99)).statusCode());
        var rename = json.writeValueAsString(Map.of("name", "Lakewood Timberwolves", "abbreviation", "LT", "color", "#123456", "manager", ""));
        assertEquals(403, request("PUT", "/api/teams/wolves", rename, "application/json", true).statusCode());
        var assign = json.writeValueAsString(Map.of("email", "organizer@test.local"));
        assertEquals(403, request("PUT", "/api/teams/wolves/manager", assign, "application/json", true).statusCode());
        db.update(
            "INSERT INTO score_submissions (id, game_id, submitted_by, submitted_home_score, submitted_away_score, disputed_home_score, disputed_away_score, status, submitted_at) VALUES ('disputed', 'week6-0', 'rudra@example.com', 21, 14, 14, 21, 'DISPUTED', CURRENT_TIMESTAMP)"
        );
        assertEquals(403, post("/scores/disputed/resolve", Map.of("homeScore", 21, "awayScore", 14)).statusCode());
        assertEquals(200, post("/teams/" + owls + "/players", Map.of("name", "Test Player", "position", "QB", "number", 99)).statusCode());
        var state = state(id);
        assertEquals(1, state.get("games").size());
        assertEquals(2, state.get("standings").size());
        assertEquals(owls, state.get("standings").get(0).get("teamId").asString());
        assertEquals(2, state.get("current").get("teamCount").asInt());
        assertEquals(6, state("oakwood").get("standings").size());
        assertEquals(18, state("oakwood").get("games").size());
        login("rudra@example.com");
        assertTrue(state(id).get("commissioner").asBoolean());
        assertEquals(200, post("/leagues/" + id + "/games", game(foxes, owls, "REGULAR", "SCHEDULED", null, null)).statusCode());
    }

    String createTeam(String name) throws Exception {
        var response = post("/teams", Map.of("name", name, "abbreviation", "TO", "color", "#123456", "manager", ""));
        assertEquals(200, response.statusCode());
        return json.readTree(response.body()).get("id").asString();
    }

    @Test
    void managersRequestToEnterTheirTeamIntoALeague() throws Exception {
        getSession();
        assertEquals(401, post("/leagues/oakwood/requests", Map.of("teamId", "wolves")).statusCode());
        account("captain@test.local");
        account("other@test.local");
        login("captain@test.local");
        String teamId = createTeam("Test Owls");
        assertEquals(404, post("/leagues/missing/requests", Map.of("teamId", teamId)).statusCode());
        assertEquals(403, post("/leagues/oakwood/requests", Map.of("teamId", "wolves")).statusCode());
        assertEquals(404, post("/leagues/oakwood/requests", Map.of()).statusCode());
        assertEquals(201, post("/leagues/oakwood/requests", Map.of("teamId", teamId)).statusCode());
        var duplicate = post("/leagues/oakwood/requests", Map.of("teamId", teamId));
        assertEquals(400, duplicate.statusCode());
        assertEquals("This team already has a pending league request.", json.readTree(duplicate.body()).get("message").asString());
        var requests = getSession().get("leagueRequests");
        assertEquals(1, requests.size());
        var request = requests.get(0);
        assertEquals("PENDING", request.get("status").asString());
        assertEquals("Oakwood Football", request.get("leagueName").asString());
        assertEquals("Test Owls", request.get("teamName").asString());
        assertNull(league.requireTeam(teamId).leagueId());
        String requestId = request.get("id").asString();
        login("other@test.local");
        assertTrue(getSession().get("leagueRequests").isEmpty());
        assertEquals(403, post("/leagues/oakwood/requests", Map.of("teamId", teamId)).statusCode());
        assertEquals(403, request("DELETE", "/api/league-requests/" + requestId, null, null, true).statusCode());
        login("captain@test.local");
        assertEquals(200, request("DELETE", "/api/league-requests/" + requestId, null, null, true).statusCode());
        assertEquals(404, request("DELETE", "/api/league-requests/" + requestId, null, null, true).statusCode());
        assertTrue(getSession().get("leagueRequests").isEmpty());
        assertEquals(201, post("/leagues/oakwood/requests", Map.of("teamId", teamId)).statusCode());
        login("rudra@example.com");
        assertEquals(400, post("/leagues/oakwood/requests", Map.of("teamId", "wolves")).statusCode());
    }

    Map<String, Object> tournament(String name, String... teamIds) {
        return Map.of("name", name, "season", "Fall 2026", "teamIds", List.of(teamIds));
    }

    JsonNode tournamentNamed(String name) throws Exception {
        for (JsonNode t : state("oakwood").get("tournaments")) {
            if (t.get("name").asString().equals(name)) {
                return t;
            }
        }
        return null;
    }

    @Test
    void anyAccountCanCreateATournamentThatAwaitsLeagueApproval() throws Exception {
        getSession();
        assertEquals(401, post("/leagues/oakwood/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "tigers")).statusCode());
        account("organizer@test.local");
        account("other@test.local");
        login("organizer@test.local");
        var blank = post("/leagues/oakwood/tournaments", tournament(" ", "wolves", "bears", "hawks", "tigers"));
        assertEquals(400, blank.statusCode());
        assertEquals("Tournament name is required (maximum 60 characters).", json.readTree(blank.body()).get("message").asString());
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Open Slots Classic", "wolves", "bears", "hawks")).statusCode());
        assertEquals(3, tournamentNamed("Open Slots Classic").get("teamIds").size());
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Open Field Classic")).statusCode());
        assertEquals(0, tournamentNamed("Open Field Classic").get("teamIds").size());
        assertEquals(400, post("/leagues/oakwood/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "hawks")).statusCode());
        assertEquals(400, post("/leagues/oakwood/tournaments", tournament("oakwood cup", "wolves", "bears", "hawks", "tigers")).statusCode());
        assertEquals(404, post("/leagues/missing/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "tigers")).statusCode());
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "tigers")).statusCode());
        var created = tournamentNamed("Spring Classic");
        assertEquals("PENDING", created.get("status").asString());
        assertEquals("Fall 2026", created.get("season").asString());
        assertEquals("Test", created.get("commissioner").asString());
        assertTrue(created.get("manageable").asBoolean());
        assertEquals(4, created.get("teamIds").size());
        assertFalse(tournamentNamed("Oakwood Cup").get("manageable").asBoolean());
        String id = created.get("id").asString();
        assertEquals(400, post("/tournaments/" + id + "/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        login("other@test.local");
        assertNull(tournamentNamed("Spring Classic"));
        login("rudra@example.com");
        assertEquals("PENDING", tournamentNamed("Spring Classic").get("status").asString());
        assertTrue(tournamentNamed("Spring Classic").get("manageable").asBoolean());
    }

    @Test
    void tournamentCommissionersScheduleMatchesThatReachTeamSchedules() throws Exception {
        account("organizer@test.local");
        login("organizer@test.local");
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "tigers")).statusCode());
        String id = tournamentNamed("Spring Classic").get("id").asString();
        login("rudra@example.com");
        assertEquals(200, post("/tournaments/" + id + "/decision", Map.of("approve", true)).statusCode());
        login("organizer@test.local");
        assertEquals(400, post("/tournaments/" + id + "/games", game("wolves", "falcons", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(400, post("/tournaments/" + id + "/games", game("wolves", "bears", "REGULAR", "SCHEDULED", null, null)).statusCode());
        assertEquals(403, post("/tournaments/oakwood-cup/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(404, post("/tournaments/missing/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(200, post("/tournaments/" + id + "/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(200, post("/tournaments/" + id + "/games", game("hawks", "tigers", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(400, post("/tournaments/" + id + "/games", game("wolves", "hawks", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        var match = league
            .games("oakwood")
            .stream()
            .filter(g -> id.equals(g.tournamentId()) && g.homeId().equals("wolves"))
            .findFirst()
            .orElseThrow();
        var result = json.writeValueAsString(game("wolves", "bears", "SEMIFINAL", "FINAL", 21, 14));
        assertEquals(403, request("PUT", "/api/games/" + match.id(), result, "application/json", true).statusCode());
        assertEquals(403, post("/tournaments/" + id + "/games", game("wolves", "bears", "CHAMPIONSHIP", "FINAL", 21, 14)).statusCode());
        var postponed = json.writeValueAsString(game("wolves", "bears", "SEMIFINAL", "POSTPONED", null, null));
        assertEquals(200, request("PUT", "/api/games/" + match.id(), postponed, "application/json", true).statusCode());
        var regular = json.writeValueAsString(game("wolves", "hawks", "REGULAR", "FINAL", 7, 0));
        assertEquals(403, request("PUT", "/api/games/week6-0", regular, "application/json", true).statusCode());
        var schedule = state("oakwood").get("games");
        long matches = 0;
        for (JsonNode g : schedule) {
            if (id.equals(g.get("tournamentId").asString()) && (g.get("homeId").asString().equals("bears") || g.get("awayId").asString().equals("bears"))) {
                matches++;
            }
        }
        assertEquals(1, matches);
        login("rudra@example.com");
        assertEquals(200, request("PUT", "/api/games/" + match.id(), result, "application/json", true).statusCode());
        login("organizer@test.local");
        assertEquals(403, request("PUT", "/api/games/" + match.id(), postponed, "application/json", true).statusCode());
        login("rudra@example.com");
        assertEquals(400, post("/leagues/oakwood/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(200, post("/tournaments/oakwood-cup/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
    }

    @Test
    void leagueCommissionerTournamentsAreApprovedRightAway() throws Exception {
        login("rudra@example.com");
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Commissioner Cup", "wolves", "bears", "hawks", "falcons")).statusCode());
        assertEquals("APPROVED", tournamentNamed("Commissioner Cup").get("status").asString());
        logout();
        assertEquals("APPROVED", tournamentNamed("Commissioner Cup").get("status").asString());
        assertFalse(tournamentNamed("Oakwood Cup").get("manageable").asBoolean());
        assertFalse(tournamentNamed("Commissioner Cup").get("manageable").asBoolean());
    }

    @Test
    void leagueCommissionersApproveOrDenyTournamentRequests() throws Exception {
        account("organizer@test.local");
        login("organizer@test.local");
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Spring Classic", "wolves", "bears", "hawks", "tigers")).statusCode());
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Winter Bowl", "wolves", "bears", "hawks", "falcons")).statusCode());
        String approved = tournamentNamed("Spring Classic").get("id").asString();
        String denied = tournamentNamed("Winter Bowl").get("id").asString();
        assertEquals(403, post("/tournaments/" + approved + "/decision", Map.of("approve", true)).statusCode());
        login("rudra@example.com");
        assertEquals(404, post("/tournaments/missing/decision", Map.of("approve", true)).statusCode());
        assertEquals(400, post("/tournaments/" + approved + "/decision", Map.of()).statusCode());
        assertEquals(200, post("/tournaments/" + approved + "/decision", Map.of("approve", true)).statusCode());
        assertEquals(200, post("/tournaments/" + denied + "/decision", Map.of("approve", false)).statusCode());
        assertEquals(409, post("/tournaments/" + denied + "/decision", Map.of("approve", true)).statusCode());
        assertEquals(409, post("/tournaments/oakwood-cup/decision", Map.of("approve", false)).statusCode());
        assertNull(tournamentNamed("Winter Bowl"));
        logout();
        assertEquals("APPROVED", tournamentNamed("Spring Classic").get("status").asString());
        assertNull(tournamentNamed("Winter Bowl"));
        login("organizer@test.local");
        assertEquals("DENIED", tournamentNamed("Winter Bowl").get("status").asString());
        JsonNode notices = getSession().get("notifications");
        assertEquals(2, notices.size());
        assertEquals("#tournaments", notices.get(0).get("link").asString());
        assertEquals("oakwood", notices.get(0).get("leagueId").asString());
        assertEquals(400, post("/tournaments/" + denied + "/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(200, post("/tournaments/" + approved + "/games", game("wolves", "bears", "SEMIFINAL", "SCHEDULED", null, null)).statusCode());
        assertEquals(200, post("/leagues/oakwood/tournaments", tournament("Summer Slam", "wolves", "bears", "hawks", "tigers")).statusCode());
        String pending = tournamentNamed("Summer Slam").get("id").asString();
        account("rival@test.local");
        login("rival@test.local");
        createLeague("Northside Soccer");
        assertEquals(403, post("/tournaments/" + pending + "/decision", Map.of("approve", true)).statusCode());
    }

    @Test
    void leagueCommissionersApproveOrDenyTeamRequestsAndManagersAreNotified() throws Exception {
        account("captain@test.local");
        account("rival@test.local");
        login("captain@test.local");
        String owls = createTeam("Test Owls");
        String foxes = createTeam("Test Foxes");
        assertEquals(201, post("/leagues/oakwood/requests", Map.of("teamId", owls)).statusCode());
        assertEquals(201, post("/leagues/oakwood/requests", Map.of("teamId", foxes)).statusCode());
        JsonNode pending = state("oakwood").get("teamRequests");
        assertTrue(pending.isEmpty());
        String owlsRequest = db.queryForObject("SELECT id FROM league_requests WHERE team_id = ?", String.class, owls);
        String foxesRequest = db.queryForObject("SELECT id FROM league_requests WHERE team_id = ?", String.class, foxes);
        assertEquals(403, post("/league-requests/" + owlsRequest + "/decision", Map.of("approve", true)).statusCode());
        login("rival@test.local");
        createLeague("Northside Soccer");
        assertEquals(403, post("/league-requests/" + owlsRequest + "/decision", Map.of("approve", true)).statusCode());
        login("rudra@example.com");
        pending = state("oakwood").get("teamRequests");
        assertEquals(2, pending.size());
        assertEquals(List.of("Test Foxes", "Test Owls"), List.of(pending.get(0).get("teamName").asString(), pending.get(1).get("teamName").asString()));
        assertEquals(404, post("/league-requests/missing/decision", Map.of("approve", true)).statusCode());
        assertEquals(200, post("/league-requests/" + owlsRequest + "/decision", Map.of("approve", true)).statusCode());
        assertEquals(409, post("/league-requests/" + owlsRequest + "/decision", Map.of("approve", false)).statusCode());
        assertEquals(200, post("/league-requests/" + foxesRequest + "/decision", Map.of("approve", false)).statusCode());
        assertTrue(state("oakwood").get("teamRequests").isEmpty());
        assertEquals("oakwood", league.requireTeam(owls).leagueId());
        assertNull(league.requireTeam(foxes).leagueId());
        login("captain@test.local");
        JsonNode session = getSession();
        assertEquals(List.of("DENIED", "APPROVED"), List.of(session.get("leagueRequests").get(0).get("status").asString(), session.get("leagueRequests").get(1).get("status").asString()));
        JsonNode notices = session.get("notifications");
        assertEquals(2, notices.size());
        assertEquals("Oakwood Football declined the request from Test Foxes to join.", notices.get(0).get("message").asString());
        assertEquals("Oakwood Football accepted Test Owls into the league.", notices.get(1).get("message").asString());
        assertEquals("#team/" + owls, notices.get(1).get("link").asString());
        assertFalse(notices.get(0).get("read").asBoolean());
        String notice = notices.get(0).get("id").asString();
        login("rival@test.local");
        assertEquals(404, post("/notifications/" + notice + "/read", Map.of()).statusCode());
        login("captain@test.local");
        assertEquals(200, post("/notifications/" + notice + "/read", Map.of()).statusCode());
        notices = getSession().get("notifications");
        assertTrue(notices.get(0).get("read").asBoolean());
        assertFalse(notices.get(1).get("read").asBoolean());
        assertEquals(200, post("/notifications/read", Map.of()).statusCode());
        assertTrue(getSession().get("notifications").findValues("read").stream().allMatch(JsonNode::asBoolean));
        logout();
        getSession();
        assertEquals(401, post("/notifications/read", Map.of()).statusCode());
    }

    List<String> visibleLeagues() throws Exception {
        return state("oakwood").get("leagues").findValues("name").stream().map(JsonNode::asString).toList();
    }

    HttpResponse<String> setPrivate(String leagueId, boolean inviteOnly) throws Exception {
        return request("PUT", "/api/leagues/" + leagueId + "/privacy", json.writeValueAsString(Map.of("inviteOnly", inviteOnly)), "application/json", true);
    }

    @Test
    void privateLeaguesAreHiddenFromSearchAndJoinedThroughAnInviteLink() throws Exception {
        account("captain@test.local");
        account("rival@test.local");
        login("rival@test.local");
        String northside = createLeague("Northside Soccer");
        assertEquals(200, setPrivate(northside, true).statusCode());
        JsonNode owned = state(northside);
        assertTrue(owned.get("current").get("inviteOnly").asBoolean());
        String code = owned.get("inviteCode").asString();
        assertTrue(visibleLeagues().contains("Northside Soccer"));
        assertTrue(state("oakwood").get("inviteCode").isNull());
        login("captain@test.local");
        assertEquals(403, setPrivate(northside, false).statusCode());
        assertEquals(List.of("Oakwood Football"), visibleLeagues());
        String owls = createTeam("Test Owls");
        assertEquals(403, post("/leagues/" + northside + "/requests", Map.of("teamId", owls)).statusCode());
        assertEquals(403, post("/leagues/" + northside + "/requests", Map.of("teamId", owls, "inviteCode", "wrong")).statusCode());
        assertEquals(404, request("GET", "/api/invites/wrong", null, null, false).statusCode());
        var invite = request("GET", "/api/invites/" + code, null, null, false);
        assertEquals(200, invite.statusCode());
        assertEquals(northside, json.readTree(invite.body()).get("id").asString());
        assertEquals(201, post("/leagues/" + northside + "/requests", Map.of("teamId", owls, "inviteCode", code)).statusCode());
        login("rival@test.local");
        String requestId = state(northside).get("teamRequests").get(0).get("id").asString();
        assertEquals(200, post("/league-requests/" + requestId + "/decision", Map.of("approve", true)).statusCode());
        login("captain@test.local");
        assertTrue(visibleLeagues().contains("Northside Soccer"));
        assertTrue(state(northside).get("inviteCode").isNull());
        login("rudra@example.com");
        assertTrue(visibleLeagues().contains("Northside Soccer"));
        logout();
        assertEquals(List.of("Oakwood Football"), visibleLeagues());
        assertEquals(401, request("GET", "/api/invites/" + code, null, null, false).statusCode());
        login("rival@test.local");
        assertEquals(200, setPrivate(northside, false).statusCode());
        logout();
        assertEquals(List.of("Oakwood Football", "Northside Soccer"), visibleLeagues());
    }
}
