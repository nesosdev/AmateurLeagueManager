<script lang="ts">
  import { api, type League } from "$lib/api";
  import SelectField from "$lib/components/SelectField.svelte";
  import { Button } from "$lib/components/ui/button";
  import { titleCase } from "$lib/format";
  import { act, app, belongsToLeague, requestableTeamIds, teamName } from "$lib/league.svelte";

  let { league, inviteCode }: { league: League; inviteCode: string | null } = $props();

  let teamId = $state("");
  let saving = $state(false);

  const history = $derived(app.session.leagueRequests.filter((r) => r.leagueId === league.id));
  const teamIds = $derived(requestableTeamIds());
  const chosen = $derived(teamIds.length === 1 ? teamIds[0] : teamIds.includes(teamId) ? teamId : "");
  const options = $derived([{ value: "", label: "Choose your team" }, ...teamIds.map((id) => ({ value: id, label: teamName(id) }))]);

  async function send(path: string, method: string, message: string, body?: object) {
    saving = true;
    if (await act(() => api(path, method, body), message)) {
      teamId = "";
    }
    saving = false;
  }

  function submit(event: SubmitEvent) {
    event.preventDefault();
    void send(`/leagues/${league.id}/requests`, "POST", `Request sent to the ${league.name} commissioner.`, { teamId: chosen, inviteCode });
  }
</script>

{#each history as request (request.id)}
  <p class="mt-2 flex items-center gap-2 text-[11px] text-muted">
    {request.teamName}: <span class="text-soft">{titleCase(request.status)}</span>
    {#if request.status === "PENDING"}
      <Button variant="danger" disabled={saving} onclick={() => void send(`/league-requests/${request.id}`, "DELETE", "Request withdrawn.")}>Withdraw</Button>
    {/if}
  </p>
{/each}
{#if teamIds.length && league.inviteOnly && !inviteCode}
  <p class="mt-4 text-[11px] text-muted">Private league. Ask its commissioner for an invite link to enter a team.</p>
{:else if teamIds.length}
  <form onsubmit={submit} class="mt-4 flex flex-wrap items-center gap-2">
    {#if teamIds.length > 1}
      <SelectField bind:value={teamId} {options} label="Team to enter" class="w-auto min-w-0 flex-1" />
    {/if}
    <Button type="submit" size="small" disabled={!chosen || saving}>Request to join</Button>
  </form>
{:else if app.session.username && !belongsToLeague(league.id) && !history.length}
  <p class="mt-4 text-[11px] text-muted">Create a team first, then request to join this league. The commissioner must approve the request.</p>
{/if}
