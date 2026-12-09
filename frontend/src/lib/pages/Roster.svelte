<script lang="ts">
  import EmptyState from "$lib/components/EmptyState.svelte";
  import GameCard from "$lib/components/GameCard.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import SelectField from "$lib/components/SelectField.svelte";
  import TeamBadge from "$lib/components/TeamBadge.svelte";
  import TeamJoinRequests from "$lib/components/TeamJoinRequests.svelte";
  import TeamLeaveRequests from "$lib/components/TeamLeaveRequests.svelte";
  import { Button } from "$lib/components/ui/button";
  import { positions } from "$lib/format";
  import { app, canEditRoster, commissioner, filters, openModal, playerCount, record, selectLeague, team } from "$lib/league.svelte";
  import { numeric, panel, table, teamCell, toolbar, toolbarField, upcomingRow } from "$lib/styles";
  import { cn } from "$lib/utils";

  let { id }: { id: string } = $props();

  const t = $derived(team(id));
  const inCurrentLeague = $derived(t?.leagueId === app.league.current.id);
  const teamLeague = $derived(inCurrentLeague ? app.league.current : app.league.leagues.find((l) => l.id === t?.leagueId));
  const pendingLeague = $derived(app.session.leagueRequests.find((r) => r.teamId === id && r.status === "PENDING")?.leagueName);
  const leagueLabel = $derived(teamLeague ? `${teamLeague.season} · ${teamLeague.name}` : pendingLeague ? `Requested to join ${pendingLeague}` : "No league yet");
  const rank = $derived(app.league.standings.findIndex((s) => s.teamId === id) + 1);
  const teamGames = $derived(app.league.games.filter((g) => g.homeId === id || g.awayId === id));
  const seasonStatus = $derived.by(() => {
    const hasResults = teamGames.some((g) => g.status === "FINAL");
    const hasGamesRemaining = teamGames.some((g) => g.status === "SCHEDULED" || g.status === "POSTPONED");
    if (hasGamesRemaining) {
      return hasResults ? "Season underway" : "Awaiting first result";
    }
    return hasResults ? "No upcoming games" : "No games scheduled";
  });
  const roster = $derived(app.league.players.filter((p) => p.teamId === id && (filters.position === "ALL" || p.position === filters.position)));
  const customPositions = $derived([...new Set(app.league.players.filter((p) => p.teamId === id && !positions.includes(p.position)).map((p) => p.position))].sort());
  const positionOptions = $derived([{ value: "ALL", label: "All positions" }, ...positions.map((p) => ({ value: p, label: p })), ...customPositions.map((p) => ({ value: p, label: p }))]);
  $effect(() => {
    if (t?.leagueId && !inCurrentLeague) {
      void selectLeague(t.leagueId);
    }
  });
  const initials = (name: string) =>
    name
      .split(" ")
      .map((n) => n[0])
      .slice(0, 2)
      .join("");
</script>

{#if !t && app.session.username}
  <EmptyState title="Your team is waiting" description="You aren't on a team yet. Ask a team manager to link you to their roster." />
{:else if !t}
  <EmptyState title="Your team is waiting" description="Sign in to view your assigned team.">
    {#snippet action()}
      <Button onclick={() => openModal("login")}>Sign in</Button>
    {/snippet}
  </EmptyState>
{:else}
  <PageHeading eyebrow="TEAM CLUBHOUSE" title="The roster" description="Meet the {t.name}.">
    {#snippet action()}
      {#if canEditRoster(id)}
        <Button onclick={() => openModal("new-player", id)}>＋ Add player</Button>
        <Button variant="secondary" onclick={() => openModal("edit-team", id)}>Edit team</Button>
      {/if}
      {#if commissioner() && inCurrentLeague}
        <Button variant="secondary" onclick={() => openModal("assign-team-manager", id)}>Assign manager</Button>
      {/if}
    {/snippet}
  </PageHeading>

  <div class="mb-[22px] flex flex-wrap items-center gap-[22px] rounded-[9px] border border-line bg-panel p-[26px] max-sm:gap-3.5 max-sm:px-[15px] max-sm:py-5">
    <TeamBadge {id} size="large" />
    <div class="min-w-0 flex-1">
      <span class="mb-[7px] block mini-label">{leagueLabel.toUpperCase()}</span>
      <h2 class="break-words max-sm:text-[24px]">{t.name}</h2>
      <p class="mt-1.5 text-xs text-muted max-sm:text-[10px]">
        Manager: {t.manager} · {playerCount(id)} players
      </p>
      <p class="mt-2 text-xs text-muted">Season status: <span class="text-soft">{seasonStatus}</span></p>
    </div>
    <dl class="ml-auto grid grid-cols-2 gap-6 text-right max-sm:w-full max-sm:border-t max-sm:border-line max-sm:pt-4 max-sm:text-left">
      <div>
        <dt class="text-[10px] text-muted">LEAGUE RANK</dt>
        <dd class="font-display text-[32px] font-semibold max-sm:text-[29px]">
          {#if rank > 0}#{rank}<span class="ml-1 font-sans text-xs font-normal text-muted">of {app.league.standings.length}</span>{:else}—{/if}
        </dd>
      </div>
      <div>
        <dt class="text-[10px] text-muted">SEASON RECORD</dt>
        <dd class="font-display text-[32px] font-semibold max-sm:text-[29px]">{record(id)}</dd>
      </div>
    </dl>
  </div>

  {#if app.session.memberships.some((membership) => membership.teamId === id && membership.role === "MANAGER")}
    {#key app.session.username + id}<TeamJoinRequests teamId={id} />{/key}
  {/if}
  {#key app.session.username + id + "leave"}
    <TeamLeaveRequests
      teamId={id}
      isPlayer={app.session.memberships.some((membership) => membership.teamId === id && membership.role === "PLAYER")}
      isManager={app.session.memberships.some((membership) => membership.teamId === id && membership.role === "MANAGER")}
    />
  {/key}

  <div class={toolbar}>
    <SelectField bind:value={filters.position} options={positionOptions} label="Filter roster by position" class={toolbarField} />
    <span class="text-muted">{roster.length} players</span>
  </div>

  <section class={panel}>
    <div class="overflow-x-auto">
      <table class={table} aria-label="Team roster">
        <thead>
          <tr>
            <th>NO.</th>
            <th>PLAYER</th>
            <th>POSITION</th>
            {#if canEditRoster(id)}<th class={numeric}>MANAGE</th>{/if}
          </tr>
        </thead>
        <tbody>
          {#each roster as p (p.id)}
            <tr>
              <td class="text-muted">#{p.number}</td>
              <td>
                <span class={teamCell}>
                  <span class="grid size-8 place-items-center rounded-full bg-green-tint text-[10px] text-soft">{initials(p.name)}</span>
                  <strong>{p.name}</strong>
                </span>
              </td>
              <td>
                <span class="inline-block min-w-[38px] rounded-[4px] border border-green-edge px-[9px] py-[5px] text-center text-[10px] text-green">{p.position}</span>
              </td>
              {#if canEditRoster(id)}
                <td class={numeric}>
                  <div class="flex justify-end gap-2">
                    <Button variant="secondary" onclick={() => openModal("link-player-account", p.id)}>Link account</Button>
                    <Button variant="danger" onclick={() => openModal("remove-player", p.id)}>Remove</Button>
                  </div>
                </td>
              {/if}
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
    {#if !roster.length}
      <div class={cn(upcomingRow, "text-muted")}>No players at this position.</div>
    {/if}
  </section>

  <div class="mt-7 mb-3 flex items-center justify-between">
    <h2 class="font-sans text-xs font-semibold">Team schedule</h2>
  </div>
  <div class="grid grid-cols-[repeat(3,minmax(0,1fr))] gap-[17px] max-lg:grid-cols-2 max-sm:grid-cols-1">
    {#each teamGames as g (g.id)}
      <GameCard game={g} full />
    {/each}
  </div>
{/if}
