<script lang="ts">
  import type { Tournament } from "$lib/api";
  import GameCard from "$lib/components/GameCard.svelte";
  import StatusTag from "$lib/components/StatusTag.svelte";
  import TeamBadge from "$lib/components/TeamBadge.svelte";
  import TournamentJoinRequestRow from "$lib/components/TournamentJoinRequestRow.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, commissioner, managedTeamIds, openModal, team, teamName } from "$lib/league.svelte";

  let { tournament }: { tournament: Tournament } = $props();

  const games = $derived(app.league.games.filter((g) => g.tournamentId === tournament.id));
  const semis = $derived(games.filter((g) => g.phase === "SEMIFINAL"));
  const finals = $derived(games.filter((g) => g.phase === "CHAMPIONSHIP"));
  const approved = $derived(tournament.status === "APPROVED");
  const openSlots = $derived(4 - tournament.teamIds.length);
  const managedTeamIdsInLeague = $derived(managedTeamIds().filter((id) => team(id)?.leagueId === tournament.leagueId));
  const availableRequestTeams = $derived(
    managedTeamIdsInLeague.filter((id) => !tournament.teamIds.includes(id) && !app.league.tournamentJoinRequests.some((request) => request.tournamentId === tournament.id && request.teamId === id && request.status === "PENDING")),
  );
  const incomingRequests = $derived(app.league.tournamentJoinRequests.filter((request) => request.tournamentId === tournament.id && request.status === "PENDING"));
  const ownRequests = $derived(app.league.tournamentJoinRequests.filter((request) => request.tournamentId === tournament.id && managedTeamIdsInLeague.includes(request.teamId)));
  const replacementTeams = $derived(tournament.teamIds.map((id) => ({ id, name: teamName(id) })));
  const column = "grid content-start gap-[19px] [&>.mini-label]:px-[3px]";
  const placeholder = "rounded-lg border border-dashed border-edge bg-sunken p-[30px] text-xs leading-[1.8] text-muted";
</script>

<section class="mb-[34px]" aria-label={tournament.name}>
  <div class="mb-[26px] flex flex-wrap items-center justify-between gap-5 rounded-lg border border-edge bg-linear-[110deg] from-hero-from to-hero-to p-[25px] max-sm:p-5">
    <div class="min-w-0">
      <span class="flex items-center gap-2 mini-label"
        >{tournament.season.toUpperCase()} TOURNAMENT {#if !approved}<StatusTag status={tournament.status} />{/if}</span
      >
      <h2 class="my-2 text-[31px] break-words">{tournament.name}</h2>
      <p class="text-xs leading-[1.7] text-muted max-sm:text-[11px]">Run by {tournament.commissioner || "the league commissioner"}.</p>
      <div class="mt-3 flex flex-wrap gap-2">
        {#each tournament.teamIds as id (id)}
          <a href="#team/{id}" aria-label={teamName(id)}><TeamBadge {id} size="small" /></a>
        {/each}
      </div>
    </div>
    {#if tournament.manageable && (tournament.status === "APPROVED" || tournament.status === "PENDING")}
      <div class="flex gap-2">
        <Button variant="secondary" onclick={() => openModal("edit-tournament", tournament.id)}>Edit tournament</Button>
        {#if approved && openSlots === 0}<Button onclick={() => openModal("tournament-game", tournament.id)}>＋ Add match</Button>{/if}
      </div>
    {/if}
    {#if approved && availableRequestTeams.length && app.session.username}
      <Button variant="secondary" onclick={() => openModal("tournament-join-request", tournament.id)}>Request entry</Button>
    {/if}
  </div>
  {#if approved && openSlots > 0}
    <p class="mb-4 text-xs text-muted">{openSlots} of 4 team slots {openSlots === 1 ? "is" : "are"} open. Fill all four slots before scheduling matches.</p>
  {/if}
  {#if tournament.manageable && tournament.teamIds.some((id) => !team(id)?.leagueId || team(id)?.leagueId !== tournament.leagueId)}
    <p class="mb-4 text-xs text-muted">A team that leaves the league must be removed from the tournament before more matches can be scheduled.</p>
  {/if}
  {#if ownRequests.length && !tournament.manageable}
    <p class="mb-4 text-xs text-muted">Your team’s entry request: {ownRequests.at(0)?.status.toLowerCase()}.</p>
  {/if}
  {#if tournament.manageable && incomingRequests.length}
    <section class="mb-6 rounded-lg border border-edge bg-panel" aria-label="Tournament entry requests">
      <div class="border-b border-line px-4 py-3">
        <h3 class="font-display text-lg">Entry requests</h3>
        <p class="text-[11px] text-muted">Approving a request fills an open slot. If all four slots are full, choose a team to replace; its unplayed matches will be cancelled.</p>
      </div>
      <ul>
        {#each incomingRequests as request (request.id)}
          <TournamentJoinRequestRow {request} teams={replacementTeams} needsReplacement={openSlots === 0} />
        {/each}
      </ul>
    </section>
  {/if}
  {#if approved}
    <div class="grid grid-cols-[1fr_55px_1fr] items-center gap-2.5 max-sm:grid-cols-1 max-sm:gap-[25px]">
      <div class={column}>
        <span class="mini-label">01 / SEMIFINALS</span>
        {#each semis as g (g.id)}
          <GameCard game={g} full />
        {:else}
          <div class={placeholder}>Semifinal 1<br />Matchup to be scheduled</div>
          <div class={placeholder}>Semifinal 2<br />Matchup to be scheduled</div>
        {/each}
      </div>
      <div class="border-t border-green-edge max-sm:hidden"></div>
      <div class={column}>
        <span class="mini-label">02 / CHAMPIONSHIP</span>
        {#each finals as g (g.id)}
          <GameCard game={g} full />
        {:else}
          <div class={placeholder}>The final matchup<br />Semifinal winners meet here once both results are final.</div>
        {/each}
      </div>
    </div>
  {:else if tournament.status === "PENDING"}
    <p class="text-xs text-muted">
      Waiting for the league commissioner to approve it. Matches can be scheduled after approval.
      {#if commissioner()}<a class="text-green hover:underline" href="#requests">Review it ↗</a>{/if}
    </p>
  {:else}
    <p class="text-xs text-muted">The league commissioner denied this tournament.</p>
  {/if}
</section>
