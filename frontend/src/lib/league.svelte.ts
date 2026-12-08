import { api, useCsrfToken, type Game, type LeagueState, type SessionInfo } from "./api";
import { phaseName } from "./format";

export const app = $state<{
  status: "loading" | "ready" | "failed";
  league: LeagueState;
  session: SessionInfo;
}>({
  status: "loading",
  league: {
    current: { id: "", name: "", sport: "", season: "", commissioner: "", teamCount: 0, inviteOnly: false },
    commissioner: false,
    leagues: [],
    teams: [],
    players: [],
    games: [],
    standings: [],
    scoreSubmissions: [],
    tournaments: [],
    tournamentJoinRequests: [],
    teamRequests: [],
    inviteCode: null,
  },
  session: {
    username: "",
    displayName: "",
    commissioner: false,
    memberships: [],
    leagueRequests: [],
    notifications: [],
    csrf: "",
  },
});

export async function refresh() {
  const leagueId = localStorage.getItem("league") ?? "";
  const [league, session] = await Promise.all([api<LeagueState>(`/state?league=${encodeURIComponent(leagueId)}`), api<SessionInfo>("/session")]);
  useCsrfToken(session.csrf);
  app.league = league;
  app.session = session;
  app.status = "ready";
}

export const rememberLeague = (id: string) => localStorage.setItem("league", id);

export async function selectLeague(id: string) {
  rememberLeague(id);
  try {
    await refresh();
  } catch (error) {
    showToast((error as Error).message);
  }
}

export const team = (id: string) => app.league.teams.find((t) => t.id === id);

export const teamName = (id: string) => team(id)?.name ?? "";

export const commissioner = () => app.league.commissioner;

export const belongsToLeague = (leagueId: string) => (app.league.current.id === leagueId && commissioner()) || app.session.memberships.some((membership) => app.league.teams.some((team) => team.id === membership.teamId && team.leagueId === leagueId));

export const belongsToCurrentLeague = () => belongsToLeague(app.league.current.id);

export const pendingTournaments = () => app.league.tournaments.filter((t) => t.status === "PENDING");

export const pendingRequests = () =>
  pendingTournaments().length + app.league.teamRequests.length + app.league.tournamentJoinRequests.filter((r) => r.status === "PENDING" && app.league.tournaments.some((t) => t.id === r.tournamentId && t.manageable)).length;

export const tournament = (id: string) => app.league.tournaments.find((t) => t.id === id);

export const canManageGame = (game: Game) => commissioner() || (game.tournamentId !== null && game.status !== "FINAL" && (tournament(game.tournamentId)?.manageable ?? false));

export const stage = (game: Game) => [game.tournamentId && tournament(game.tournamentId)?.name, phaseName(game.phase)].filter(Boolean).join(" · ");

export const leagueTeams = () => app.league.teams.filter((t) => t.leagueId === app.league.current.id);

export const canSchedule = () => commissioner() && leagueTeams().length > 1;

export const managedTeamIds = () => app.session.memberships.filter((m) => m.role === "MANAGER").map((m) => m.teamId);

export const requestableTeamIds = () => managedTeamIds().filter((id) => !team(id)?.leagueId && !app.session.leagueRequests.some((r) => r.teamId === id && r.status === "PENDING"));

export const myTeamId = () => app.session.memberships[0]?.teamId ?? "";

export const canEditRoster = (id: string) => managedTeamIds().includes(id) || (commissioner() && team(id)?.leagueId === app.league.current.id);

export const record = (id: string) => {
  const s = app.league.standings.find((s) => s.teamId === id);
  return s ? `${s.wins}–${s.losses}–${s.ties}` : "0–0–0";
};

export const playerCount = (id: string) => app.league.players.filter((p) => p.teamId === id).length;

export const toast = $state({ message: "", visible: false });
let toastTimer: ReturnType<typeof setTimeout>;

export function showToast(message: string) {
  clearTimeout(toastTimer);
  toast.message = message;
  toast.visible = true;
  toastTimer = setTimeout(() => (toast.visible = false), 3500);
}

export async function act(work: () => Promise<unknown>, message = "") {
  try {
    await work();
  } catch (error) {
    showToast((error as Error).message);
    return false;
  }
  if (message) {
    showToast(message);
  }
  await refresh().catch((error: unknown) => {
    showToast((error as Error).message);
  });
  return true;
}

export type ModalKind =
  | "login"
  | "new-league"
  | "new-tournament"
  | "edit-tournament"
  | "tournament-join-request"
  | "new-game"
  | "edit-game"
  | "tournament-game"
  | "new-team"
  | "edit-team"
  | "new-player"
  | "remove-player"
  | "link-player-account"
  | "assign-team-manager"
  | "submit-score"
  | "dispute-score"
  | "confirm-score"
  | "resolve-score";

export const modal = $state({ kind: null as ModalKind | null, id: "" });

export function openModal(kind: ModalKind, id = "") {
  modal.kind = kind;
  modal.id = id;
}

export function closeModal() {
  modal.kind = null;
}

export const filters = $state({
  schedule: "SCHEDULED",
  week: "ALL",
  position: "ALL",
});
