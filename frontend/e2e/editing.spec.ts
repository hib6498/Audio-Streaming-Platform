import { expect, test } from "./support/test";

test("my uploads can be filtered and shows why one failed", async ({ page, backend, signIn }) => {
  await signIn("/uploads");
  await expect(page.getByRole("heading", { name: "My uploads" })).toBeVisible();
  await page.getByRole("group", { name: "Filter by status" }).getByRole("button", { name: "Failed" }).click();
  await expect.poll(() => backend.requests("/me/tracks").at(-1)?.query.get("status")).toBe("FAILED");
  await expect(page.getByText("ffmpeg exited 1")).toBeVisible();
});

test("a track is edited in a keyboard friendly dialog", async ({ page, backend, signIn }) => {
  await signIn("/uploads");
  const edit = page.getByRole("button", { name: "Edit Track 1", exact: true });
  const dialog = page.getByRole("dialog", { name: "Edit track" });

  await edit.click();
  await expect(dialog).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(dialog).toHaveCount(0);
  await expect(edit).toBeFocused();

  await edit.click();
  await dialog.getByLabel("Track name").fill("Track 1 (v2)");
  const picker = dialog.getByRole("combobox", { name: "Featured artists" });
  await picker.fill("bo");
  await expect(dialog.getByRole("option", { name: /Bobby/ })).toBeVisible();
  await picker.press("Escape");
  await expect(dialog.getByRole("option")).toHaveCount(0);
  await expect(dialog).toBeVisible();

  await picker.press("ArrowDown");
  await dialog.getByRole("option", { name: /@bo$/ }).click();
  await expect(dialog.getByRole("button", { name: "Remove Bo", exact: true })).toHaveCount(1);
  await dialog.getByRole("button", { name: "Save" }).click();
  await expect(dialog).toHaveCount(0);

  expect(backend.trackPatches).toEqual([
    { path: "/tracks/1", body: { title: "Track 1 (v2)", featuredArtistIds: [9] } },
  ]);
});

test("a track is deleted only after confirming", async ({ page, backend, signIn }) => {
  await signIn("/uploads");
  const remove = page.getByRole("button", { name: "Delete Track 1", exact: true });
  const confirm = page.getByRole("dialog", { name: "Delete track" });

  await remove.click();
  await confirm.getByRole("button", { name: "Cancel" }).click();
  await expect(confirm).toHaveCount(0);
  expect(backend.deletedTracks).toEqual([]);

  await remove.click();
  await confirm.getByRole("button", { name: "Delete" }).click();
  await expect(confirm).toHaveCount(0);
  expect(backend.deletedTracks).toEqual(["/tracks/1"]);
});

test("the profile description can be changed", async ({ page, backend, signIn }) => {
  await signIn("/user/7");
  await page.getByRole("button", { name: "Edit description" }).click();
  const dialog = page.getByRole("dialog", { name: "Edit description" });
  await dialog.getByLabel("About you").fill("Hello from Ada");
  await dialog.getByRole("button", { name: "Save" }).click();
  await expect(dialog).toHaveCount(0);
  expect(backend.profilePatch).toEqual({ description: "Hello from Ada" });
});

test("a playlist can be renamed and deleted", async ({ page, backend, signIn }) => {
  await signIn("/playlist/5");
  await page.getByRole("button", { name: "Edit playlist" }).click();
  const dialog = page.getByRole("dialog", { name: "Edit playlist" });
  await dialog.getByLabel("Title").fill("Road trip 2");
  await dialog.getByLabel("Description").fill("");
  await dialog.getByRole("button", { name: "Save" }).click();
  await expect(dialog).toHaveCount(0);
  expect(backend.playlistPatch).toEqual({ title: "Road trip 2", description: null });

  await page.getByRole("button", { name: "Delete playlist" }).click();
  await page.getByRole("dialog", { name: "Delete playlist" }).getByRole("button", { name: "Delete" }).click();
  await expect(page).toHaveURL("/user/7");
  expect(backend.playlistDeleted).toBe(true);
});
