import { expect, test } from "@playwright/test";

/** A few seconds of a quiet tone, which the transcoder can really convert. */
const tone = (seconds: number) => {
  const rate = 8000;
  const length = rate * seconds;
  const file = Buffer.alloc(44 + length);
  file.write("RIFF", 0);
  file.writeUInt32LE(36 + length, 4);
  file.write("WAVEfmt ", 8);
  file.writeUInt32LE(16, 16);
  file.writeUInt16LE(1, 20);
  file.writeUInt16LE(1, 22);
  file.writeUInt32LE(rate, 24);
  file.writeUInt32LE(rate, 28);
  file.writeUInt16LE(1, 32);
  file.writeUInt16LE(8, 34);
  file.write("data", 36);
  file.writeUInt32LE(length, 40);
  for (let i = 0; i < length; i += 1) file[44 + i] = 128 + Math.round(20 * Math.sin(i / 4));
  return file;
};

test("register, log in, upload, play and like", async ({ page }) => {
  const id = Date.now().toString(36);
  const username = `smoke_${id}`;
  const password = "correct horse battery";
  const title = `Smoke ${id}`;

  page.on("console", (msg) => console.log(`[browser] ${msg.type()}: ${msg.text()}`));
  page.on("pageerror", (err) => console.log(`[browser] ${err.message}`));

  await test.step("register", async () => {
    await page.goto("/register");
    await page.getByLabel("Username", { exact: true }).fill(username);
    await page.getByLabel("Display name").fill("Smoke Test");
    await page.getByLabel("Email").fill(`${username}@example.com`);
    await page.getByLabel("Password", { exact: true }).fill(password);
    await page.getByLabel("Confirm password").fill(password);
    await page.getByRole("button", { name: "Create account" }).click();
    await expect(page).toHaveURL("/login");
  });

  await test.step("log in", async () => {
    await page.getByLabel("Username or email").fill(username);
    await page.getByLabel("Password").fill(password);
    await page.getByRole("button", { name: "Log in" }).click();
    await expect(page.getByRole("button", { name: "Account menu" })).toBeVisible();
  });

  await test.step("upload and transcode", async () => {
    await page.goto("/upload");
    await page
      .locator("input[name=upload]")
      .setInputFiles({ name: `${title}.wav`, mimeType: "audio/wav", buffer: tone(8) });
    await expect(page.getByText("Your track is ready to play.")).toBeVisible({ timeout: 3 * 60_000 });
  });

  await test.step("play", async () => {
    // a full page load, so the session has to come back from the refresh cookie
    await page.goto("/uploads");
    await page.getByRole("button", { name: `Play ${title}` }).click();
    // the position only moves once the converted audio has been fetched and decoded
    await expect(page.getByRole("slider", { name: "Seek" })).toHaveAttribute(
      "aria-valuetext",
      /^0:0[1-9]/,
      { timeout: 30_000 },
    );
  });

  await test.step("like", async () => {
    const like = page.getByRole("button", { name: `Like ${title}` });
    // the engagement service learns about new tracks from a queue, so the first try may be too early
    await expect(async () => {
      if ((await like.getAttribute("aria-pressed")) !== "true") await like.click();
      await page.reload();
      await expect(like).toHaveAttribute("aria-pressed", "true", { timeout: 3000 });
    }).toPass({ timeout: 60_000 });
  });
});
