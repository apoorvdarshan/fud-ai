import { readFile } from "node:fs/promises";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [{
    // Wrangler bundles .tsv files as text; do the same here.
    name: "tsv-text",
    enforce: "pre",
    async load(id) {
      if (id.endsWith(".tsv")) return `export default ${JSON.stringify(await readFile(id, "utf8"))}`;
    },
  }],
});
