<script lang="ts">
  import { api, type PlayerInput } from "$lib/api";
  import SelectField from "$lib/components/SelectField.svelte";
  import { Input } from "$lib/components/ui/input";
  import { Label } from "$lib/components/ui/label";
  import { positions } from "$lib/format";
  import { modal, teamName } from "$lib/league.svelte";
  import { formGrid, formHelp } from "$lib/styles";
  import FormDialog from "./FormDialog.svelte";

  const teamId = modal.id;
  const customPositionValue = "__CUSTOM__";
  let name = $state("");
  let positionSelection = $state("QB");
  let customPosition = $state("");
  let number = $state<number | null>(null);
  const positionOptions = [...positions.map((p) => ({ value: p, label: p })), { value: customPositionValue, label: "Custom…" }];
  const position = $derived(positionSelection === customPositionValue ? customPosition.trim() : positionSelection);

  async function add() {
    const input: PlayerInput = { name, position, number: Number(number) };
    await api(`/teams/${teamId}/players`, "POST", input);
    return "Player added to the roster.";
  }
</script>

<FormDialog title="Add to the roster" submitText="Add player" onsubmit={add}>
  <p class={formHelp}>
    {teamName(teamId)} · Jersey numbers must be unique within this team.
  </p>
  <div class={formGrid}>
    <Label class="col-span-full">Player name<Input bind:value={name} maxlength={60} required /></Label>
    <Label>Position<SelectField bind:value={positionSelection} options={positionOptions} /></Label>
    {#if positionSelection === customPositionValue}
      <Label>Custom position<Input bind:value={customPosition} maxlength={30} pattern="[A-Za-z0-9][A-Za-z0-9 /+.-]*" placeholder="e.g. Long snapper" required /></Label>
    {/if}
    <Label>Jersey number<Input type="number" min="0" max="99" bind:value={number} required /></Label>
  </div>
</FormDialog>
