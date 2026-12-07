<script lang="ts">
  import type { Snippet } from "svelte";
  import { api } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { act } from "$lib/league.svelte";

  let { title, path, children }: { title: string; path: string; children: Snippet } = $props();

  let saving = $state(false);

  async function decide(approve: boolean) {
    saving = true;
    await act(() => api(path, "POST", { approve }), `${approve ? "Approved" : "Denied"} ${title}.`);
    saving = false;
  }
</script>

<li class="flex flex-wrap items-center justify-between gap-3 border-line px-5 py-4 not-last:border-b max-sm:p-4">
  <div class="min-w-0">
    <strong class="block text-sm break-words">{title}</strong>
    <div class="mt-1 text-[11px] leading-[1.7] text-muted">{@render children()}</div>
  </div>
  <div class="flex gap-2">
    <Button size="small" disabled={saving} aria-label="Approve {title}" onclick={() => void decide(true)}>Approve</Button>
    <Button variant="danger" size="small" disabled={saving} aria-label="Deny {title}" onclick={() => void decide(false)}>Deny</Button>
  </div>
</li>
