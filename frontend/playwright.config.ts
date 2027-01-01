import { defineConfig, devices } from "@playwright/test";
import { API_ORIGIN, ORIGIN, PORT } from "./e2e/support/urls";

export default defineConfig({
  testDir: "e2e",
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    ...devices["Desktop Chrome"],
    baseURL: ORIGIN,
    viewport: { width: 1280, height: 800 },
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
  },
  webServer: {
    command: `npx vite build --outDir e2e/.dist --emptyOutDir && npx vite preview --outDir e2e/.dist --port ${PORT} --strictPort`,
    url: ORIGIN,
    reuseExistingServer: false,
    env: {
      VITE_API_BASE_URL: `${API_ORIGIN}/api/v1`,
      VITE_ENGAGEMENT_ENABLED: "true",
    },
  },
});
