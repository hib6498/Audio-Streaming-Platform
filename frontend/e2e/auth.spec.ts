import { accountMenu, expect, logIn, rememberUser, test } from "./support/test";

test("the login form is labelled and masks the password", async ({ page }) => {
  await page.goto("/login");
  await expect(page.getByLabel("Password")).toHaveAttribute("type", "password");
  await expect(page.getByLabel("Username or email")).toHaveCount(1);
});

test("a wrong password shows the error without refreshing", async ({ page, backend }) => {
  await page.goto("/login");
  await logIn(page, "wrong");
  await expect(
    page.getByRole("alert").filter({ hasText: "Invalid username or password." }),
  ).toBeVisible();
  expect(backend.requests("/auth/refresh")).toHaveLength(0);
});

test("logging in keeps the token out of storage", async ({ page, backend }) => {
  await page.goto("/login");
  await logIn(page);
  await expect(accountMenu(page)).toBeVisible();
  await expect(page).toHaveURL("/");
  expect(backend.requests("/auth/login").every((call) => !call.auth)).toBe(true);
  expect(backend.requests("/users/me").at(-1)?.auth).toBe("Bearer tok-1");
  expect(await page.evaluate(() => localStorage.getItem("aT"))).toBeNull();
});

test("the account menu works from the keyboard", async ({ page, signIn }) => {
  await signIn();
  const uploads = page.getByRole("button", { name: "My uploads" });
  await accountMenu(page).focus();
  await page.keyboard.press("Enter");
  await expect(uploads).toBeVisible();
  await page.keyboard.press("Tab");
  await expect(uploads).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(uploads).toHaveCount(0);
});

test("registering checks the passwords, then shows a taken username", async ({ page, backend }) => {
  await page.goto("/register");
  await page.getByLabel("Username", { exact: true }).fill("ada");
  await page.getByLabel("Display Name").fill("Ada");
  await page.getByLabel("Email").fill("ada@example.com");
  await page.getByLabel("Password", { exact: true }).fill("correct horse");
  await page.getByLabel("Confirm Password").fill("different");
  await page.getByRole("button", { name: "Create" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Passwords do not match." })).toBeVisible();
  expect(backend.requests("/auth/register")).toHaveLength(0);

  await page.getByLabel("Confirm Password").fill("correct horse");
  await page.getByRole("button", { name: "Create" }).click();
  await expect(
    page.getByRole("alert").filter({ hasText: "That username is already taken." }),
  ).toBeVisible();
  const body = JSON.parse(backend.requests("/auth/register")[0].body!);
  expect(body).toMatchObject({ username: "ada" });
  expect(body).not.toHaveProperty("confirmPassword");
  await expect(page.getByLabel("Username", { exact: true })).toHaveAttribute("aria-describedby", /.+/);
});

test("restoring a session refreshes again when the token has expired", async ({ page, backend, signIn }) => {
  backend.refreshTokens = ["tok-old"];
  await signIn();
  await expect(accountMenu(page)).toBeVisible();
  await expect.poll(() => backend.requests("/users/me").at(-1)?.auth).toBe("Bearer tok-new");
  expect(backend.requests("/auth/refresh")).toHaveLength(2);
  expect(backend.requests("/auth/refresh").every((call) => !call.auth)).toBe(true);
});

test("a token left by an earlier version is removed", async ({ page }) => {
  await page.goto("/login");
  await page.evaluate(() => localStorage.setItem("aT", "tok-left-over"));
  await page.reload();
  expect(await page.evaluate(() => localStorage.getItem("aT"))).toBeNull();
});

test("two tabs take turns with the refresh cookie", async ({ page, context, backend, signIn }) => {
  await signIn();
  await expect(accountMenu(page)).toBeVisible();
  const other = await context.newPage();
  backend.mostRefreshing = 0;
  await Promise.all([page.reload(), other.goto("/")]);
  await expect(accountMenu(page)).toBeVisible();
  await expect(accountMenu(other)).toBeVisible();
  expect(backend.mostRefreshing).toBe(1);
});

test("an outage during refresh keeps the session", async ({ page, backend, signIn }) => {
  backend.refreshDown = true;
  await signIn();
  await expect.poll(() => backend.requests("/auth/refresh").length).toBeGreaterThan(0);
  await expect(accountMenu(page)).toBeVisible();
  expect(await page.evaluate(() => localStorage.getItem("cache-user"))).not.toBeNull();
});

test("a rejected session logs out but stays on public pages", async ({ page, backend }) => {
  backend.refreshOk = false;
  await page.goto("/login");
  await rememberUser(page);
  await page.goto("/");
  await expect(page.getByRole("button", { name: "Log in" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Play Track 25" })).toBeAttached();
  await expect(page).toHaveURL("/");
});

test("logging out also signs out other tabs", async ({ page, context, backend }) => {
  await page.goto("/login");
  await logIn(page);
  await expect(accountMenu(page)).toBeVisible();
  const other = await context.newPage();
  await other.goto("/");
  await expect(accountMenu(other)).toBeVisible();

  await accountMenu(page).click();
  await page.getByRole("button", { name: "Log out" }).click();

  await expect(page).toHaveURL("/login");
  await expect(other.getByRole("button", { name: "Log in" })).toBeVisible();
  expect(backend.requests("/auth/logout")).toHaveLength(1);
});
