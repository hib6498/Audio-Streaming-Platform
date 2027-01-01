import { png } from "./support/data";
import { expect, test } from "./support/test";

test("an unsupported file is refused before any request", async ({ page, backend, signIn }) => {
  await signIn("/upload");
  await page
    .locator("input[name=upload]")
    .setInputFiles({ name: "notes.txt", mimeType: "text/plain", buffer: Buffer.from("hello") });
  await expect(page.getByRole("alert").filter({ hasText: "Use an MP3" })).toBeVisible();
  expect(backend.requests("/uploads")).toHaveLength(0);
});

test("a track is uploaded, processed and given details", async ({ page, backend, signIn }) => {
  await signIn("/upload");
  await page
    .locator("input[name=upload]")
    .setInputFiles({ name: "Night Drive.mp3", mimeType: "audio/mpeg", buffer: Buffer.alloc(1000, 1) });
  await expect(page.getByText("Your track is ready to play.")).toBeVisible({ timeout: 25_000 });

  expect(JSON.parse(backend.requests("/uploads", "POST")[0].body!)).toEqual({
    title: "Night Drive",
    contentType: "audio/mpeg",
    sizeBytes: 1000,
  });
  expect(backend.storagePut?.headers["content-type"]).toBe("audio/mpeg");
  expect(backend.storagePut?.headers).not.toHaveProperty("authorization");
  expect(backend.storagePut?.size).toBe(1000);
  expect(backend.uploadsCompleted).toBe(1);
  expect(backend.pollCount).toBeGreaterThanOrEqual(3);
  await expect(page.locator("h1")).toHaveCount(1);

  const picker = page.getByRole("combobox", { name: "Featured artists" });
  const searches = () => backend.requests("/search/users").map((call) => call.query.get("q"));

  await picker.fill("b");
  // long enough for the debounce, so that "nothing was sent" means something
  await page.waitForTimeout(500);
  expect(searches()).toEqual([]);

  await picker.pressSequentially("o");
  await expect(page.getByRole("option", { name: /Bobby/ })).toBeVisible();
  expect(searches()).toEqual(["bo"]);
  expect(backend.requests("/search/users")[0].auth).toBe("Bearer tok-new");

  await picker.press("ArrowDown");
  await picker.press("Enter");
  await expect(page.getByRole("button", { name: "Remove Bobby" })).toHaveCount(1);

  await picker.fill("ada");
  await expect(page.getByText("No matching artists.")).toBeVisible();
  await expect(page.getByRole("option")).toHaveCount(0);
  await picker.press("Enter");
  expect(backend.trackPatches).toHaveLength(0);

  await picker.fill("@bo");
  await page.getByRole("option", { name: /Bo/ }).click();
  expect(searches()).toContain("@bo");

  await page.getByRole("button", { name: "Remove Bobby" }).click();
  await picker.fill("bo");
  await expect(page.getByRole("option", { name: /Bobby/ })).toBeVisible();
  await expect(page.getByRole("option", { name: /@bo$/ })).toHaveCount(0);
  await page.getByRole("option", { name: /Bobby/ }).click();
  await picker.fill("unsaved text");

  await page.getByLabel("Track name").fill("Night Drive (Remastered)");
  await page
    .locator("input[name=artwork]")
    .setInputFiles({ name: "cover.png", mimeType: "image/png", buffer: png });
  await page.getByRole("button", { name: "Save details" }).click();
  await expect(page.getByText("Saved", { exact: true })).toBeVisible();

  expect(backend.trackPatches.at(-1)?.body).toEqual({
    title: "Night Drive (Remastered)",
    featuredArtistIds: [9, 12],
  });
  await expect.poll(() => backend.artwork?.contentType).toContain("multipart/form-data");
  expect(backend.artwork?.body).toContain('name="file"');
});
