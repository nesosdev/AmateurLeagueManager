<script lang="ts">
<<<<<<< HEAD
    import { api, apiBlob } from "$lib/api";
    import { Button } from "$lib/components/ui/button";
    import {
      app,
      openModal,
      refresh,
      showToast,
    } from "$lib/league.svelte";
=======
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

  const accountTeams = () =>
    app.session.memberships
      .map((membership) => teamName(membership.teamId))
      .filter(Boolean)
      .join(", ");
>>>>>>> 0555a27103a46dfe72c2eae116fbc8f08e096ece

  let profileOpen = $state(false);
  let profilePhoto = $state("");
  let photoInput = $state<HTMLInputElement>();
  let photoRequest = 0;
  
  const profileName = $derived(
      app.session.displayName || app.session.username
    );

    const profileRole = $derived(
      app.session.commissioner
        ? "Commissioner"
        : app.session.memberships.some((membership) => membership.role === "MANAGER")
          ? "Manager"
          : "Player"
    );

    const profileTeams = $derived(
      app.session.memberships.map((membership) => membership.teamName).join(", ") ||
        "No team yet"
    );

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
</script>

<div class="flex items-center gap-2.5">
  {#if app.session.username}
<<<<<<< HEAD

=======
>>>>>>> 0555a27103a46dfe72c2eae116fbc8f08e096ece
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
<<<<<<< HEAD
                {profileTeams}
=======
                {accountTeams() || "League account"}
>>>>>>> 0555a27103a46dfe72c2eae116fbc8f08e096ece
              </span>
            </div>
          </div>

          <div class="my-3 border-t border-line"></div>

          <div class="flex items-center justify-between text-xs">
            <span class="text-muted">Current role</span>
<<<<<<< HEAD
            <strong>{profileRole}</strong>
=======
            <strong>{accountRole()}</strong>
>>>>>>> 0555a27103a46dfe72c2eae116fbc8f08e096ece
          </div>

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
