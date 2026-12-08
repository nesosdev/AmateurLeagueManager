<script lang="ts">
  import { cn } from "$lib/utils";

  let { count, label, class: className = "" }: { count: number; label: string; class?: string } = $props();
</script>

{#if count}
  <span class={cn("relative grid min-w-4 place-items-center rounded-full bg-green px-1 text-[9px] leading-4 font-bold text-ink", className)}>{count}<span class="sr-only"> {label}</span></span>
{/if}
