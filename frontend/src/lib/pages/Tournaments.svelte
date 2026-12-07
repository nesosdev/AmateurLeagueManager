<script lang="ts">
  import EmptyState from "$lib/components/EmptyState.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import TournamentBracket from "$lib/components/TournamentBracket.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, leagueTeams, openModal } from "$lib/league.svelte";
</script>

<PageHeading eyebrow="{app.league.current.season.toUpperCase()} POSTSEASON" title="Tournaments" description="Four teams. Two semifinals. One champion.">
  {#snippet action()}
    {#if app.session.username && leagueTeams().length >= 4}
      <Button onclick={() => openModal("new-tournament")}>＋ Create tournament</Button>
    {/if}
  {/snippet}
</PageHeading>

{#each app.league.tournaments as tournament (tournament.id)}
  <TournamentBracket {tournament} />
{:else}
  <EmptyState title="No tournaments yet" description="Any account can create a tournament once {app.league.current.name} has four teams." />
{/each}
