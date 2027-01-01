import { API_ORIGIN } from "./support/urls";
import { expect, test } from "./support/test";

test("home loads tracks a page at a time, anonymously", async ({ page, backend }) => {
  await page.goto("/");
  const plays = page.getByRole("button", { name: /^(Play|Pause) Track \d+$/ });
  await expect(plays).toHaveCount(20);
  await page.getByRole("button", { name: "Load more" }).last().click();
  await expect(plays).toHaveCount(25);

  expect(backend.requests("/tracks", "GET").map((call) => call.query.get("page"))).toEqual(["0", "1"]);
  expect(backend.requests("/auth/refresh")).toHaveLength(0);
  expect(backend.calls.filter((call) => call.auth)).toHaveLength(0);
  expect(await page.locator("h1").count()).toBeLessThanOrEqual(1);
});

test("images are loaded from the API origin", async ({ page }) => {
  await page.goto("/");
  await expect(page.locator('img[src$="/avatar"]').first()).toHaveAttribute(
    "src",
    new RegExp(`^${API_ORIGIN}/api/v1/users/\\d+/avatar$`),
  );
  await expect(page.locator('img[src$="/artwork"]').first()).toHaveAttribute(
    "src",
    new RegExp(`^${API_ORIGIN}/api/v1/(tracks|playlists)/\\d+/artwork$`),
  );
});

test("a track can be added to a playlist", async ({ page, backend, signIn }) => {
  await signIn();
  await page.getByRole("button", { name: "Add to playlist" }).first().click();
  await page.getByRole("button", { name: "Road trip" }).click();
  await expect.poll(() => backend.requests(/^\/playlists\/5\/tracks\/\d+$/, "PUT").length).toBe(1);
  expect(backend.requests("/users/7/playlists").length).toBeGreaterThan(0);
});

test("a playlist page shows its tracks and the owner can remove them", async ({ page, backend, signIn }) => {
  await signIn("/playlist/5");
  await expect(page.getByRole("heading", { level: 1, name: "Road trip" })).toBeVisible();
  await expect(page.getByRole("button", { name: /^Remove Track/ })).toHaveCount(3);
  expect(backend.requests("/playlists/5").length).toBeGreaterThan(0);
  expect(backend.requests("/playlists/5/tracks").length).toBeGreaterThan(0);
});
