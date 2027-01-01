import { expect, test } from "./support/test";

test("the player stays while another page loads", async ({ page, backend, signIn }) => {
  await signIn();
  await page.getByRole("button", { name: "Play Track 25" }).click();
  await expect.poll(() => backend.requests("/tracks/25/stream-url").length).toBe(1);
  await page.getByRole("button", { name: "Account menu" }).click();
  await page.getByRole("button", { name: "My uploads" }).click();
  await expect(page.getByRole("heading", { name: "My uploads" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Queue", exact: true })).toBeVisible();
  await expect(page.getByText("Track 25").first()).toBeVisible();
  expect(backend.requests("/tracks/25/stream-url")).toHaveLength(1);
});

test("a page that cannot be downloaded offers a reload", async ({ page, expectedErrors }) => {
  expectedErrors.push(/dynamically imported module|LikedSongs|error boundary|ErrorBoundary/i);
  const chunk = /\/assets\/LikedSongs-.*\.js$/;
  await page.route(chunk, (route) => route.abort());
  await page.goto("/liked");
  await expect(page.getByText("This part of the app could not be loaded")).toBeVisible();

  await page.unroute(chunk);
  await page.getByRole("button", { name: "Reload" }).click();
  await expect(page.getByRole("link", { name: "Go to log in" })).toBeVisible();
});
