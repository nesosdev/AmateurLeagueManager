<script lang="ts">
  import { api, type TournamentInput } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { Input } from "$lib/components/ui/input";
  import { Label } from "$lib/components/ui/label";
  import { app, commissioner, leagueTeams, modal, tournament } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  const league = app.league.current;
  const editing = modal.kind === "edit-tournament";
  const current = editing ? tournament(modal.id) : undefined;

  let name = $state(current?.name ?? "");
  let season = $state(current?.season ?? league.season);
  let teamIds = $state<string[]>(current?.teamIds ?? []);
  const availableTeams = $derived.by(() => {
    const selectedTeams = teamIds.map((id) => app.league.teams.find((t) => t.id === id)).filter((t) => t !== undefined);
    return [...new Map([...leagueTeams(), ...selectedTeams].map((t) => [t.id, t] as const)).values()];
  });

  const toggle = (id: string) => (teamIds = teamIds.includes(id) ? teamIds.filter((t) => t !== id) : [...teamIds, id]);

  async function save() {
    const input: TournamentInput = { name, season, teamIds };
    await api(editing ? `/tournaments/${modal.id}` : `/leagues/${league.id}/tournaments`, editing ? "PUT" : "POST", input);
    location.hash = "#tournaments";
    if (editing) {
      return "Tournament updated. Scheduled matches involving removed teams were cancelled; completed results remain in the record.";
    }
    return commissioner() ? "Tournament created. Schedule its semifinals next." : "Tournament sent to the league commissioner for approval.";
  }
</script>

<FormDialog title={editing ? "Edit tournament" : "Create a tournament"} submitText={editing ? "Save changes" : "Create tournament"} onsubmit={save}>
  <p class={formHelp}>
    {#if editing}
      Update the name or participants. Removing a team cancels its scheduled tournament matches. Completed results stay in the record.
    {:else}
      You run the tournament: pick four {league.name} teams, then schedule two semifinals and a championship.
      {#if !commissioner()}The league commissioner approves it before matches can be scheduled.{/if}
    {/if}
  </p>
  <div class={formGrid}>
    <Label class="col-span-full">Tournament name<Input bind:value={name} maxlength={60} placeholder="e.g. Spring Classic" required /></Label>
    <Label>League<Input value={league.name} disabled /></Label>
    <Label>Season<Input bind:value={season} maxlength={30} required /></Label>
    <fieldset class="col-span-full grid gap-2 text-[11px] text-soft max-sm:text-[10px]">
      <legend class="mb-2">Teams ({teamIds.length} of 4)</legend>
      <div class="flex flex-wrap gap-2">
        {#each availableTeams as t (t.id)}
          <Button variant="filter" aria-pressed={teamIds.includes(t.id)} disabled={teamIds.length === 4 && !teamIds.includes(t.id)} onclick={() => toggle(t.id)}>{t.name}</Button>
        {/each}
      </div>
    </fieldset>
  </div>
</FormDialog>
