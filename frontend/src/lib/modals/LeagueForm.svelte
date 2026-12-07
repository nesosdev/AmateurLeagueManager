<script lang="ts">
  import { api, type League, type LeagueInput } from "$lib/api";
  import { Input } from "$lib/components/ui/input";
  import { Label } from "$lib/components/ui/label";
  import { rememberLeague } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  let name = $state("");
  let sport = $state("");
  let season = $state("");

  async function save() {
    const input: LeagueInput = { name, sport, season };
    const league = await api<League>("/leagues", "POST", input);
    rememberLeague(league.id);
    location.hash = "#overview";
    return "Your league is ready, and you're its commissioner.";
  }
</script>

<FormDialog title="Start a league" submitText="Create league" onsubmit={save}>
  <p class={formHelp}>You become the league's commissioner. Add teams and schedule games once it's created.</p>
  <div class={formGrid}>
    <Label class="col-span-full">League name<Input bind:value={name} maxlength={60} placeholder="e.g. Northside Flag Football" required /></Label>
    <Label>Sport or competition<Input bind:value={sport} maxlength={40} placeholder="e.g. Flag football" required /></Label>
    <Label>Season<Input bind:value={season} maxlength={30} placeholder="e.g. Spring 2027" required /></Label>
  </div>
</FormDialog>
