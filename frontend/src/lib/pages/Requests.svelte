<script lang="ts">
  import type { Snippet } from "svelte";
  import DecisionRow from "$lib/components/DecisionRow.svelte";
  import EmptyState from "$lib/components/EmptyState.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import { app, commissioner, pendingTournaments, playerCount, team, teamName } from "$lib/league.svelte";
  import { panel, panelHeader, upcomingRow } from "$lib/styles";
  import { cn } from "$lib/utils";
</script>

{#snippet requests(title: string, count: number, empty: string, rows: Snippet)}
  <section class={panel}>
    <div class={panelHeader}>
      <h2>{title}</h2>
      <span class="mini-label">{count} PENDING</span>
    </div>
    <ul>
      {#if count}
        {@render rows()}
      {:else}
        <li class={cn(upcomingRow, "text-muted")}>{empty}</li>
      {/if}
    </ul>
  </section>
{/snippet}

{#snippet teamRows()}
  {#each app.league.teamRequests as r (r.id)}
    {@const players = playerCount(r.teamId)}
    <DecisionRow title={r.teamName} path="/league-requests/{r.id}/decision">
      Manager: {team(r.teamId)?.manager || "Unassigned"} · {players}
      {players === 1 ? "player" : "players"} on the roster
    </DecisionRow>
  {/each}
{/snippet}

{#snippet tournamentRows()}
  {#each pendingTournaments() as t (t.id)}
    <DecisionRow title={t.name} path="/tournaments/{t.id}/decision">
      {t.season} · Run by {t.commissioner || "the league commissioner"}<br />{t.teamIds.map(teamName).join(", ")}
    </DecisionRow>
  {/each}
{/snippet}

<PageHeading eyebrow="LEAGUE OFFICE" title="Requests" description="Review what wants into {app.league.current.name}." />

{#if !commissioner()}
  <EmptyState title="For the league commissioner" description="Only the commissioner of {app.league.current.name} reviews its requests." />
{:else}
  <div class="grid gap-6">
    {@render requests("Team requests", app.league.teamRequests.length, "No teams are waiting to join.", teamRows)}
    {@render requests("Tournament requests", pendingTournaments().length, "No tournaments are waiting for review.", tournamentRows)}
  </div>
{/if}
