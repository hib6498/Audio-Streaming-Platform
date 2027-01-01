import { readFileSync } from "node:fs";
import { expect, test } from "./support/test";

// larger than the 400px minimum that cropping asks for
const photo = readFileSync(new URL("./support/photo.png", import.meta.url));

test("a new profile picture is cropped and saved", async ({ page, backend, signIn }) => {
  await signIn("/user/7");
  const chooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "Change" }).click();
  await (await chooser).setFiles({ name: "me.png", mimeType: "image/png", buffer: photo });
  await expect(page.getByRole("heading", { name: "Crop your photo" })).toBeVisible();
  await page.getByRole("button", { name: "Preview", exact: true }).click();
  await page.getByRole("button", { name: "Crop", exact: true }).click();
  // a small drag completes a crop, which is what produces the picture to save
  const selection = page.locator(".ReactCrop__crop-selection");
  await selection.focus();
  await page.keyboard.press("ArrowRight");
  await page.getByRole("button", { name: "Save photo" }).click();

  await expect(page.getByRole("heading", { name: "Crop your photo" })).toHaveCount(0);
  expect(backend.avatarUpload).toContain("multipart/form-data");
});
