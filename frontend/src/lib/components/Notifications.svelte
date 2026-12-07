<script lang="ts">
  import Bell from "@lucide/svelte/icons/bell";
  import { api, type Notification } from "$lib/api";
  import CountBadge from "$lib/components/CountBadge.svelte";
  import { Button } from "$lib/components/ui/button";
  import { date } from "$lib/format";
  import { act, app, rememberLeague } from "$lib/league.svelte";
  import { cn } from "$lib/utils";

  let open = $state(false);
  let root = $state<HTMLDivElement>();
  let bell = $state<HTMLButtonElement>();
  const unread = $derived(app.session.notifications.filter((n) => !n.read).length);

  async function follow(notification: Notification) {
    open = false;
    const read = async () => {
      if (!notification.read) {
        await api(`/notifications/${notification.id}/read`, "POST");
      }
      if (notification.leagueId) {
        rememberLeague(notification.leagueId);
      }
    };
    if (await act(read)) {
      location.hash = notification.link;
    }
  }

  function closeOutside(event: MouseEvent) {
    if (open && !root?.contains(event.target as Node)) {
      open = false;
    }
  }

  function closeOnEscape(event: KeyboardEvent) {
    if (open && event.key === "Escape") {
      open = false;
      bell?.focus();
    }
  }
</script>

<svelte:window onkeydown={closeOnEscape} onclick={closeOutside} />

<div class="relative max-sm:static" bind:this={root}>
  <button bind:this={bell} type="button" aria-expanded={open} onclick={() => (open = !open)} class="relative grid size-[30px] place-items-center rounded-full border border-edge text-soft transition hover:bg-panel-hover">
    <Bell class="size-[15px]" strokeWidth={1.8} />
    <span class="sr-only">Notifications</span>
    <CountBadge count={unread} label="unread" class="absolute -top-1.5 -right-1.5" />
  </button>
  {#if open}
    <div class="absolute top-full right-0 z-50 mt-2 w-80 overflow-hidden rounded-xl border border-line bg-surface shadow-xl max-sm:inset-x-[18px] max-sm:w-auto">
      <div class="flex items-center justify-between gap-3 border-b border-line px-4 py-2">
        <strong class="text-xs">Notifications</strong>
        {#if unread}<Button variant="text" onclick={() => void act(() => api("/notifications/read", "POST"))}>Mark all read</Button>{/if}
      </div>
      <ul class="max-h-96 overflow-y-auto">
        {#each app.session.notifications as notification (notification.id)}
          <li class="border-line not-last:border-b">
            <button type="button" class={cn("block w-full px-4 py-3 text-left text-xs leading-[1.6] hover:bg-panel-hover", !notification.read && "bg-green-tint")} onclick={() => void follow(notification)}>
              {notification.message}
              <span class="mt-1 block text-[10px] text-muted">{date(notification.createdAt, { hour: "numeric", minute: "2-digit", timeZone: undefined })}{notification.read ? "" : " · New"}</span>
            </button>
          </li>
        {:else}
          <li class="px-4 py-6 text-center text-xs text-muted">Nothing new yet.</li>
        {/each}
      </ul>
    </div>
  {/if}
</div>
