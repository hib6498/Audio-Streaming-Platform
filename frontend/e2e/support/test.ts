import { expect, test as base, type Page } from "@playwright/test";
import { FakeBackend } from "./backend";
import { cachedAda } from "./data";

interface Fixtures {
  backend: FakeBackend;
  /** Console errors a test causes on purpose. */
  expectedErrors: RegExp[];
  signIn: (path?: string) => Promise<void>;
}

export const test = base.extend<Fixtures>({
  backend: async ({}, use) => {
    await use(new FakeBackend());
  },

  expectedErrors: async ({}, use) => {
    await use([]);
  },

  context: async ({ context, backend, expectedErrors }, use) => {
    await backend.attach(context);
    const errors: string[] = [];
    context.on("page", (page) => {
      page.on("pageerror", (error) => errors.push(error.message));
      page.on("console", (message) => {
        // refused requests are part of many scenarios
        if (message.type() === "error" && !/Failed to load resource/.test(message.text())) {
          errors.push(message.text());
        }
      });
    });
    await use(context);
    const unexpected = errors.filter((error) => !expectedErrors.some((known) => known.test(error)));
    expect(unexpected, "console and page errors").toEqual([]);
  },

  /** Opens `path` as a returning user, whose session is restored by a refresh. */
  signIn: async ({ page }, use) => {
    await use(async (path = "/") => {
      await page.goto("/login");
      await rememberUser(page);
      await page.goto(path);
    });
  },
});

export const rememberUser = (page: Page) =>
  page.evaluate((user) => localStorage.setItem("cache-user", JSON.stringify(user)), cachedAda);

export const logIn = async (page: Page, password = "correct horse") => {
  await page.getByLabel("Username or email").fill("ada");
  await page.getByLabel("Password").fill(password);
  await page.getByRole("button", { name: "Log in" }).click();
};

export const accountMenu = (page: Page) => page.getByRole("button", { name: "Account menu" });

export const hasSidewaysScroll = (page: Page) =>
  page.evaluate(() =>
    [document.documentElement, ...document.querySelectorAll(".fixed.overflow-auto")].some(
      (element) => element.scrollWidth > element.clientWidth + 1,
    ),
  );

export { expect };
