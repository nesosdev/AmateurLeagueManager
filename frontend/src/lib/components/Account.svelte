<script lang="ts">
  import { api, apiBlob } from "$lib/api";
  import { Button } from "$lib/components/ui/button";
  import { titleCase } from "$lib/format";
  import { app, commissioner, openModal, refresh, showToast, teamName } from "$lib/league.svelte";

  const accountRole = () => {
    if (commissioner()) {
      return "Commissioner";
    }

    const roles = [...new Set(app.session.memberships.map((membership) => membership.role))];
    return roles.length ? roles.map(titleCase).join(", ") : "League account";
  };

  const accountTeams = () => {
    const membershipTeams = app.session.memberships.map((membership) => membership.teamName || teamName(membership.teamId)).filter(Boolean);
    return [...new Set(membershipTeams)].join(", ");
  };

  let profileOpen = $state(false);
  let profilePhoto = $state("");
  let photoInput = $state<HTMLInputElement>();
  let editingName = $state(false);
  let nameDraft = $state("");
  let savingName = $state(false);
  let photoRequest = 0;
  

  const profileName = $derived(app.session.displayName || app.session.username);

  const profileTeams = $derived(accountTeams() || "No team yet");

  async function loadProfilePhoto() {
    const request = ++photoRequest;

    try {
      const image = await apiBlob("/profile-picture");

      // Ignore outdated requests, such as one finishing after sign-out.
      if (request !== photoRequest) {
        return;
      }

      if (profilePhoto) {
        URL.revokeObjectURL(profilePhoto);
      }

      profilePhoto = image ? URL.createObjectURL(image) : "";
    } catch (error) {
      if (request === photoRequest) {
        showToast((error as Error).message);
      }
    }
  }

  $effect(() => {
    const username = app.session.username;

    if (username) {
      void loadProfilePhoto();
    } else {
      photoRequest++;

      if (profilePhoto) {
        URL.revokeObjectURL(profilePhoto);
      }

      profilePhoto = "";
    }
  });

  async function signOut() {
    try {
      await api("/logout", "POST");
      profileOpen = false;
      await refresh();
      showToast("Signed out. You are viewing the public league.");
    } catch (error) {
      showToast((error as Error).message);
    }
  }

  async function handlePhotoChange(event: Event) {
    const input = event.currentTarget as HTMLInputElement;
    const file = input.files?.[0];

    if (!file) {
      return;
    }

    const allowedTypes = ["image/jpeg", "image/png", "image/gif", "image/webp"];

    if (!allowedTypes.includes(file.type)) {
      showToast("Please upload a JPEG, PNG, GIF, or WebP image.");
      input.value = "";
      return;
    }

    if (file.size > 5 * 1024 * 1024) {
      showToast("Profile pictures must be smaller than 5 MB.");
      input.value = "";
      return;
    }

    try {
      const formData = new FormData();
      formData.append("file", file);

      await api("/profile-picture", "POST", formData);

      await loadProfilePhoto();

      showToast("Profile picture saved!");
    } catch (error) {
      showToast((error as Error).message);
    } finally {
      input.value = "";
    }
  }
  function startNameEdit() {
      nameDraft = profileName;
      editingName = true;
  }

    function cancelNameEdit() {
      editingName = false;
      nameDraft = "";
    }

    async function saveName() {
      if (!nameDraft.trim()) {
        showToast("Please enter a display name.");
        return;
      }

      if (nameDraft.trim().length > 60) {
        showToast("Your display name must be 60 characters or fewer.");
        return;
      }

      savingName = true;

      try {
        await api("/profile/display-name", "POST", {
          displayName: nameDraft,
        });

        await refresh();

        editingName = false;
        showToast("Display name updated!");
      } catch (error) {
        showToast((error as Error).message);
      } finally {
        savingName = false;
      }
   }
</script>

<div class="flex items-center gap-2.5">
  {#if app.session.username}
    <div class="relative" role="presentation" onmouseenter={() => (profileOpen = true)} onmouseleave={() => (profileOpen = false)}>
      <button
        type="button"
        onclick={() => (profileOpen = !profileOpen)}
        aria-label="Open profile"
        aria-expanded={profileOpen}
        class="grid size-[30px] place-items-center overflow-hidden rounded-full border border-edge bg-green-tint text-xs font-bold text-green"
        title={profileName}
      >
        {#if profilePhoto}
          <img src={profilePhoto} alt="Profile" class="size-full rounded-full object-cover" />
        {:else}
          {profileName.charAt(0).toUpperCase()}
        {/if}
      </button>

      {#if profileOpen}
        <div class="absolute top-full right-0 z-50 mt-2 w-64 rounded-xl border border-line bg-surface p-4 shadow-xl">
          <div class="flex items-center gap-3">
            <div class="grid size-12 shrink-0 place-items-center overflow-hidden rounded-full border border-edge bg-green-tint text-lg font-bold text-green">
              {#if profilePhoto}
                <img src={profilePhoto} alt="Profile" class="size-full rounded-full object-cover" />
              {:else}
                {profileName.charAt(0).toUpperCase()}
              {/if}
            </div>

            <div class="min-w-0">
              <strong class="block truncate text-sm">
                {profileName}
              </strong>
              <span class="text-xs text-muted">
                {profileTeams}
              </span>
            </div>
          </div>

          <div class="my-3 border-t border-line"></div>
          
          <div class="flex items-center justify-between text-xs">
            <span class="text-muted">Current role</span>
            <strong>{accountRole()}</strong>
          </div>
          {#if editingName}
          <div class="mt-4 space-y-2">
            <label for="display-name" class="block text-xs font-medium">
              Display name
            </label>

            <input
              id="display-name"
              type="text"
              bind:value={nameDraft}
              maxlength="60"
              class="w-full rounded-md border border-line bg-surface px-3 py-2 text-sm outline-none focus:border-green"
              placeholder="Enter your name"
            />

            <div class="flex gap-2">
              <button
                type="button"
                onclick={saveName}
                disabled={savingName}
                class="flex-1 rounded-md bg-green px-3 py-2 text-xs font-medium text-white transition hover:opacity-90 disabled:opacity-50"
              >
                {savingName ? "Saving..." : "Save"}
              </button>

              <button
                type="button"
                onclick={cancelNameEdit}
                disabled={savingName}
                class="flex-1 rounded-md border border-line px-3 py-2 text-xs font-medium transition hover:bg-panel-hover"
              >
                Cancel
              </button>
            </div>
          </div>
        {:else}
          <button
            type="button"
            onclick={startNameEdit}
            class="mt-4 flex w-full items-center justify-center gap-2 rounded-md border border-line px-3 py-2 text-xs font-medium transition hover:bg-panel-hover"
          >
            Edit name
          </button>
        {/if}
          <button type="button" onclick={() => photoInput?.click()} class="mt-4 flex w-full items-center justify-center gap-2 rounded-md border border-line px-3 py-2 text-xs font-medium transition hover:bg-panel-hover"> Edit profile picture </button>

          <input bind:this={photoInput} type="file" accept="image/*" class="hidden" onchange={handlePhotoChange} />
        </div>
      {/if}
    </div>

    <Button variant="plain" onclick={signOut}>Sign out</Button>
  {:else}
    <Button variant="secondary" size="small" onclick={() => openModal("login")}>Sign in ↗</Button>
  {/if}
</div>
