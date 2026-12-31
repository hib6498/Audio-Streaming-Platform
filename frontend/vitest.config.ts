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
      restoreMocks: true,
      unstubGlobals: true,
      coverage: {
        include: ["src/**/*.{ts,tsx}"],
        exclude: ["src/**/*.test.{ts,tsx}"],
        reporter: ["text-summary", "html"],
      },
    },
  }),
);
