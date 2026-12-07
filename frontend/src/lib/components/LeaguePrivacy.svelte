<script lang="ts">
  import { api, type League } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { act, app, showToast } from "$lib/league.svelte";

  let { league }: { league: League } = $props();

  let saving = $state(false);
  const link = $derived(`${location.origin}${location.pathname}#invite/${app.league.inviteCode ?? ""}`);
  const options = [
    { inviteOnly: false, label: "Public", message: "League is public. Teams can find it on the Leagues page." },
    { inviteOnly: true, label: "Private", message: "League is private. Share the invite link so teams can join." },
  ];

  async function choose(inviteOnly: boolean, message: string) {
    if (saving || league.inviteOnly === inviteOnly) {
      return;
    }
    saving = true;
    await act(() => api(`/leagues/${league.id}/privacy`, "PUT", { inviteOnly }), message);
    saving = false;
  }

  async function copy() {
    try {
      await navigator.clipboard.writeText(link);
      showToast("Invite link copied.");
    } catch {
      showToast("Could not copy. Select the link and copy it instead.");
    }
  }
</script>

<div class="mt-4 grid gap-3 border-t border-line pt-4 text-[11px]">
  <div class="flex flex-wrap items-center justify-between gap-2">
    <span class="text-muted">Who can find it</span>
    <div role="group" aria-label="League visibility" class="flex gap-1.5">
      {#each options as option (option.label)}
        <Button variant="filter" aria-pressed={league.inviteOnly === option.inviteOnly} disabled={saving} onclick={() => void choose(option.inviteOnly, option.message)}>{option.label}</Button>
      {/each}
    </div>
  </div>
  {#if league.inviteOnly}
    <label class="grid gap-1.5 text-muted">
      Invite link
      <input readonly value={link} onfocus={(event) => event.currentTarget.select()} class="rounded-md border border-edge bg-surface px-3 py-2 text-soft" />
    </label>
    <Button variant="text" class="justify-self-start" onclick={() => void copy()}>Copy invite link</Button>
  {/if}
</div>
