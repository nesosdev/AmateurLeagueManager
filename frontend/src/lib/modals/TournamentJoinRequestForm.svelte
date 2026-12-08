<script lang="ts">
  import { api } from "$lib/api";
  import { Label } from "$lib/components/ui/label";
  import SelectField from "$lib/components/SelectField.svelte";
  import { app, managedTeamIds, modal, tournament } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  const parent = tournament(modal.id);
  if (!parent) {
    throw new Error("Tournament not found.");
  }
  let teamId = $state("");
  const availableTeams = $derived(
    app.league.teams.filter(
      (team) =>
        team.leagueId === parent.leagueId &&
        managedTeamIds().includes(team.id) &&
        !parent.teamIds.includes(team.id) &&
        !app.league.tournamentJoinRequests.some((request) => request.tournamentId === parent.id && request.teamId === team.id && request.status === "PENDING"),
    ),
  );
  const options = $derived([{ value: "", label: "Choose a team" }, ...availableTeams.map((team) => ({ value: team.id, label: team.name }))]);

  async function save() {
    if (!teamId) {
      throw new Error("Choose a team to enter.");
    }
    await api(`/tournaments/${modal.id}/join-requests`, "POST", { teamId });
    return "Tournament entry request sent. The tournament commissioner may replace a current team if it is approved.";
  }
</script>

<FormDialog title="Request tournament entry" submitText="Send request" onsubmit={save}>
  <p class={formHelp}>Choose a team you manage in {parent.name}'s league. An approved request fills an open slot; if the tournament is full, the commissioner chooses a participant to replace.</p>
  <div class={formGrid}>
    <Label class="col-span-full">Team<SelectField bind:value={teamId} {options} label="Team to enter" /></Label>
  </div>
</FormDialog>
