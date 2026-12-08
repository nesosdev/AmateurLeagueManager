<script lang="ts">
  import LeagueCard from "$lib/components/LeagueCard.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import SearchInput from "$lib/components/SearchInput.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, openModal } from "$lib/league.svelte";
  import { toolbar } from "$lib/styles";

  let query = $state("");

  const leagues = $derived(app.league.leagues.filter((l) => `${l.name} ${l.sport}`.toLowerCase().includes(query.toLowerCase())));
</script>

<PageHeading eyebrow="FIND YOUR LEAGUE" title="Leagues" description="Find a league for your team, or start your own in a minute.">
  {#snippet action()}
    {#if app.session.username}
      <Button onclick={() => openModal("new-league")}>＋ Create league</Button>
    {:else}
      <Button variant="secondary" onclick={() => openModal("login")}>Sign in to create a league</Button>
    {/if}
  {/snippet}
</PageHeading>

<div class={toolbar}>
  <SearchInput bind:value={query} label="Search leagues" />
</div>
<div class="grid grid-cols-3 gap-[18px] max-lg:grid-cols-2 max-sm:grid-cols-1">
  {#each leagues as league (league.id)}
    <LeagueCard {league} />
  {:else}
    <p class="text-muted">{query ? "No leagues match your search." : "No public leagues yet. Start one, or open an invite link from a commissioner."}</p>
  {/each}
</div>
