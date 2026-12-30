import { describe, expect, it } from "vitest";
import link from "../../../shared/chatgpt-link/examples.json";
import dayStart from "../../../shared/day-start/examples.json";
import { Box, codeName, fromBase64, newCode, openWithCode, readCode, sealForCode, toBase64 } from "../src/crypto";
import { diaryMoment, loggedTime } from "../src/days";
import { readDay, updated } from "../src/diary";
import { languageFor, TEXTS } from "../src/texts";
import { seal, unseal } from "./players";

describe("encryption", () => {
  it("opens every example, and the examples open what it writes", async () => {
    const box = await Box.open(link.key, link.link);
    for (const { kind, text, blob } of link.blobs) {
      expect(await box.read(kind, fromBase64(blob)!)).toEqual(JSON.parse(text));
      expect(await seal(link.key, link.link, kind, text, fromBase64(blob)!.slice(0, 12))).toBe(blob);
      const ours = toBase64(await box.seal(kind, JSON.parse(text)));
      expect(ours).not.toBe(blob);
      expect(JSON.parse(await unseal(link.key, link.link, kind, ours))).toEqual(JSON.parse(text));
    }
  });

  it("refuses a blob in another place, of another link or with a changed byte, and never quotes it", async () => {
    const [day] = link.blobs, blob = fromBase64(day!.blob)!;
    const box = await Box.open(link.key, link.link);
    await expect(box.read("day:2026-12-29", blob)).rejects.toThrow(/^unreadable$/);
    await expect((await Box.open(link.key, "lnk_other")).read(day!.kind, blob)).rejects.toThrow(/^unreadable$/);
    blob[40]! ^= 1;
    await expect(box.read(day!.kind, blob)).rejects.toThrow(/^unreadable$/);
  });

  it("takes only base64 written the standard way", () => {
    for (const text of ["", "AA==", "AAA=", "AAAA"]) expect(toBase64(fromBase64(text)!)).toBe(text);
    for (const text of ["AB==", "AA=", "A-_A", "AAAA\n", "=AAA", 5, null]) expect(fromBase64(text)).toBeNull();
  });
});

describe("one-time codes", () => {
  it("reads what people type", () => {
    expect(newCode()).toMatch(/^[23456789ABCDEFGHJKMNPQRSTVWXYZ]{8}$/);
    for (const typed of ["K7MP4QXR", " k7mp 4qxr ", "K7MP-4QXR", "K7MP–4QXR"]) expect(readCode(typed)).toBe("K7MP4QXR");
    for (const typed of ["", "K7MP4QX", "K7MP4QXRR", "K7MP4QX0", "K7MP4QXU"]) expect(readCode(typed)).toBeNull();
  });

  it("opens the key only with the code and the secret together", async () => {
    const blob = await sealForCode("secret", "K7MP4QXR", link.link, link.key);
    expect(await openWithCode("secret", "K7MP4QXR", link.link, blob)).toBe(link.key);
    for (const [secret, code, of] of [["other", "K7MP4QXR", link.link], ["secret", "K7MP4QXS", link.link], ["secret", "K7MP4QXR", "lnk_other"]] as const) {
      await expect(openWithCode(secret, code, of, blob)).rejects.toThrow();
    }
    expect(await codeName("secret", "K7MP4QXR")).not.toBe(await codeName("other", "K7MP4QXR"));
  });
});

describe("days", () => {
  it.each(dayStart.days)("follows Day Starts At: $name", ({ time_zone, now, start_minutes, today, logged }) => {
    const moment = diaryMoment(Date.parse(now), time_zone, start_minutes);
    expect(moment.today).toBe(today);
    expect(`${moment.today}T${loggedTime(moment, moment.today, undefined)}`).toBe(logged.slice(0, 16));
  });
});

describe("the copy", () => {
  it("leaves out what isn't known instead of taking it for zero", () => {
    const day = readDay({ foods: [{ id: "A", name: "Soup", meal: "lunch", time: "12:00", calories: 100, protein_g: null, nutrients: { fiber: "3", sodium: 5, vibes: 2 } }, { name: "no id" }, null] });
    expect(day).toEqual({ foods: [{ id: "a", name: "Soup", meal: "lunch", time: "12:00", calories: 100, nutrients: { sodium: 5 } }] });
  });

  it("multiplies by servings first and then replaces numbers, as the phone does", () => {
    const food = { id: "a", name: "Rice", meal: "lunch", time: "12:00", calories: 101, grams: 80, protein_g: 2.5, carbs_g: 30, nutrients: { fiber: 1, iron: 0.4 } };
    expect(updated(food, { entry_id: "a", servings: 1.5, carbs_g: 10, nutrients: { iron: 2 } })).toEqual(
      { ...food, calories: 152, grams: 120, protein_g: 3.75, carbs_g: 10, nutrients: { fiber: 1.5, iron: 2 } });
  });
});

describe("languages", () => {
  it("has the app's 20 with the same texts and the same places to fill in", () => {
    expect(Object.keys(TEXTS).sort()).toEqual(["ar", "az", "cs", "de", "en", "es", "fr", "hi", "id", "it", "ja", "ko", "nl", "pl", "pt-BR", "ro", "ru", "tr", "uk", "zh-Hans"]);
    const places = (text: string) => (text.match(/\{\w+\}/g) ?? []).sort();
    for (const texts of Object.values(TEXTS)) for (const [key, text] of Object.entries(TEXTS.en!)) {
      expect(places(texts[key as keyof typeof texts])).toEqual(places(text));
    }
  });

  it.each([[null, "en"], ["de-AT,de;q=0.9,en;q=0.8", "de"], ["sv, pt;q=0.5, fr;q=0.7", "fr"], ["pt-PT", "pt-BR"], ["zh-TW", "zh-Hans"], ["in-ID", "id"], ["constructor", "en"], ["de;q=0, it;q=0.1", "it"]])("%s is %s", (header, language) => {
    expect(languageFor(header)).toBe(language);
  });
});
