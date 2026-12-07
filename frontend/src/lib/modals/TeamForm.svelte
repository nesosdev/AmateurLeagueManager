<script lang="ts">
  import { api, type Team, type TeamInput } from "$lib/api";
  import { Input } from "$lib/components/ui/input";
  import { Label } from "$lib/components/ui/label";
  import { app, commissioner, modal, team } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  const existing = modal.kind === "edit-team" ? team(modal.id) : undefined;
  const league = app.league.current;
  const addToLeague = !existing && commissioner();

  let name = $state(existing?.name ?? "");
  let abbreviation = $state(existing?.abbreviation ?? "");
  let color = $state(existing?.color ?? "#b4ed62");
  let manager = $state(existing?.manager ?? "");

  async function save() {
    const input: TeamInput = { name, abbreviation, color, manager };
    if (existing) {
      await api(`/teams/${existing.id}`, "PUT", input);
      return "Team details updated.";
    }
    if (addToLeague) {
      await api(`/leagues/${league.id}/teams`, "POST", input);
      return `Your new team is in ${league.name}.`;
    }
    const created = await api<Team>("/teams", "POST", input);
    location.hash = `#team/${created.id}`;
    return "Your new team is ready, and you're its manager.";
  }
</script>

<FormDialog title={existing ? "Edit team details" : addToLeague ? "Bring a team to the league" : "Create a team"} submitText={existing ? "Save team" : "Create team"} onsubmit={save}>
  <p class={formHelp}>
    {#if existing}
      Players and games stay with the team when its name changes.
    {:else if addToLeague}
      The team joins {league.name} for the {league.season} season.
    {:else}
      You'll manage this team. It starts without a league; ask to join one from the Leagues page.
    {/if}
  </p>
  <div class={formGrid}>
    <Label class="col-span-full">Team name<Input bind:value={name} maxlength={60} placeholder="e.g. Oakwood Owls" required /></Label>
    <Label>Abbreviation<Input bind:value={abbreviation} minlength={2} maxlength={3} pattern={"[A-Za-z]{2,3}"} placeholder="OO" required /></Label>
    <Label>Team color<Input type="color" bind:value={color} /></Label>
    {#if addToLeague}
      <Label class="col-span-full">Manager name<Input bind:value={manager} maxlength={60} required /></Label>
    {/if}
  </div>
</FormDialog>
