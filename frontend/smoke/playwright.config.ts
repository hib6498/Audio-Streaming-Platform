import { defineConfig, devices } from "@playwright/test";

// the services accept this origin by default
const ORIGIN = "http://localhost:5173";

export default defineConfig({
  testDir: ".",
  outputDir: "../test-results/smoke",
  // transcoding and the event queues take a while on a small machine
  timeout: 5 * 60_000,
  reporter: [["list"], ["html", { open: "never", outputFolder: "../playwright-report/smoke" }]],
  use: {
    ...devices["Desktop Chrome"],
    baseURL: ORIGIN,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
  },
  webServer: {
    // preview forwards /api to the gateway, as the dev server does
    command:
      "npx vite build --outDir smoke/.dist --emptyOutDir && npx vite preview --outDir smoke/.dist --port 5173 --strictPort",
    cwd: "..",
    url: ORIGIN,
    reuseExistingServer: false,
    stdout: "pipe",
    stderr: "pipe",
    env: { VITE_API_BASE_URL: "/api/v1", VITE_ENGAGEMENT_ENABLED: "true" },
  },
});
