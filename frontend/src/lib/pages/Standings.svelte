<script lang="ts">
  import { Button } from "$lib/components/ui/button";
  import GameCard from "$lib/components/GameCard.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import StandingsTable from "$lib/components/StandingsTable.svelte";
  import { app, showToast } from "$lib/league.svelte";
  import { panel, panelHeader, tableFooter } from "$lib/styles";

  const recentScores = $derived(
    [...app.league.games]
      .filter((game) => game.status === "FINAL")
      .sort((a, b) => b.kickoff.localeCompare(a.kickoff))
      .slice(0, 5),
  );

  let fallbackLink = $state("");

  async function shareStandings() {
    const link = `${window.location.origin}${window.location.pathname}${window.location.search}#standings`;
    fallbackLink = "";
    try {
      await navigator.clipboard.writeText(link);
      showToast("Standings link copied.");
    } catch {
      fallbackLink = link;
      showToast("Copy the standings link below to share it.");
    }
  }
</script>

<PageHeading eyebrow="THE RACE TO THE TOP" title="League standings" description="Every game counts. Follow the regular-season table.">
  {#snippet action()}<Button variant="secondary" onclick={shareStandings}>Share standings</Button>{/snippet}
</PageHeading>

{#if fallbackLink}
  <label class="mb-5 block text-xs text-muted">
    Copy this public standings link:
    <input class="mt-2 block w-full rounded border border-line bg-panel px-3 py-2 text-soft" type="url" readonly value={fallbackLink} onclick={(event) => event.currentTarget.select()} onfocus={(event) => event.currentTarget.select()} />
  </label>
{/if}

<section class={panel}>
  <div class={panelHeader}>
    <h2>{app.league.current.season} standings</h2>
    <span class="mini-label">{app.league.standings.length} TEAMS</span>
  </div>
  <StandingsTable />
  <div class={tableFooter}>WIN % = (wins + 0.5 ties) / games played. Tiebreak: point differential. Equal records and differential use a stable team-ID order, not an official playoff seed. Tournament results are excluded.</div>
</section>

<section class={`${panel} mt-6`} aria-label="Recent scores">
  <div class={panelHeader}>
    <h2>Recent scores</h2>
    <span class="mini-label">FINAL GAMES</span>
  </div>
  {#if recentScores.length}
    <div class="grid grid-cols-3 gap-3 max-lg:grid-cols-2 max-sm:grid-cols-1">
      {#each recentScores as game (game.id)}<GameCard {game} />{/each}
    </div>
  {:else}
    <p class="p-5 text-sm text-muted">No final scores have been recorded yet.</p>
  {/if}
</section>
