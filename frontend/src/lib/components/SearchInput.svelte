<script lang="ts">
  import { Input } from "$lib/components/ui/input";
  import { toolbarField } from "$lib/styles";
  import { cn } from "$lib/utils";

  let { value = $bindable(), label }: { value: string; label: string } = $props();
</script>

<Input type="search" bind:value placeholder="{label}…" aria-label={label} class={cn(toolbarField, "max-sm:flex-1")} />
