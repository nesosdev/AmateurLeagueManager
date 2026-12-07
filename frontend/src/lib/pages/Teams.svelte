<script lang="ts">
  import PageHeading from "$lib/components/PageHeading.svelte";
  import SearchInput from "$lib/components/SearchInput.svelte";
  import TeamBadge from "$lib/components/TeamBadge.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, leagueTeams, openModal, playerCount, record } from "$lib/league.svelte";
  import { card, toolbar } from "$lib/styles";
  import { cn } from "$lib/utils";

  let query = $state("");

  const teams = $derived(leagueTeams().filter((t) => `${t.name} ${t.manager}`.toLowerCase().includes(query.toLowerCase())));
</script>

<PageHeading eyebrow="THE NEIGHBORHOOD LINEUP" title="Teams & rosters" description="Meet the people who make {app.league.current.name}.">
  {#snippet action()}
    {#if app.session.username}
      <Button onclick={() => openModal("new-team")}>＋ Create team</Button>
    {/if}
  {/snippet}
</PageHeading>

<div class={toolbar}>
  <SearchInput bind:value={query} label="Search teams or managers" />
</div>
<div class="grid grid-cols-3 gap-[18px] max-lg:grid-cols-2 max-sm:grid-cols-1">
  {#each teams as t (t.id)}
    <a class={cn(card, "transition-[border-color] duration-150 hover:border-green-edge max-sm:grid max-sm:grid-cols-[65px_1fr] max-sm:gap-x-[17px]")} href="#team/{t.id}">
      <TeamBadge id={t.id} size="large" class="max-sm:row-span-2" />
      <h2 class="mt-[17px] max-sm:mt-[5px]">{t.name}</h2>
      <p class="mt-2 text-[11px] text-muted">Managed by {t.manager}</p>
      <div class="mt-[22px] flex items-center justify-between border-t border-line pt-[17px] text-[11px] max-sm:col-span-full">
        <span>{record(t.id)} &nbsp; · &nbsp; {playerCount(t.id)} players</span>
        <span class="text-green">View roster ↗</span>
      </div>
    </a>
  {:else}
    <p class="text-muted">{query ? "No teams match your search." : "No teams in this league yet."}</p>
  {/each}
</div>
