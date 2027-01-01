import type { Page } from "@playwright/test";
import { expect, hasSidewaysScroll, test } from "./support/test";

const searchBox = (page: Page) => page.getByRole("combobox", { name: "Search songs and artists" });

test("typing shows one grouped preview, and Enter opens the results", async ({ page, backend }) => {
  await page.goto("/");
  const box = searchBox(page);
  const asked = () => backend.requests("/search/suggest").map((call) => call.query.get("q"));

  await box.fill("n");
  // long enough for the debounce, so that "nothing was sent" means something
  await page.waitForTimeout(500);
  expect(asked()).toEqual([]);

  await box.pressSequentially("igh", { delay: 40 });
  await expect(page.getByRole("group", { name: "Songs" }).getByRole("option")).toHaveCount(5);
  await expect(page.getByRole("group", { name: "Artists" }).getByRole("option")).toHaveCount(2);
  expect(asked()).toEqual(["nigh"]);

  await box.press("Escape");
  await expect(page.getByRole("option")).toHaveCount(0);
  await expect(box).toHaveValue("nigh");

  await box.press("ArrowDown");
  await box.press("ArrowUp");
  await box.press("Enter");
  await expect(page).toHaveURL("/search?q=nigh");
  await expect(page.getByRole("heading", { name: "Results for “nigh”" })).toBeVisible();
  await expect.poll(() => backend.requests("/search/tracks").length).toBeGreaterThan(0);
  await expect.poll(() => backend.requests("/search/artists").length).toBeGreaterThan(0);

  await box.fill("zzzz");
  await expect(page.getByText("No matches.")).toBeVisible();
  await expect(page.getByRole("group")).toHaveCount(0);
  await box.press("Enter");
  await expect(page.getByText("No matching songs")).toBeVisible();
  await expect(page.getByText("No matching artists")).toHaveCount(1);
  await page.goBack();
  await expect(page).toHaveURL("/search?q=nigh");
  await expect(box).toHaveValue("nigh");

  await box.fill("bo");
  await page.getByRole("option", { name: "Bo", exact: true }).click();
  await expect(page).toHaveURL("/user/9");
  await expect(box).toHaveValue("");
});

test("a small screen opens search from a button", async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 700 });
  await page.goto("/");
  const box = searchBox(page);
  await expect(box).toBeHidden();
  await page.getByRole("button", { name: "Open search" }).click();
  await box.fill("night");
  await expect(page.getByRole("group", { name: "Songs" })).toBeVisible();
  expect(await hasSidewaysScroll(page)).toBe(false);
  await page.getByRole("button", { name: "Close search" }).click();
  await expect(box).toBeHidden();
});
