import { defineConfig, mergeConfig } from "vitest/config";
import viteConfig from "./vite.config";

// Node's own localStorage global hides the one from jsdom in newer versions
const webStorageOff = "--no-experimental-webstorage";

export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: "jsdom",
      execArgv: process.allowedNodeEnvironmentFlags.has(webStorageOff)
        ? [webStorageOff]
        : [],
      include: ["src/**/*.test.{ts,tsx}"],
      setupFiles: ["src/test/setup.ts"],
      restoreMocks: true,
      unstubGlobals: true,
      coverage: {
        include: ["src/**/*.{ts,tsx}"],
        exclude: ["src/**/*.test.{ts,tsx}", "src/test/**"],
        reporter: ["text-summary", "html"],
        thresholds: {
          "src/api/**": { lines: 90 },
          "src/utils/**": { lines: 90 },
          "src/context/**": { lines: 90 },
        },
      },
    },
  }),
);
