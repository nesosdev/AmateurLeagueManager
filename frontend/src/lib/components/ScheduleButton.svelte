<script lang="ts">
  import { Button } from "$lib/components/ui/button";
  import { canSchedule, openModal } from "$lib/league.svelte";
</script>

{#if canSchedule()}
  <Button onclick={() => openModal("new-game")}>＋ Schedule game</Button>
{:else}
  <Button variant="secondary" href="#schedule">View schedule ↗</Button>
{/if}
