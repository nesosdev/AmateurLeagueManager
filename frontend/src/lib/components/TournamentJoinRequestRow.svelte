<script lang="ts">
  import { api, type TournamentJoinRequest } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import SelectField from "$lib/components/SelectField.svelte";
  import { act } from "$lib/league.svelte";

  let { request, teams, needsReplacement }: { request: TournamentJoinRequest; teams: { id: string; name: string }[]; needsReplacement: boolean } = $props();
  let replaceTeamId = $state("");
  let saving = $state(false);
  const options = $derived([{ value: "", label: "Choose a team to replace" }, ...teams.map((team) => ({ value: team.id, label: team.name }))]);

  async function decide(approve: boolean) {
    saving = true;
    const success = await act(
      () => api(`/tournament-join-requests/${request.id}/decision`, "POST", { approve, replaceTeamId: approve && needsReplacement ? replaceTeamId : null }),
      approve ? `${request.teamName} joined the tournament.` : `Denied ${request.teamName}'s tournament request.`,
    );
    if (!success) {
      saving = false;
    }
  }
</script>

<li class="grid gap-3 border-line px-4 py-3 not-last:border-b sm:grid-cols-[1fr_auto] sm:items-center">
  <div>
    <strong class="block text-sm">{request.teamName}</strong>
    <span class="text-[11px] text-muted">Requested by {request.requestedBy}</span>
  </div>
  <div class="flex flex-wrap items-center gap-2">
    {#if needsReplacement}<SelectField bind:value={replaceTeamId} {options} label="Team to replace" class="w-52" />{/if}
    <Button size="small" disabled={saving || (needsReplacement && !replaceTeamId)} onclick={() => void decide(true)}>Approve</Button>
    <Button variant="danger" size="small" disabled={saving} onclick={() => void decide(false)}>Deny</Button>
  </div>
</li>
