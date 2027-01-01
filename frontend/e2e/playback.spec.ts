import { expect, test } from "./support/test";

test("playing fetches a stream URL with the token, then the audio", async ({ page, backend, signIn }) => {
  await signIn();
  await page.getByRole("button", { name: "Play Track 25" }).click();
  await expect.poll(() => backend.requests(/\/audio\.wav$/, "GET").length).toBeGreaterThan(0);
  const calls = backend.requests("/tracks/25/stream-url");
  expect(calls).toHaveLength(1);
  expect(calls[0].auth).toBe("Bearer tok-new");
  await expect(page.getByText("Track 25").first()).toBeVisible();
});
