<script lang="ts">
  import { api, type League } from "$lib/api";
  import SelectField from "$lib/components/SelectField.svelte";
  import { Button } from "$lib/components/ui/button";
  import { titleCase } from "$lib/format";
  import { app, refresh, requestableTeamIds, showToast, teamName } from "$lib/league.svelte";

  let { league }: { league: League } = $props();

  let teamId = $state("");
  let saving = $state(false);
  let error = $state("");

  const history = $derived(app.session.leagueRequests.filter((r) => r.leagueId === league.id));
  const teamIds = $derived(requestableTeamIds());
  const chosen = $derived(teamIds.length === 1 ? teamIds[0] : teamIds.includes(teamId) ? teamId : "");
  const options = $derived([{ value: "", label: "Choose your team" }, ...teamIds.map((id) => ({ value: id, label: teamName(id) }))]);

  async function send(path: string, method: string, message: string, body?: object) {
    saving = true;
    error = "";
    try {
      await api(path, method, body);
      teamId = "";
      await refresh();
      showToast(message);
    } catch (cause) {
      error = (cause as Error).message;
    } finally {
      saving = false;
    }
  }

  function submit(event: SubmitEvent) {
    event.preventDefault();
    void send(`/leagues/${league.id}/requests`, "POST", `Request sent to the ${league.name} commissioner.`, { teamId: chosen });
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
{#if teamIds.length}
  <form onsubmit={submit} class="mt-4 flex flex-wrap items-center gap-2">
    {#if teamIds.length > 1}
      <SelectField bind:value={teamId} {options} label="Team to enter" class="w-auto min-w-0 flex-1" />
    {/if}
    <Button type="submit" size="small" disabled={!chosen || saving}>{teamIds.length === 1 ? `Enter ${teamName(chosen ?? "")}` : "Request to join"}</Button>
  </form>
{/if}
{#if error}<p role="alert" class="mt-2 text-[11px] text-error">{error}</p>{/if}
