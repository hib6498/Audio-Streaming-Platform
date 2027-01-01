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

test("the seek and volume sliders control the audio", async ({ page, backend }) => {
  backend.audioSeconds = 60;
  await page.goto("/");
  await page.getByRole("button", { name: "Play Track 25" }).click();
  const seek = page.getByRole("slider", { name: "Seek" });
  await expect(seek).toHaveAttribute("aria-valuetext", /of 1:00$/);
  await page.getByRole("button", { name: "Pause", exact: true }).click();

  await seek.fill("50");
  await seek.blur();
  await expect(seek).toHaveAttribute("aria-valuetext", "0:30 of 1:00");

  const volume = page.getByRole("slider", { name: "Volume" });
  await volume.fill("0.25");
  await expect(volume).toHaveValue("0.25");
});
