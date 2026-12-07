<script lang="ts">
  import { api, type TournamentInput } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { Input } from "$lib/components/ui/input";
  import { Label } from "$lib/components/ui/label";
  import { app, commissioner, leagueTeams } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  const league = app.league.current;

  let name = $state("");
  let season = $state(league.season);
  let teamIds = $state<string[]>([]);

  const toggle = (id: string) => (teamIds = teamIds.includes(id) ? teamIds.filter((t) => t !== id) : [...teamIds, id]);

  async function save() {
    const input: TournamentInput = { name, season, teamIds };
    await api(`/leagues/${league.id}/tournaments`, "POST", input);
    location.hash = "#tournaments";
    return commissioner() ? "Tournament created. Schedule its semifinals next." : "Tournament sent to the league commissioner for approval.";
  }
</script>

<FormDialog title="Create a tournament" submitText="Create tournament" onsubmit={save}>
  <p class={formHelp}>
    You run the tournament: pick four {league.name} teams, then schedule two semifinals and a championship.
    {#if !commissioner()}The league commissioner approves it before matches can be scheduled.{/if}
  </p>
  <div class={formGrid}>
    <Label class="col-span-full">Tournament name<Input bind:value={name} maxlength={60} placeholder="e.g. Spring Classic" required /></Label>
    <Label>League<Input value={league.name} disabled /></Label>
    <Label>Season<Input bind:value={season} maxlength={30} required /></Label>
    <fieldset class="col-span-full grid gap-2 text-[11px] text-soft max-sm:text-[10px]">
      <legend class="mb-2">Teams ({teamIds.length} of 4)</legend>
      <div class="flex flex-wrap gap-2">
        {#each leagueTeams() as t (t.id)}
          <Button variant="filter" aria-pressed={teamIds.includes(t.id)} disabled={teamIds.length === 4 && !teamIds.includes(t.id)} onclick={() => toggle(t.id)}>{t.name}</Button>
        {/each}
      </div>
    </fieldset>
  </div>
</FormDialog>
