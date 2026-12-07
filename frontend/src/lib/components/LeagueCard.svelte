<script lang="ts">
  import type { League } from "$lib/api";
  import LeagueJoinRequest from "$lib/components/LeagueJoinRequest.svelte";
  import LeaguePrivacy from "$lib/components/LeaguePrivacy.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, commissioner, selectLeague } from "$lib/league.svelte";
  import { card } from "$lib/styles";
  import { cn } from "$lib/utils";

  let { league, inviteCode = null }: { league: League; inviteCode?: string | null } = $props();

  const current = $derived(league.id === app.league.current.id);

  async function open() {
    await selectLeague(league.id);
    location.hash = "#overview";
  }
</script>

<article class={cn(card, current && "border-green-edge")}>
  <span class="mini-label">{league.sport.toUpperCase()} · {league.season.toUpperCase()}{league.inviteOnly ? " · PRIVATE" : ""}</span>
  <h2 class="mt-2 break-words">{league.name}</h2>
  <p class="mt-2 text-[11px] text-muted">Commissioner: {league.commissioner || "Not assigned"}</p>
  <LeagueJoinRequest {league} inviteCode={inviteCode ?? (current ? app.league.inviteCode : null)} />
  {#if current && commissioner()}<LeaguePrivacy league={app.league.current} />{/if}
  <div class="mt-[22px] flex items-center justify-between gap-3 border-t border-line pt-[17px] text-[11px]">
    <span>{league.teamCount} {league.teamCount === 1 ? "team" : "teams"}</span>
    {#if current}
      <span class="text-green">Viewing now</span>
    {:else}
      <Button variant="text" onclick={open}>Open league ↗</Button>
    {/if}
  </div>
</article>
