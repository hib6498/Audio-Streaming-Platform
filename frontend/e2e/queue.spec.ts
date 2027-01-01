import type { Page } from "@playwright/test";
import { expect, hasSidewaysScroll, test } from "./support/test";

const fromMenu = async (page: Page, index: number, item: string) => {
  await page.getByRole("button", { name: "Add to playlist" }).nth(index).click();
  await page.getByRole("button", { name: item }).click();
};

const queued = async (page: Page) => {
  const rows = await page.getByRole("list", { name: "Up next" }).getByRole("listitem").allInnerTexts();
  return rows.map((text) => text.split("\n")[0]);
};

const openQueue = (page: Page) => page.getByRole("button", { name: "Queue", exact: true }).click();

/** Queues Track 22, then puts Track 23 ahead of it. */
const queueTwo = async (page: Page) => {
  await page.goto("/");
  await fromMenu(page, 2, "Add to queue");
  await fromMenu(page, 3, "Play next");
  await openQueue(page);
};

test("the queue can be ordered and survives a reload", async ({ page }) => {
  await queueTwo(page);
  await expect.poll(() => queued(page)).toEqual(["Track 22", "Track 23"]);
  await page.getByRole("button", { name: "Move Track 23 up" }).click();
  await expect.poll(() => queued(page)).toEqual(["Track 23", "Track 22"]);
  await page.reload();
  await openQueue(page);
  await expect.poll(() => queued(page)).toEqual(["Track 23", "Track 22"]);
});

test("queued tracks follow each other, and previous goes back", async ({ page, backend }) => {
  const played = () => backend.requests(/\/stream-url$/).map((call) => call.path.split("/")[2]);
  await queueTwo(page);
  await page.getByRole("button", { name: "Close queue" }).click();

  await page.getByRole("button", { name: "Play Track 25" }).click();
  await expect.poll(played).toEqual(["25", "22", "23"]);
  await expect(page.getByRole("button", { name: "Next track" })).toBeDisabled();

  await page.getByRole("button", { name: "Previous track" }).click();
  await expect.poll(played).toEqual(["25", "22", "23", "22", "23"]);
});

test("entries can be removed on a small screen", async ({ page }) => {
  await page.goto("/");
  await fromMenu(page, 4, "Add to queue");
  await page.setViewportSize({ width: 375, height: 740 });
  await openQueue(page);
  expect(await hasSidewaysScroll(page)).toBe(false);
  await page.getByRole("button", { name: "Remove Track 21 from the queue" }).click();
  await expect(page.getByText("The queue is empty")).toBeVisible();
});
