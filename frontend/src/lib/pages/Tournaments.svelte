<script lang="ts">
  import EmptyState from "$lib/components/EmptyState.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import TournamentBracket from "$lib/components/TournamentBracket.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, openModal } from "$lib/league.svelte";
</script>

<PageHeading eyebrow="{app.league.current.season.toUpperCase()} POSTSEASON" title="Tournaments" description="Four slots. Two semifinals. One champion.">
  {#snippet action()}
    {#if app.session.username}
      <Button onclick={() => openModal("new-tournament")}>＋ Create tournament</Button>
    {/if}
  {/snippet}
</PageHeading>

{#each app.league.tournaments as tournament (tournament.id)}
  <TournamentBracket {tournament} />
{:else}
  <EmptyState title="No tournaments yet" description="Create a tournament now, then fill its four slots with teams from {app.league.current.name}." />
{/each}
