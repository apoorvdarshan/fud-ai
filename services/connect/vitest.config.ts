import { cloudflareTest } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [cloudflareTest({
    wrangler: { configPath: "./wrangler.toml" },
    miniflare: {
      // None of these are real.
      bindings: {
        CODE_SECRET: "test-only-0123456789abcdef0123456789abcdef", DEMO_USER: "reviewer", DEMO_PASSWORD: "test-only-password",
        DEMO_KEY: "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", OPENAI_CHALLENGE: "test-challenge",
      },
    },
  })],
  test: { include: ["test/**/*.test.ts"] },
});
