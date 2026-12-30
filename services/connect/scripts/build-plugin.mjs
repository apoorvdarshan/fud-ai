/** Checks plugin/ against OpenAI's submission limits and makes dist/fud-ai-chatgpt-plugin.zip. */
import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync, readdirSync, rmSync, statSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), ".."), plugin = join(root, "plugin");
const read = (name) => readFileSync(join(plugin, name), "utf8");
const problems = [];
const check = (isRight, problem) => { if (!isRight) problems.push(problem); };

const FILES = ["LICENSE", "assets/icon.png", "mcp.json", "plugin.json", "skills/food-diary/SKILL.md"];
const found = readdirSync(plugin, { recursive: true }).map((name) => name.replaceAll("\\", "/")).filter((name) => statSync(join(plugin, name)).isFile() && !name.endsWith(".DS_Store")).sort();
check(JSON.stringify(found) === JSON.stringify(FILES), `plugin/ must have exactly ${FILES.join(", ")}`);

const manifest = JSON.parse(read("plugin.json")), openai = manifest.extensions["com.openai"], { interface: listing, review, publication } = openai;
check(/^\d+\.\d+\.\d+$/.test(manifest.version), "version must look like 1.0.0");
check(manifest.keywords.length <= 25, "at most 25 keywords");
for (const [field, most] of Object.entries({ displayName: 30, shortDescription: 30, longDescription: 4000, developerName: 80 })) check(listing[field] && listing[field].length <= most, `${field}: 1 to ${most} characters`);
for (const field of ["websiteURL", "supportURL", "privacyPolicyURL", "termsOfServiceURL"]) check(listing[field]?.startsWith("https://"), `${field} must be an https address`);
check(listing.defaultPrompt.length <= 3 && listing.defaultPrompt.every((prompt) => prompt.length <= 128), "at most 3 prompts of 128 characters");
check(listing.capabilities.length <= 20 && listing.capabilities.every((text) => text.length <= 120), "at most 20 capabilities of 120 characters");
check(review.test_cases.positive.length === 5 && review.test_cases.negative.length === 3, "5 positive and 3 negative test cases");
check(publication.release_notes, "release notes");
const icon = readFileSync(join(plugin, "assets/icon.png")), [width, height] = [icon.readUInt32BE(16), icon.readUInt32BE(20)];
check(width === height && width >= 48 && width <= 4096 && icon.length <= 5 * 1024 * 1024, "the icon must be square, 48 to 4096 pixels, up to 5 MB");
const everything = FILES.filter((name) => !name.endsWith(".png")).map(read).join("\n");
check(!/password|client_secret|test_credentials|reviewer_instructions|DEMO_|Bearer /i.test(everything), "no credentials or reviewer instructions belong in the ZIP");

if (problems.length) {
  console.error(problems.map((problem) => `✗ ${problem}`).join("\n"));
  process.exit(1);
}
const zip = join(root, "dist", "fud-ai-chatgpt-plugin.zip");
mkdirSync(dirname(zip), { recursive: true });
rmSync(zip, { force: true });
execFileSync("zip", ["-X", "-q", zip, ...FILES], { cwd: plugin });
console.log(`${zip} (version ${manifest.version}, ${statSync(zip).size} bytes)`);
if (!review.demo_recording_url) console.log("Still needed before submitting: review.demo_recording_url in plugin.json, or the video's address in the dashboard.");
