# Chrome Web Store

The item in the store is [`apoohfnngiccnjocgejnadcfabfnakna`](https://chromewebstore.google.com/detail/apoohfnngiccnjocgejnadcfabfnakna), public since 29 December 2026; category Well-being. The privacy policy on the website has the paragraph below since 28 December 2026. The file to upload is `computer/target/extension/fud-ai-extension-<version>.zip` from `build.py`.

## Listing

**Name** (from the manifest): Fud AI – Calorie Tracker

**Summary** (from the manifest): A calorie diary that stays on your computer. Log food by hand, barcode, photo or words, with your own AI key. Free, no account.

**Category:** Health & Fitness (or Lifestyle, if that isn't offered)

**Language:** English

**Description:**

```
Count calories in your browser. Fud AI keeps a food diary on your own computer: no account, no ads, nothing to buy. It also works on Chromebooks.

Without any setup:
• Log food by hand, or search a list of basic foods
• Look up a packaged food by its barcode
• See calories, protein, carbs, fat and other nutrients against your goals
• Track water, weight, measurements, fasting and workouts
• See your progress, and undo any change

With a key for an AI service of your choice:
• Take a photo of your meal, or describe it, and check the estimate before it is saved
• Say what you ate
• Ask Coach about your diary

Some AI services have a free plan. Others charge you directly for what you use.

Your diary is yours. Export it, back it up, or move it from and to the Fud AI app for iPhone and Android with a file. The extension doesn't connect to the phone app directly.

Open it with the toolbar button, or beside another page in the side panel.

Nutrition numbers are estimates, not medical advice.

Free and open source: https://github.com/apoorvdarshan/fud-ai
```

**Pictures still to make:** 1–5 screenshots (1280×800 or 640×400) and a small promo tile (440×280). `node test/browser.mjs FOLDER PICTURES` makes real ones at 1366×768 to start from.

**Links:** website https://www.fud-ai.app · support https://github.com/apoorvdarshan/fud-ai/issues · privacy policy https://www.fud-ai.app/privacy.html

## Privacy tab

**Single purpose:** A food and health diary that the person fills in and reads in the extension's own page.

**Why each permission:**

| Field | Answer |
| --- | --- |
| `sidePanel` | Shows the diary beside the page the person is on, so they can log a meal without changing tabs. |
| `unlimitedStorage` | The diary, with its photos, is kept only in this browser. Without this, the browser may delete it when the disk is full. |
| Host permissions (optional) | None are asked for when installing. When the person connects an AI service with their own key, the extension asks for that one address. About 50 services are offered and people can type the address of their own server, so the pattern has to be broad, but only the chosen address is ever requested. It is given back on disconnecting. |

**Remote code:** No. All JavaScript and WebAssembly is in the package.

**What data is collected.** Google counts data that leaves the computer, also when it only goes to a service the person chose. The careful answers are:

| Kind | Tick | Why |
| --- | --- | --- |
| Personally identifiable information | Yes | Coach gets the person's profile, such as age |
| Health information | Yes | Meals, weight and workouts go to the person's own AI when they ask it something |
| Authentication information | Yes | The person's key goes to the AI service it belongs to |
| Financial, personal communications, location, web history, user activity, website content | No | |

**The three statements** can all be confirmed: data isn't sold, isn't used for anything but the single purpose, and isn't used for credit or lending.

## Check before sending

- The privacy policy on the website has to mention the extension: the diary is kept in the browser, and what goes to the AI service, Open Food Facts (barcode numbers), GitHub (exercise photos) and fud-ai.app (the list of AI models). It hasn't been changed for this.
- The optional access to all websites can make the review slower.
- The first upload gives the extension its permanent ID.

## Privacy policy, to add when the extension goes to the store

After the paragraph about Fud AI for the computer in `web/privacy.html`, with a new "Last updated" date:

> Fud AI for Chrome, the browser extension, has no account and sends us nothing about you. Its diary, food photos, settings and the key for your AI are kept in the browser on your computer, and removing the extension deletes them. It cannot see the pages you visit. The browser asks you before the extension may reach an AI service, and that permission is given back when you disconnect the service. What you ask an AI goes to the provider you chose, under its privacy policy. Barcodes are looked up at Open Food Facts, and exercise pictures are loaded from GitHub when you open the exercise library. About once a day it downloads the current list of AI model names from our website; the request contains nothing about you. The extension's use of data follows the Chrome Web Store User Data Policy, including the Limited Use requirements.
