import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { build, catalogURL, published } from "../scripts/build-ai-models.mjs";

const entry = { id: "OpenAI", baseURL: "https://api.openai.com/v1", keyName: "OpenAI", photoModels: ["a", "b"] };
const list = (chat) => published({ revision: 2026122701, chat, speech: [] }, { services: [] });

describe("the model list the apps download", () => {
  it("never says where a key is sent, and leaves out what runs on the user's own hardware", async () => {
    const text = JSON.stringify(await build());
    expect(text).not.toMatch(/https?:|baseURL|keyName|On-Device|Ollama|Custom/);
    expect(text.length).toBeLessThan(200_000);
  });

  it("has every online provider", async () => {
    const { chat } = JSON.parse(readFileSync(catalogURL, "utf8"));
    const online = chat.filter(({ baseURL, id }) => baseURL && !id.includes("Local")).map(({ id }) => id);
    expect((await build()).chat.map(({ id }) => id)).toEqual(online);
  });

  it("refuses names that could change an address, repeats and replacements that lead nowhere", () => {
    expect(list([entry]).chat).toEqual([{ id: "OpenAI", photoModels: ["a", "b"] }]);
    for (const wrong of [
      { photoModels: ["../v2"] }, { photoModels: ["a?key=1"] }, { photoModels: ["https://x.y"] }, { photoModels: ["a", "a"] },
      { photoModels: [] }, { replacements: { old: "gone" } }, { replacements: { a: "b" } }, { reasoningEffort: { a: "huge" } },
    ]) expect(() => list([{ ...entry, ...wrong }])).toThrow("OpenAI");
  });
});
