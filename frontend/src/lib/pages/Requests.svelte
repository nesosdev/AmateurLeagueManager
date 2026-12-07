<script lang="ts">
  import DecisionRow from "$lib/components/DecisionRow.svelte";
  import EmptyState from "$lib/components/EmptyState.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import { app, commissioner, pendingTournaments, teamName } from "$lib/league.svelte";
  import { panel, panelHeader, upcomingRow } from "$lib/styles";
  import { cn } from "$lib/utils";
</script>

<PageHeading eyebrow="LEAGUE OFFICE" title="Requests" description="Review what wants into {app.league.current.name}." />

{#if !commissioner()}
  <EmptyState title="For the league commissioner" description="Only the commissioner of {app.league.current.name} reviews its requests." />
{:else}
  <section class={panel}>
    <div class={panelHeader}>
      <h2>Tournament requests</h2>
      <span class="mini-label">{pendingTournaments().length} PENDING</span>
    </div>
    <ul>
      {#each pendingTournaments() as t (t.id)}
        <DecisionRow title={t.name} path="/tournaments/{t.id}/decision">
          {t.season} · Run by {t.commissioner || "the league commissioner"}<br />{t.teamIds.map(teamName).join(", ")}
        </DecisionRow>
      {:else}
        <li class={cn(upcomingRow, "text-muted")}>No tournaments are waiting for review.</li>
      {/each}
    </ul>
  </section>
{/if}
