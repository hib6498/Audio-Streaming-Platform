import { accountMenu, expect, test } from "./support/test";

test("a track can be liked and unliked", async ({ page, backend, signIn }) => {
  await signIn();
  const like = page.getByRole("button", { name: "Like Track 25" });
  await like.click();
  await expect(like).toHaveAttribute("aria-pressed", "true");
  await expect(like).toHaveText("1");
  await expect.poll(() => [...backend.likes]).toEqual([25]);

  await like.click();
  await expect(like).toHaveAttribute("aria-pressed", "false");
  await expect.poll(() => [...backend.likes]).toEqual([]);
});

test("liking while signed out asks to log in", async ({ page, backend }) => {
  await page.goto("/");
  await page.getByRole("button", { name: "Like Track 25" }).click();
  await expect(page).toHaveURL("/login");
  expect(backend.requests(/\/like$/)).toHaveLength(0);
});

test("a listen is reported once", async ({ page, backend }) => {
  backend.audioSeconds = 2;
  await page.goto("/");
  await page.getByRole("button", { name: "Play Track 25" }).click();
  await expect.poll(() => backend.plays.map((play) => play.trackId)).toEqual([25]);
  expect(backend.plays[0].playId).toMatch(/^[0-9a-f-]{36}$/);
  // past the end of the track, where a second report would have been sent
  await page.waitForTimeout(2000);
  expect(backend.plays).toHaveLength(1);
});

test("play counts are shown", async ({ page, backend }) => {
  backend.plays = [{ trackId: 25, playId: "a" }, { trackId: 25, playId: "b" }];
  await page.goto("/");
  await expect(page.getByText("2 plays")).toBeVisible();
});

for (const { menu, path, seed } of [
  { menu: "Liked songs", path: "/liked", seed: "likes" },
  { menu: "Recently played", path: "/recent", seed: "recent" },
] as const) {
  test(`${menu} lists the tracks in order`, async ({ page, backend, signIn }) => {
    if (seed === "likes") backend.likes = new Set([4, 2]);
    else backend.recentlyPlayed = [4, 2];
    await signIn();
    await accountMenu(page).click();
    await page.getByRole("button", { name: menu }).click();
    await expect(page).toHaveURL(path);
    await expect(page.getByRole("heading", { level: 3 })).toHaveText(["Track 4", "Track 2"]);
  });

  test(`${menu} asks a signed out visitor to log in`, async ({ page }) => {
    await page.goto(path);
    await expect(page.getByRole("link", { name: "Go to log in" })).toBeVisible();
  });
}

test("an empty history says so", async ({ page, signIn }) => {
  await signIn("/recent");
  await expect(page.getByText("Nothing played yet")).toBeVisible();
});
