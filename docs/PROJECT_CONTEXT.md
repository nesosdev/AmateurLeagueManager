# Amateur League Manager context

Last updated: December 6, 2026.

## Standing collaboration rule

**The assistant never stages, commits, or pushes.** The assistant only explains which files to include and supplies commands and suggested commit messages for the user to execute. This applies even when the user says "let's commit." Read-only Git checks, code edits, documentation updates, and appropriate tests are allowed. See `../AGENTS.md`.

## Product decisions

- A browser-based manager for a friendly neighborhood American football league.
- Multiple leagues. Each league has a name, a sport, a season label, and a commissioner. Teams, games, and standings belong to a league; a team is in at most one league. The original Oakwood Football league is the first league.
- Manual scheduling and manual tournament advancement.
- Keep the first version simple; the original 34 user stories are a flexible backlog rather than mandatory initial scope.
- Use Java for the backend. The frontend is Svelte 5 + TypeScript with Tailwind and shadcn-svelte, built into the jar by Maven.
- Visual direction: fantasy-football-inspired dark backgrounds, green highlights, matchup cards, roster tables, and league standings, adapted for desktop and mobile browsers.
- Public-facing descriptions must not call it a senior project or mention CS 498.

## People and roles

Developers: Rudra, Ryan, Lucas, Nebojsa, and Kiara. Each has a seeded account (`<name>@example.com`) that is a commissioner and manages one demo team.

Accounts live in the `users` table. People sign up with name, email, and password and confirm with a six-digit code (printed to the server log until email delivery exists). Roles are derived, not chosen: commissioner is a flag on the account (developer accounts and `ALM_COMMISSIONER_EMAILS`), manager means a `MANAGER` row in `team_memberships`, and player means a roster entry linked through `players.user_id`. There is no view switcher.

- League commissioner: whoever created the league (`leagues.commissioner_id`). Adds teams to the league, manages their rosters, schedules games, enters/corrects scores, and manages the tournament. Accounts with the global commissioner flag can do this in every league.
- Any signed-in account can create a league and becomes its commissioner.
- Manager: edit the team's name, abbreviation, and color, manage its roster, link roster entries to accounts, and submit/confirm that team's scores. Any signed-in account can create a team and becomes its manager; the team starts without a league. A league commissioner can add a team straight into their league by typing a manager name instead.
- Player/public visitor: read-only access.
- Role restrictions are enforced by the Java backend as well as by visible controls.

## Current implementation

- Java 21, Spring Boot 4.0.9, Maven wrapper, Spring Security sessions and CSRF protection, Spring JDBC, and H2 with Flyway migrations. The default profile uses a persistent local database; the `dev` profile uses an in-memory database recreated at each startup.
- Maven downloads Node.js and builds the frontend, so only Java has to be installed. TypeScript types for the API are generated from the Java code on every build.
- Code checks are strict and enforced by `mvnw verify`: Prettier formats both Java (prettier-plugin-java) and the frontend (`mvnw -Pformat`); Checkstyle (braces required) and Error Prone with warnings as errors for Java; strict TypeScript, svelte-check, and ESLint (`strictTypeChecked`, braces required) for the frontend.
- Frontend unit and browser tests are out of scope.
- Public dashboard, schedules/results, teams/rosters, standings, and tournament pages.
- Fictional Oakwood Football sample season with six teams and basic player rosters.
- Standings derive from final regular-season results; ties count as half a win. Tournament results do not affect regular-season standings.
- Tournaments are stored per league (`tournaments`, `tournament_teams`). Any signed-in account can create one for the league it is viewing, with a name, a season label (defaulting to the league's), and exactly four of the league's teams; the creator is its tournament commissioner. One format is supported: two semifinals, then a championship between the semifinal winners (the old cup rules, now checked per tournament). A tournament created by someone other than the league commissioner starts `PENDING` and is visible only to its creator and the league commissioner; one created by the league commissioner is approved right away. Matches can only be scheduled in an approved tournament, by its tournament commissioner or the league commissioner (`POST /api/tournaments/{id}/games`), and appear on the league and team schedules. The tournament commissioner can reschedule, postpone, or cancel them, but only the league commissioner records or changes results. The original Oakwood Cup is the first stored tournament.
- League commissioners review pending tournaments on the Requests page (shown in the sidebar only to them) and approve or deny each one (`POST /api/tournaments/{id}/decision` with `{ "approve": true }`). A denied tournament stays visible, marked denied, to its creator.
- A manager enters a leagueless team into a league from the Leagues page (`POST /api/leagues/{id}/requests`). A team has at most one pending league request, and its manager can withdraw it (`DELETE /api/league-requests/{id}`). The session (`GET /api/session`) carries `leagueRequests` for the teams the account manages, so the Leagues page and the team page show each request's status. The league commissioner sees pending team requests (`teamRequests` in league state; the page shows each team's manager and roster size from the team and player lists) on the Requests page and approves or denies them (`POST /api/league-requests/{id}/decision`); approval moves the team into the league.
- League privacy: the league commissioner switches a league between public and private on its Leagues page card (`PUT /api/leagues/{id}/privacy`). Private leagues are left out of `leagues` in league state (the Leagues page search) except for their commissioner, global commissioners, and accounts that manage or play on one of their teams. Every league has an invite code (`leagues.invite_code`); its commissioner gets it as `inviteCode` in league state and shares `#invite/<code>`. The invite page (`GET /api/invites/{code}`, signed in) shows the league and lets a manager send a league request with the code, which private leagues require. Privacy controls finding and joining; a private league's pages still load for anyone who opens it by id, and league state still lists every team with its `leagueId`, so a private league's id is not secret. If every league is private to a visitor, league state falls back to the first league so the app still has one to show.
- In-app notifications (`notifications` table, `NotificationService`) are stored per account and returned in the session (latest 20). The header bell lists them, opens a notification's link (switching to its league when it has one), and marks one or all read (`POST /api/notifications/{id}/read`, `POST /api/notifications/read`). Storing is separate from sending: any Spring bean implementing `NotificationService.Channel` also receives each notification, so email, text, or push delivery can be added without touching callers. Team managers are notified of league request decisions, tournament commissioners of tournament decisions, and participants of team join request decisions.
- Team names stay unique across all leagues (the original `teams.name` constraint).
- Leagueless teams are managed by their own manager in the UI; the server also lets global commissioners act on them.
- The frontend remembers the league being viewed in `localStorage` and loads it with `GET /api/state?league=<id>`; the sidebar card and the Leagues page switch leagues, and opening a team's page switches to that team's league. All teams and players are returned; games, standings, and score submissions are scoped to the league. Developer accounts and their team assignments are seeded demo data; accounts become managers by creating a team or being assigned by the commissioner, and managers or the commissioner link roster entries in the app.
- Seven integration tests passed during the initial implementation, and browser checks covered desktop/mobile layouts, login, role restrictions, saving games, and duplicate jersey validation. Run checks as appropriate when behavior changes; this is historical validation, not a guarantee of future edits.

## Local setup

- On this machine, `dev.ps1` uses the portable Java/Maven installations in ignored `.tools/` when needed.
- On another machine, install Java 21 and run `mvnw.cmd spring-boot:run` on Windows or `sh ./mvnw spring-boot:run` on macOS/Linux. See the README for download links and setup steps.
- For frontend work, `mvnw spring-boot:run -Pdev` also starts the Vite dev server on port 5173.
- The configured default is `http://localhost:8080`; the `PORT` environment variable can override it. On November 3, the user's running server was verified on **8081**. Check the actual listener/startup output before diagnosing a connection issue.
- Keep the server terminal open while using the website. Do not stop a server the user started merely to clean up a troubleshooting task.
- Local demo accounts: `rudra@example.com`, `ryan@example.com`, `lucas@example.com`, `nebojsa@example.com`, `kiara@example.com`. The documented demo password is `neighborhood-demo`; `ALM_PASSWORD_<NAME>` overrides it per account.
- `.tools/`, `data/`, `target/`, `frontend/node/`, `frontend/node_modules/`, logs, and `.env` remain ignored. Do not stage them or suggest including them in a commit.

## Deferred work

Configurable league/season settings, reminders, historical seasons, uploads, detailed player statistics, and automatic scheduling are not part of the completed starter.

No project license has been selected. MIT was recommended as an option, but the team has not confirmed it. Do not add a license based on the recommendation alone.
