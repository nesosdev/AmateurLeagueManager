<script lang="ts">
  import { api, type TournamentInput } from "$lib/api";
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

  async function save() {
    const input: TournamentInput = { name, season, teamIds };
    await api(editing ? `/tournaments/${modal.id}` : `/leagues/${league.id}/tournaments`, editing ? "PUT" : "POST", input);
    location.hash = "#tournaments";
    if (editing) {
      return "Tournament updated. Scheduled matches involving removed teams were cancelled; completed results remain in the record.";
    }
    return commissioner() ? "Tournament created. Fill all four team slots before scheduling matches." : "Tournament sent to the league commissioner for approval.";
  }
</script>

<FormDialog title={editing ? "Edit tournament" : "Create a tournament"} submitText={editing ? "Save changes" : "Create tournament"} onsubmit={save}>
  <p class={formHelp}>
    {#if editing}
      Update the name or participants, and leave up to four slots open. Removing a team cancels its scheduled tournament matches. Completed results stay in the record.
    {:else}
      Create the tournament with any number of teams up to four. You or the tournament commissioner can fill open slots later; matches can be scheduled once all four slots are filled.
      {#if !commissioner()}
        The league commissioner approves it before teams can join or matches can be scheduled.{/if}
    {/if}
  </p>
  <div class={formGrid}>
    <Label class="col-span-full">Tournament name<Input bind:value={name} maxlength={60} placeholder="e.g. Spring Classic" required /></Label>
    <Label>League<Input value={league.name} disabled /></Label>
    <Label>Season<Input bind:value={season} maxlength={30} required /></Label>
    <fieldset class="col-span-full grid gap-2 text-[11px] text-soft max-sm:text-[10px]">
      <legend class="mb-2">Participating teams ({teamIds.length} of 4 selected)</legend>
      <p class="text-muted">Select teams now, or leave slots open for teams to request entry later.</p>
      <div class="flex flex-wrap gap-2">
        {#each availableTeams as t (t.id)}
          <label class="flex cursor-pointer items-center gap-2 rounded-[5px] border border-edge bg-surface px-3.5 py-[9px] text-[11px] text-muted has-checked:border-green has-checked:bg-green has-checked:font-bold has-checked:text-ink">
            <input class="accent-green" type="checkbox" value={t.id} bind:group={teamIds} disabled={teamIds.length === 4 && !teamIds.includes(t.id)} />
            {t.name}
          </label>
        {:else}
          <p class="text-muted">No teams are in this league yet. You can leave all four slots open.</p>
        {/each}
      </div>
    </fieldset>
  </div>
</FormDialog>
