import { expect, hasSidewaysScroll, test } from "./support/test";

const paths = [
  "/",
  "/login",
  "/register",
  "/upload",
  "/uploads",
  "/playlist/5",
  "/user/7",
  "/search?q=night",
  "/liked",
  "/recent",
];

for (const width of [320, 768, 1440]) {
  for (const path of paths) {
    test(`no sideways scroll at ${width}px on ${path}`, async ({ page, signIn }) => {
      await page.setViewportSize({ width, height: 800 });
      await signIn(path);
      await page.waitForLoadState("networkidle");
      expect(await hasSidewaysScroll(page)).toBe(false);
    });
  }
}
