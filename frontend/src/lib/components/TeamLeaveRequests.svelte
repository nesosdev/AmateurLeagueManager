<script lang="ts">
  import { api } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { refresh, showToast } from "$lib/league.svelte";
  import { panel } from "$lib/styles";

  type LeaveRequest = {
    id: string;
    teamId: string;
    teamName: string;
    participantName: string;
    status: "PENDING" | "APPROVED" | "DENIED";
    requestedAt: string;
  };

  let { teamId, isPlayer, isManager }: { teamId: string; isPlayer: boolean; isManager: boolean } = $props();
  let ownRequests = $state<LeaveRequest[]>([]);
  let incoming = $state<LeaveRequest[]>([]);
  let loading = $state(true);
  let saving = $state(false);
  let error = $state("");

  const ownRequest = $derived(ownRequests.find((request) => request.teamId === teamId));

  async function load() {
    loading = true;
    error = "";
    try {
      const results = await Promise.all([isPlayer ? api<LeaveRequest[]>("/leave-requests") : Promise.resolve([]), isManager ? api<LeaveRequest[]>(`/teams/${teamId}/leave-requests`) : Promise.resolve([])]);
      ownRequests = results[0];
      incoming = results[1];
    } catch (cause) {
      error = cause instanceof Error ? cause.message : "Unable to load leave requests.";
    } finally {
      loading = false;
    }
  }

  async function requestLeave() {
    saving = true;
    error = "";
    try {
      await api("/leave-requests", "POST", { teamId });
      showToast("Leave request sent to the team's manager.");
      await load();
    } catch (cause) {
      error = cause instanceof Error ? cause.message : "Unable to send leave request.";
    } finally {
      saving = false;
    }
  }

  async function decide(request: LeaveRequest, approve: boolean) {
    saving = true;
    error = "";
    try {
      await api(`/leave-requests/${request.id}/decision`, "POST", { approve });
      showToast(approve ? `${request.participantName} has left the roster.` : `Denied ${request.participantName}'s leave request.`);
      await refresh();
      await load();
    } catch (cause) {
      error = cause instanceof Error ? cause.message : "Unable to update leave request.";
    } finally {
      saving = false;
    }
  }

  $effect(() => {
    void load();
  });
</script>

{#if isPlayer || isManager}
  <section class={`${panel} mb-6 p-5`} aria-label="Team leave requests">
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="text-xl">Leave requests</h2>
        {#if isPlayer}<p class="mt-1 text-xs text-muted">Request manager approval to leave this team.</p>{/if}
      </div>
      <Button variant="secondary" onclick={load} disabled={loading}>Refresh requests</Button>
    </div>
    {#if error}<p role="alert" class="mb-3 text-sm text-red-300">{error}</p>{/if}
    {#if loading}<p role="status" class="text-muted">Loading requests…</p>
    {:else}
      {#if isPlayer}
        <div class="mb-4 flex flex-wrap items-center justify-between gap-3 rounded border border-line p-3">
          {#if ownRequest?.status === "PENDING"}
            <p class="text-sm">Your leave request is <strong>Pending</strong>.</p>
          {:else if ownRequest?.status === "DENIED"}
            <p class="text-sm">Your last leave request was <strong>Denied</strong>. You can send another request.</p>
          {:else if ownRequest?.status === "APPROVED"}
            <p class="text-sm">Your leave request was approved.</p>
          {:else}
            <p class="text-sm">You are on this team's roster.</p>
          {/if}
          {#if ownRequest?.status !== "PENDING" && ownRequest?.status !== "APPROVED"}
            <Button variant="danger" onclick={requestLeave} disabled={saving}>Request to leave</Button>
          {/if}
        </div>
      {/if}
      {#if isManager}
        {#if incoming.length}
          <ul class="divide-y divide-line">
            {#each incoming as request (request.id)}
              <li class="flex flex-wrap items-center justify-between gap-3 py-3">
                <div>
                  <strong>{request.participantName}</strong>
                  <p class="mt-1 text-xs text-muted">Pending · {new Date(request.requestedAt + "Z").toLocaleDateString()}</p>
                </div>
                <div class="flex gap-2">
                  <Button size="small" onclick={() => void decide(request, true)} disabled={saving}>Approve</Button>
                  <Button variant="danger" size="small" onclick={() => void decide(request, false)} disabled={saving}>Deny</Button>
                </div>
              </li>
            {/each}
          </ul>
        {:else}
          <p class="text-sm text-muted">No pending leave requests.</p>
        {/if}
      {/if}
    {/if}
  </section>
{/if}
