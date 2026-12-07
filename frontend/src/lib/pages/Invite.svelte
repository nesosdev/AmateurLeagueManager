<script lang="ts">
  import { api, type League } from "$lib/api";
  import EmptyState from "$lib/components/EmptyState.svelte";
  import LeagueCard from "$lib/components/LeagueCard.svelte";
  import PageHeading from "$lib/components/PageHeading.svelte";
  import { Button } from "$lib/components/ui/button";
  import { app, openModal, requestableTeamIds } from "$lib/league.svelte";

  let { code }: { code: string } = $props();

  let league = $state<League>();
  let error = $state("");

  $effect(() => {
    if (app.session.username) {
      api<League>(`/invites/${encodeURIComponent(code)}`)
        .then((found) => (league = found))
        .catch((cause: unknown) => (error = (cause as Error).message));
    }
  });
</script>

<PageHeading eyebrow="LEAGUE INVITE" title="Join a league" description="A commissioner shared this link so your team can enter their league." />

{#if !app.session.username}
  <EmptyState title="Sign in to use this invite" description="Invites are for team managers. Sign in, then enter your team.">
    {#snippet action()}<Button onclick={() => openModal("login")}>Sign in ↗</Button>{/snippet}
  </EmptyState>
{:else if error}
  <EmptyState title="Invite not found" description={error} />
{:else if league}
  <div class="max-w-[420px]">
    <LeagueCard {league} inviteCode={code} />
    {#if !requestableTeamIds().length && !app.session.leagueRequests.some((r) => r.leagueId === league?.id)}
      <p class="mt-4 text-[11px] leading-[1.7] text-muted">You need a team without a league to send a request. Create one from the Teams page, then open this link again.</p>
    {/if}
  </div>
{/if}
