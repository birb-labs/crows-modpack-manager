import { svelte } from "@sveltejs/vite-plugin-svelte";
import { svelteTesting } from "@testing-library/svelte/vite";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [svelte(), svelteTesting()],
  // The content security policy refuses data: addresses, so nothing is inlined.
  build: { outDir: "../dist", emptyOutDir: true, assetsInlineLimit: 0 },
  root: "ui",
  test: { root: ".", environment: "jsdom", include: ["ui/tests/**/*.test.ts"] },
});
