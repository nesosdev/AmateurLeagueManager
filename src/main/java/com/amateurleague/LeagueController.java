package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class LeagueController {

    public record LeagueState(
        LeagueService.League current,
        boolean commissioner,
        List<LeagueService.League> leagues,
        List<LeagueService.Team> teams,
        List<LeagueService.Player> players,
        List<LeagueService.Game> games,
        List<LeagueService.Standing> standings,
        List<LeagueService.ScoreSubmission> scoreSubmissions,
        List<TournamentService.Tournament> tournaments,
        List<TournamentJoinRequestService.Request> tournamentJoinRequests,
        List<LeagueRequestService.LeagueRequest> teamRequests,
        @Schema(types = { "string", "null" }) String inviteCode
    ) {}

    public record SessionInfo(
        String username,
        String displayName,
        boolean commissioner,
        List<LeagueService.Membership> memberships,
        List<LeagueRequestService.LeagueRequest> leagueRequests,
        List<NotificationService.Notification> notifications,
        String csrf
    ) {}

    public record AccountEmailInput(String email) {}

    public record JoinRequestInput(String teamId) {}

    public record TournamentJoinRequestInput(String teamId) {}

    public record DecisionInput(Boolean approve) {
        boolean approved() {
            if (approve == null) {
                throw new ResponseStatusException(BAD_REQUEST, "Choose approve or deny.");
            }
            return approve;
        }
    }

    public record LeagueRequestInput(String teamId, @Schema(types = { "string", "null" }) String inviteCode) {}

    public record PrivacyInput(Boolean inviteOnly) {}

    public record LeaveRequestInput(String teamId) {}

    public record JoinDecisionInput(Boolean approve, @Schema(types = { "string", "null" }) String position, @Schema(types = { "integer", "null" }) Integer number) {}

    public record RegistrationInput(String email, String displayName, String password) {}

    public record VerificationInput(String email, String code) {}

    public record RegistrationResponse(String message) {}

    public record VerifiedAccount(String email, String displayName) {}

    public record ScoreInput(Integer homeScore, Integer awayScore) {}

    public record ScoreResponseInput(Boolean confirm, @Schema(types = { "integer", "null" }) Integer disputedHomeScore, @Schema(types = { "integer", "null" }) Integer disputedAwayScore) {}

    public record ErrorMessage(String message) {}

    public record DisplayNameInput(String displayName) {}

    private final LeagueService league;
    private final JoinRequestService joinRequests;
    private final LeagueRequestService leagueRequests;
    private final LeaveRequestService leaveRequests;
    private final TournamentService tournaments;
    private final TournamentJoinRequestService tournamentJoinRequests;
    private final NotificationService notifications;
    private final EmailVerificationService verification;
    private final SecurityContextRepository securityContextRepository;

    public LeagueController(
        LeagueService league,
        JoinRequestService joinRequests,
        LeagueRequestService leagueRequests,
        LeaveRequestService leaveRequests,
        TournamentService tournaments,
        TournamentJoinRequestService tournamentJoinRequests,
        NotificationService notifications,
        EmailVerificationService verification,
        SecurityContextRepository securityContextRepository
    ) {
        this.league = league;
        this.joinRequests = joinRequests;
        this.leagueRequests = leagueRequests;
        this.leaveRequests = leaveRequests;
        this.tournaments = tournaments;
        this.tournamentJoinRequests = tournamentJoinRequests;
        this.notifications = notifications;
        this.verification = verification;
        this.securityContextRepository = securityContextRepository;
    }

    @PostMapping("/register")
    public ResponseEntity<RegistrationResponse> register(@RequestBody RegistrationInput input) {
        verification.requestCode(input.email(), input.displayName(), input.password());

        return ResponseEntity.accepted().body(new RegistrationResponse("Verification code requested."));
    }

    @PostMapping("/verify")
    public VerifiedAccount verify(@RequestBody VerificationInput input, HttpServletRequest request, HttpServletResponse response) {
        EmailVerificationService.VerifiedUser user = verification.verifyCode(input.email(), input.code());

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(user.email(), null, List.of()));

        request.changeSessionId();
        securityContextRepository.saveContext(context, request, response);

        return new VerifiedAccount(user.email(), user.displayName());
    }

    @GetMapping("/state")
    public LeagueState state(@RequestParam(name = "league", required = false) String leagueId, Principal user) {
        String email = user == null ? "" : user.getName();
        List<LeagueService.League> leagues = league.leagues(email);
        LeagueService.League current = league.findLeague(leagueId == null ? "" : leagueId).orElseGet(() -> leagues.isEmpty() ? league.firstLeague() : leagues.getFirst());
        String id = current.id();
        boolean commissioner = user != null && league.isLeagueCommissioner(email, id);
        return new LeagueState(
            current,
            commissioner,
            leagues,
            league.teams(),
            league.players(),
            league.games(id),
            league.standings(id),
            league.scoreSubmissions(id),
            tournaments.forLeague(id, email, commissioner),
            tournamentJoinRequests.forLeague(id, email, commissioner),
            commissioner ? leagueRequests.pendingForLeague(id) : List.of(),
            commissioner ? league.inviteCode(id) : null
        );
    }

    @PostMapping("/leagues/{leagueId}/tournaments")
    public void createTournament(@PathVariable String leagueId, @RequestBody TournamentService.TournamentInput input, Principal user) {
        tournaments.create(leagueId, input, user.getName());
    }

    @PutMapping("/tournaments/{tournamentId}")
    public void editTournament(@PathVariable String tournamentId, @RequestBody TournamentService.TournamentInput input, Principal user) {
        TournamentService.Tournament tournament = manageableTournament(user, tournamentId);
        tournaments.update(tournament, input);
    }

    @PostMapping("/tournaments/{tournamentId}/join-requests")
    @ResponseStatus(CREATED)
    public void requestTournamentEntry(@PathVariable String tournamentId, @RequestBody TournamentJoinRequestInput input, Principal user) {
        tournamentJoinRequests.submit(user.getName(), tournamentId, input.teamId());
    }

    @PostMapping("/tournament-join-requests/{requestId}/decision")
    public void decideTournamentEntry(@PathVariable String requestId, @RequestBody TournamentJoinRequestService.Decision input, Principal user) {
        TournamentJoinRequestService.Request request = tournamentJoinRequests.require(requestId);
        TournamentService.Tournament tournament = manageableTournament(user, request.tournamentId());
        tournamentJoinRequests.decide(tournament, requestId, input);
    }

    @PostMapping("/tournaments/{tournamentId}/decision")
    public void decideTournament(@PathVariable String tournamentId, @RequestBody DecisionInput input, Principal user) {
        TournamentService.Tournament tournament = tournaments.require(tournamentId, user.getName());
        leagueCommissioner(user, tournament.leagueId());
        tournaments.decide(tournament, input.approved());
    }

    @PostMapping("/tournaments/{tournamentId}/games")
    public void createTournamentGame(@PathVariable String tournamentId, @RequestBody LeagueService.GameInput input, Principal user) {
        league.saveGame(tournamentScheduler(user, tournamentId, input, null).leagueId(), tournamentId, null, input);
    }

    @PostMapping("/leagues")
    public LeagueService.League createLeague(@RequestBody LeagueService.LeagueInput input, Principal user) {
        return league.createLeague(input, user.getName());
    }

    @GetMapping("/join-requests/teams")
    public List<LeagueService.Team> availableJoinTeams(Principal user) {
        return joinRequests.availableTeams(user.getName());
    }

    @GetMapping("/join-requests")
    public List<JoinRequestService.JoinRequest> joinRequestHistory(Principal user) {
        return joinRequests.history(user.getName());
    }

    @PostMapping("/join-requests")
    @ResponseStatus(CREATED)
    public void requestToJoin(@RequestBody JoinRequestInput input, Principal user) {
        joinRequests.submit(user.getName(), input.teamId());
    }

    @GetMapping("/teams/{teamId}/join-requests")
    public List<JoinRequestService.JoinRequest> teamJoinRequests(@PathVariable String teamId, Principal user) {
        return joinRequests.pendingForTeam(user.getName(), teamId);
    }

    @PostMapping("/join-requests/{requestId}/decision")
    public void decideJoinRequest(@PathVariable String requestId, @RequestBody JoinDecisionInput input, Principal user) {
        joinRequests.decide(user.getName(), requestId, Boolean.TRUE.equals(input.approve()), input.position(), input.number());
    }

    @GetMapping("/leave-requests")
    public List<LeaveRequestService.LeaveRequest> leaveRequestHistory(Principal user) {
        return leaveRequests.history(user.getName());
    }

    @PostMapping("/leave-requests")
    @ResponseStatus(CREATED)
    public void requestToLeave(@RequestBody LeaveRequestInput input, Principal user) {
        leaveRequests.submit(user.getName(), input.teamId());
    }

    @GetMapping("/teams/{teamId}/leave-requests")
    public List<LeaveRequestService.LeaveRequest> teamLeaveRequests(@PathVariable String teamId, Principal user) {
        return leaveRequests.pendingForTeam(user.getName(), teamId);
    }

    @PostMapping("/leave-requests/{requestId}/decision")
    public void decideLeaveRequest(@PathVariable String requestId, @RequestBody DecisionInput input, Principal user) {
        leaveRequests.decide(user.getName(), requestId, input.approved());
    }

    @GetMapping("/session")
    public SessionInfo session(Principal user, @Parameter(hidden = true) CsrfToken csrf) {
        if (user == null) {
            return new SessionInfo("", "", false, List.of(), List.of(), List.of(), csrf.getToken());
        }
        String email = user.getName();
        return new SessionInfo(email, league.displayName(email), league.isCommissioner(email), league.memberships(email), leagueRequests.forManager(email), notifications.recent(email), csrf.getToken());
    }

    @PostMapping("/teams")
    public LeagueService.Team createTeam(@RequestBody LeagueService.TeamInput input, Principal user) {
        return league.createManagedTeam(input, user.getName());
    }

    @PostMapping("/leagues/{leagueId}/requests")
    @ResponseStatus(CREATED)
    public void requestToJoinLeague(@PathVariable String leagueId, @RequestBody LeagueRequestInput input, Principal user) {
        teamManager(user, league.requireTeam(input.teamId()).id());
        leagueRequests.submit(leagueId, input.teamId(), input.inviteCode());
    }

    @GetMapping("/invites/{code}")
    public LeagueService.League invite(@PathVariable String code) {
        return league.leagueByInvite(code);
    }

    @PutMapping("/leagues/{leagueId}/privacy")
    public void setLeaguePrivacy(@PathVariable String leagueId, @RequestBody PrivacyInput input, Principal user) {
        league.requireLeague(leagueId);
        leagueCommissioner(user, leagueId);
        league.setInviteOnly(leagueId, Boolean.TRUE.equals(input.inviteOnly()));
    }

    @DeleteMapping("/league-requests/{requestId}")
    public void withdrawLeagueRequest(@PathVariable String requestId, Principal user) {
        teamManager(user, leagueRequests.require(requestId).teamId());
        leagueRequests.withdraw(requestId);
    }

    @PostMapping("/league-requests/{requestId}/decision")
    public void decideLeagueRequest(@PathVariable String requestId, @RequestBody DecisionInput input, Principal user) {
        LeagueRequestService.LeagueRequest request = leagueRequests.require(requestId);
        leagueCommissioner(user, request.leagueId());
        leagueRequests.decide(request, input.approved());
    }

    @PostMapping("/notifications/{notificationId}/read")
    public void readNotification(@PathVariable String notificationId, Principal user) {
        notifications.markRead(user.getName(), notificationId);
    }

    @PostMapping("/notifications/read")
    public void readAllNotifications(Principal user) {
        notifications.markAllRead(user.getName());
    }

    @PostMapping("/leagues/{leagueId}/teams")
    public void addLeagueTeam(@PathVariable String leagueId, @RequestBody LeagueService.TeamInput input, Principal user) {
        league.requireLeague(leagueId);
        leagueCommissioner(user, leagueId);
        league.createTeam(leagueId, input);
    }

    @PutMapping("/teams/{teamId}")
    public void editTeam(@PathVariable String teamId, @RequestBody LeagueService.TeamInput input, Principal user) {
        rosterPermission(teamId, user);
        league.updateTeam(teamId, input);
    }

    @PostMapping("/teams/{teamId}/players")
    public void addPlayer(@PathVariable String teamId, @RequestBody LeagueService.PlayerInput input, Principal user) {
        rosterPermission(teamId, user);
        league.addPlayer(teamId, input);
    }

    @PostMapping("/teams/{teamId}/players/{playerId}/account")
    public void linkPlayerAccount(@PathVariable String teamId, @PathVariable String playerId, @RequestBody AccountEmailInput input, Principal user) {
        rosterPermission(teamId, user);
        league.linkPlayerAccount(teamId, playerId, input.email());
    }

    @PutMapping("/teams/{teamId}/manager")
    public void assignTeamManager(@PathVariable String teamId, @RequestBody AccountEmailInput input, Principal user) {
        leagueCommissioner(user, league.requireTeam(teamId).leagueId());
        league.assignTeamManager(teamId, input.email());
    }

    @DeleteMapping("/teams/{teamId}/players/{playerId}")
    public void removePlayer(@PathVariable String teamId, @PathVariable String playerId, Principal user) {
        rosterPermission(teamId, user);
        league.removePlayer(teamId, playerId);
    }

    @PostMapping("/leagues/{leagueId}/games")
    public void createGame(@PathVariable String leagueId, @RequestBody LeagueService.GameInput input, Principal user) {
        league.requireLeague(leagueId);
        leagueCommissioner(user, leagueId);
        league.saveGame(leagueId, null, null, input);
    }

    @PostMapping("/games/{gameId}/scores")
    public void submitScore(@PathVariable String gameId, @RequestBody ScoreInput input, Principal user) {
        league.submitScore(gameId, user.getName(), managedTeam(user, gameId), input.homeScore(), input.awayScore());
    }

    @PostMapping("/scores/{submissionId}/respond")
    public void respondToScore(@PathVariable String submissionId, @RequestBody ScoreResponseInput input, Principal user) {
        String gameId = league.gameIdForSubmission(submissionId);
        league.respondToScore(submissionId, user.getName(), managedTeam(user, gameId), Boolean.TRUE.equals(input.confirm()), input.disputedHomeScore(), input.disputedAwayScore());
    }

    @PostMapping("/scores/{submissionId}/resolve")
    public void resolveDisputedScore(@PathVariable String submissionId, @RequestBody ScoreInput input, Principal user) {
        leagueCommissioner(user, league.requireGame(league.gameIdForSubmission(submissionId)).leagueId());
        league.resolveDisputedScore(submissionId, user.getName(), input.homeScore(), input.awayScore());
    }

    @PutMapping("/games/{id}")
    public void editGame(@PathVariable String id, @RequestBody LeagueService.GameInput input, Principal user) {
        LeagueService.Game game = league.requireGame(id);
        if (game.tournamentId() == null) {
            leagueCommissioner(user, game.leagueId());
        } else {
            tournamentScheduler(user, game.tournamentId(), input, game.status());
        }
        league.saveGame(game.leagueId(), game.tournamentId(), id, input);
    }

    private TournamentService.Tournament manageableTournament(Principal user, String tournamentId) {
        TournamentService.Tournament tournament = tournaments.require(tournamentId, user.getName());
        if (!tournament.manageable()) {
            throw new ResponseStatusException(FORBIDDEN, "Only the tournament or league commissioner can do that.");
        }
        return tournament;
    }

    private TournamentService.Tournament tournamentScheduler(Principal user, String tournamentId, LeagueService.GameInput input, String currentStatus) {
        TournamentService.Tournament tournament = manageableTournament(user, tournamentId);
        if (("FINAL".equals(input.status()) || "FINAL".equals(currentStatus)) && !league.isLeagueCommissioner(user.getName(), tournament.leagueId())) {
            throw new ResponseStatusException(FORBIDDEN, "Only the league commissioner can record or change results.");
        }
        return tournament;
    }

    private void leagueCommissioner(Principal user, String leagueId) {
        if (!league.isLeagueCommissioner(user.getName(), leagueId)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the league commissioner can do that.");
        }
    }

    private void teamManager(Principal user, String teamId) {
        if (!league.isManagerOfTeam(user.getName(), teamId)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the team's manager can do that.");
        }
    }

    private String managedTeam(Principal user, String gameId) {
        LeagueService.Game game = league.requireGame(gameId);
        if (league.isManagerOfTeam(user.getName(), game.homeId())) {
            return game.homeId();
        }
        if (league.isManagerOfTeam(user.getName(), game.awayId())) {
            return game.awayId();
        }
        throw new ResponseStatusException(FORBIDDEN, "You do not manage a team in this game.");
    }

    private void rosterPermission(String teamId, Principal user) {
        if (!league.isManagerOfTeam(user.getName(), teamId) && !league.isLeagueCommissioner(user.getName(), league.requireTeam(teamId).leagueId())) {
            throw new ResponseStatusException(FORBIDDEN, "You can only edit a team you manage.");
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorMessage> validation(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(new ErrorMessage(Objects.toString(error.getReason(), "Request failed.")));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorMessage> conflict(DataIntegrityViolationException error) {
        return ResponseEntity.status(CONFLICT).body(new ErrorMessage("That name or jersey number is already in use. Refresh and try again."));
    }

    @PostMapping(value = "/profile-picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> uploadProfilePicture(@RequestParam("file") MultipartFile file, Principal user) throws java.io.IOException {
        if (file.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "Please select an image.");
        }

        league.saveProfilePicture(user.getName(), file.getBytes(), file.getContentType());

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/profile/display-name")
    public ResponseEntity<Void> updateDisplayName(
        @RequestBody DisplayNameInput input,
        Principal user
    ) {
        league.updateDisplayName(user.getName(), input.displayName());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/profile-picture")
    public ResponseEntity<byte[]> getProfilePicture(Principal user) {
        LeagueService.ProfilePicture picture = league.getProfilePicture(user.getName());

        if (picture == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok().contentType(MediaType.parseMediaType(picture.contentType())).header("Cache-Control", "no-store").body(toByteArray(picture.data()));
    }

    private byte[] toByteArray(java.nio.ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }
}
