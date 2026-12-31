# Fud AI on the computer: how the parts fit

`fud-ai web` opens a local web app, `fud-ai tui` a full-screen terminal app, and `fud-ai` started by an AI app
is the MCP server that today is JavaScript in `plugins/fud-ai/server`. Works on macOS, Windows and Linux without a phone. All free: no purchases.
People bring their own AI. Support means Ko-fi and GitHub Sponsors links.

## Ground rules
- Rust (edition 2024), one workspace in `computer/`, one program `fud-ai` with everything inside it. It has to build for macOS, Windows and Linux without system libraries (rustls, bundled SQLite). No `unsafe`. `cargo clippy -- -D warnings` and `cargo fmt` clean.
- The interfaces are in `crates/types/src/lib.rs` (`Diary`, `Assistant`, `AiEvent`). Read it first. Where this file shows JavaScript-like calls, it means those traits; the JSON shapes are the contract. `ai.use` is `choose`, an `onEvent` is an `AiEvent`.
- Build only your own crate while the others work, with your own target folder: `CARGO_TARGET_DIR=<parent of the working copy>/target-<part> cargo test -p <crate>`. Another crate that doesn't compile yet is not yours to fix. Add your dependencies to your own `Cargo.toml`.
- The web page itself is plain browser JavaScript with vendored preact + htm (single files, MIT, licence kept), embedded into the program. No Node, no bundler, no build step.
- Never fetch code, fonts or images from a CDN at run time. The app works offline except for the AI and food lookup.
- Days are local calendar days, `yyyy-MM-dd`. Weight kg, length cm, water ml, energy kcal, everywhere inside. Units are only for display.
- Missing is `null` (unknown), never 0.
- Formulas follow `shared/*/README.md` and must pass `shared/*/examples.json`. The iPhone app in `/Users/apoorvdarshan/fud-ai/ios` (read only) is the reference for behaviour and words.
- All user-facing text goes through `fud_types::t!` (web: `t("text", {vars})` in `public/i18n.js`), so it can be translated later. English only for now.
- Plain, short, everyday English. No marketing words, no exclamation marks in UI. Nutrition numbers are estimates, not medical advice.
- Never log or print keys. No analytics.
- Each part has tests with `cargo test`. Tests use `FUD_AI_HOME=<temp folder>`, never the user's own folder.

## Speed and memory (the user's priority, measured in release builds with 3 years of data)
- `fud-ai tui` first screen < 100 ms, key to screen < 16 ms, memory (RSS) < 30 MB. `fud-ai web` ready < 100 ms, RSS < 40 MB. Commands such as `today` < 50 ms. Idle CPU about 0: no polling loops faster than 1 s, no animation when nothing changes.
- Web: first page < 300 KB transferred including fonts, page switch < 100 ms, no layout shift, long lists only draw what is visible, pictures in the size they are shown (thumbnails made once and kept), compressed embedded files with ETag, charts redraw only on change.
- Program file < 15 MB. Load big data (exercise library, reference foods) only when first used and drop what isn't needed; never keep photos in memory. Leave out unused crate features; one TLS stack, one async runtime with few threads.
- Report the measured numbers in the final reply.

## Who owns what (edit only your own files)
| Part | Files |
| --- | --- |
| core | `crates/core/**` |
| ai | `crates/ai/**` |
| web-a (server, shell, design system, onboarding, Home, food) | `crates/web/**` except web-b's files |
| web-b (Progress, Health, Coach, Workouts, Settings) | `crates/web/public/pages/{progress,health,coach,workouts,settings}.{js,css}` |
| tui | `crates/tui/**` |
| link | `crates/link/**`, `crates/cli/**` |

`crates/types` changes only when it must, in a small compatible way, and is mentioned in the final reply.

## The diary (trait `fud_types::Diary`)
- `fud_core::open(folder: &Path) -> anyhow::Result<Arc<dyn Diary>>`: the computer's own diary, SQLite (`rusqlite`, bundled, WAL) in `<config_folder()>/diary.sqlite3`. Safe with two processes at once (web and tui); `changes()` also fires for the other one's changes. Migrations by `user_version`, a daily backup copy, and never overwriting a file it can't read. Photos are files in `photos/<id>.jpg`. `Diary::photo("<id>?small")` gives a small copy (240 pixels on its shorter side), made once and kept in `thumbnails/`. Folder 0700, files 0600. Secrets are never in it.
- `fud_core::demo::fill(diary)` fills 90 believable days (made-up person, foods with emoji, weight, water, fasts, workouts) ending today, for tests and screenshots.
- `fud_link::PhoneDiary` (owner link) is the same trait backed by the phone's actions; what the phone can't answer is `null` or `unsupported`.
- `fud_link::open_current(folder) -> Arc<dyn Diary>` (owner link) forwards to the computer's or the phone's diary by the setting `diary: "computer" | "phone"`, switches live, and adds `act("link_*")`. **Web, TUI, commands and MCP get only this one.**

### Which diary is used (decided by the user)
- A phone is connected (also earlier, through Connect to Computer) and nothing was chosen: the **phone's diary, straight away**, in web, terminal, commands and MCP. Onboarding is skipped, since the phone has the profile.
- Linking a phone the first time ends with one choice: **Use my phone's diary** (preselected) or **Keep this computer separate**. If the computer's diary already has entries and the phone's is chosen, ask once whether to add them to the phone (`link_move`). Never merge without asking.
- No phone: the computer's own diary.
- The choice is `act("link_use", {diary:"phone"|"computer", phone?})`, can be changed any time in Settings, applies everywhere at once, and never deletes either diary. The shell always shows which diary is open.

### Views (`view(name, args)`)
- `state` → `{ onboarded, today, name, units:{weight:"kg"|"lb",height:"cm"|"ftin",water:"ml"|"oz",energy:"kcal"|"kJ"}, theme:{color:"fudPink",start:"#FF375F",end:"#FF6B8A",appearance:"dark"|"darkGray"|"light"|"system"}, features:{water,fasting,workouts}, diary:"computer"|"phone", phone:{name,connected,updatedAt,waiting}|null, ai:{ready,provider,model}, weekStartsOn:1 }`
- `home {date}` → `{ date, isToday, isFuture, week:[{date,weekday,day,logged,calories,goal}], calories:{eaten,goal,left,maintenance,balance,balanceKind:"deficit"|"surplus"|null}, weight:{kg,date}|null, macros:{protein|carbs|fat|fiber:{eaten,goal,left}}, water:{ml,goal,left}|null, fast:{active,startedAt,goalHours,elapsedMinutes}|null, streak, meals:[{key:"breakfast"|"lunch"|"dinner"|"snack",title,totals:{calories,protein,carbs,fat},items:[Item]}] }`
  Item: `{type:"food"|"water"|"fast", id, at:ISO, time:"HH:mm", name, emoji, photo:url|null, calories, protein, carbs, fat, grams, serving, favorite, planned, ml, minutes}`; water and fasts sit in the meal of their time, as on the phone.
- **When the phone is away** (its diary is in use, the app isn't open or out of reach) every view comes from the last copy on this computer. `state.phone` then has `connected:false` and `updatedAt` (ISO, when it was last read), and each view has its own `updatedAt`; without it the view is fresh. An Item, or `home.weight`, that waits in Save for Later has `waiting:true`, is already in the totals, and can't be changed until the phone has it; `state.phone.waiting` is how many wait. A day that was never read answers `{ok:false,error:"phone_away",message}`, and so does saving when Save for Later is off.
- `food {id}` → every field of one entry: name, brand, emoji, photo, meal, at, grams, serving `{amount,unit,options:[{unit,grams}]}`, calories, protein, carbs, fat, `nutrients:[{key,label,unit,value,estimated,group}]`, ingredients `[{name,grams,calories,protein,carbs,fat}]`, note, source, allergens.
- `nutrition {date}` → `{groups:[{title,rows:[{key,label,unit,value,goal,kind:"goal"|"limit"}]}], foods:[…top contributors per nutrient on demand with {nutrient}]}`
- `library {query,tab:"recent"|"frequent"|"favorites"|"saved"|"reference"}` → `[{id,name,emoji,calories,protein,carbs,fat,grams,serving}]`
- `progress {from,to}` → `{ weight:{points:[{date,kg}],trend:[{date,kg}],goalKg,startKg,latestKg,changeKg,perWeekKg}, bodyFat:{points,goal}, calories:{days:[{date,eaten,goal,maintenance}],average,averageGoal}, macros:{averages}, water:{days}, measurements:{site:[{date,cm}]}, energyBalance:{total,days,kg}, maintenance:{kcal,margin,source:"diary"|"formula",daysNeeded}, forecast:{…shared/weight-forecast}|{locked,missing}, suddenChange:{text}|null, streak, recap }`
- `health {}` → `{ available, reason, healthAge:{years,delta,factors:[]}|null, dietQuality:{score,parts:[]}|null, trends:[] }` (18+, `shared/health-insights`)
- `workouts {date}` → `{ date, week, session:{exercises:[{id,name,catalogId,sets:[{id,reps,weightKg,effort,done}],minutes,note}],calories}, plans:[…], history:[…], stats }`
- `exercises {query,muscle,equipment,limit,offset}` → `{total,items:[{id,name,muscles,equipment,level}]}`; `exercise {id}` → details, instructions, photos (remote URL or null), history, personal best
- `fasting {}`, `settings {}` (every setting with its value, type, choices and label, grouped), `coach {}` (`{threads:[{id,title,at}], messages}`), `goals {}` (profile, formula goals, custom goals, pinned macros, all nutrient goals)

### Computer-only actions (`act(name, args)`)
`onboard {profile, goals, units}`, `set_goals`, `set_nutrient_goal`, `log_foods {foods:[Food],meal,at,photo,source}` (full fields, more than log_meal), `edit_food`, `copy_foods {ids,date,meal}`, `move_food`, `save_meal`, `delete_saved`, `plan_food` (up to 14 days ahead), `repeat_food`, `edit_entry`, `water_presets`, `workout_*` (add/edit/remove exercise, set, note, plan, copy day), `add_exercise`, `coach_save {thread,messages}`, `coach_delete`, `export {format:"json"|"csv"|"md",from,to}`, `import {text}` (diary files of `shared/diary-files`), `backup` → one zip-less JSON file with everything except secrets, `restore`, `undo` (last change), `erase_all {confirm:"DELETE"}`, `set {key,value}` for any setting.

### Phone link (`act(name, args)` of `open_current`, owner link)
- `link_status` → `{ diary, chosen, phone:Phone|null, phones:[Phone], isPairing, computerDiary, move:{total,food,water,weight,bodyFat,measurements,workouts,asked}|null, moving:{done,total}|null, problems, getApp:{ios,android} }`. Phone: `{id,name,inUse,connected,app,platform,saveForLater,updatedAt,waiting}`. `chosen:false` means nothing was chosen yet; `move` is what the computer's diary has that this phone didn't get, and `asked` whether the person answered already, so screens ask once.
- `link_find` → `{found,addresses}`; `link_start {address?}` → `{code}`, shown on both screens; `link_finish` waits for Allow, then → the status with `name` and `needsChoice`.
- `link_use {diary:"phone"|"computer", phone?}` → the status. `link_forget {phone?}` removes the phone, its key and the copy of its diary; both diaries stay.
- `link_move` → `{phone, add:{total,…}, alreadyThere:{total,…}, stays:[text]}` and adds nothing. `{confirm:true}` adds, can be repeated and continues after an interruption → `{added,alreadyThere,refused,refusedBecause:[{reason,count}],left,finished,message}`. `{skip:true}` remembers a no.
- `link_later {remove?}` → what waits for the phone, or was refused by it.

## AI (`fud_assistant::open(folder) -> anyhow::Result<Arc<dyn Assistant>>`, owner ai)
```js
ai.providers()   // [{id,name,kind:"key"|"local"|"program"|"custom",needsKey,keyUrl,free,models:[{id,name,vision}],defaultModel,ready,status,installHint,note,addressHint}]
ai.status()      // {ready,provider,model,vision,backups:[]}
await ai.connect({provider,key,baseUrl,model})  // checks it with a tiny real request, then saves; {ok}|{ok:false,message}
ai.disconnect(provider); ai.use({provider,model,backups,speech})
await ai.analyzeFood({text,photos:[{data:Buffer,type}],kind:"food"|"label"|"auto",context,signal,onProgress}) // → {foods:[Food],question?,provider,model}
await ai.lookupBarcode(code)                     // Open Food Facts → Food|null
await ai.refineFood({food,instruction})
await ai.coach({diary,thread,messages,signal,onEvent})  // onEvent {type:"text",delta}|{type:"tool",name,label}|{type:"proposal",…}|{type:"done"}; tools = the diary's actions, changes come back as proposals the person confirms
await ai.transcribe({data,type,language})
await ai.estimateWorkout({session,profile})
```
Food: `{name,brand,emoji,grams,serving:{amount,unit},calories,protein,carbs,fat,nutrients:{key:value},ingredients:[],confidence}`.
Providers: everything in the phone's catalog (`ios/calorietracker/Resources/SharedAI/ai_provider_catalog.json`, prompts in `ai_prompts.json`), plus Ollama and LM Studio (found automatically), any OpenAI-compatible address, and **programs already on the computer**: Claude Code, Codex, OpenCode, Gemini CLI, GitHub Copilot CLI, Cursor Agent and others found on PATH. Some services have another address for everyone (`own(…)` in `crates/ai/src/catalog.rs`): they are `kind:"custom"`, and `addressHint` shows what their address looks like. It is only the example in the empty Address field, never an address that is used. Programs are run as they are, signed in by the person themselves; we never read, copy or store their sign-in tokens, and never give them file or shell tools. Keys go in the system keychain where possible, else a 0600 file; environment variables (`GEMINI_API_KEY`…) are offered.

## Web
`fud_web::serve(diary, ai, Options{port, open_browser}) -> anyhow::Result<()>` (axum; `public/` embedded with rust-embed, read from disk in debug builds). Listens on 127.0.0.1 only. The opening link carries a one-time key after `#`, which the page trades for an HttpOnly SameSite=Strict cookie. Every request checks Host and Origin (DNS rebinding, other sites), with a strict CSP and body limits.
- `POST /api/view {name,args}`, `POST /api/call {name,args}`, `POST /api/act {name,args}` → the diary
- `POST /api/ai {method,args}` for the plain AI methods; `POST /api/ai/food` and `/api/ai/coach` answer as newline-delimited JSON events; photos as multipart or base64
- `GET /api/events` (server-sent `change`), `GET /api/photo/<id>`
### Pages and design system (web-a makes these first, web-b uses them)
`public/lib.js` exports `html, render, useState, useEffect, useRef, useMemo` (preact), `api.view/call/act/ai/stream`, `useView(name,args)` (reloads on change), `navigate`, `t`, `format.{kcal,grams,weight,water,date,time,number}`.
`public/ui.js` exports components: `Page{title,actions}`, `Card`, `Row{icon,title,subtitle,value,onClick}`, `Button{kind:"primary"|"soft"|"plain"|"danger"}`, `IconButton`, `Icon{name}` (own inline SVG set), `Sheet{open,onClose,title}`, `Segmented{options,value,onChange}`, `Toggle`, `Select`, `Field{label,unit,…}`, `Gauge{value,goal}`, `SlantBar{value,goal,color}`, `LineChart{series,goal,range,format}`, `BarChart{bars,goal,line}`, `Ring`, `Empty{icon,title,text,action}`, `toast(text,{undo})`, `confirm({title,text,danger})`, `Skeleton`, `Emoji/FoodThumb`.
Each page file exports `default function XPage()`; web-b's pages are imported lazily by the shell at `#/progress`, `#/health`, `#/coach`, `#/workouts`, `#/settings/<section>`.
CSS variables: `--accent #FF375F`, `--accent-2 #FF6B8A`, `--water #0A84FF`, `--bg #000`, `--card #1C1C1E`, `--card-2`, `--line`, `--text`, `--muted`, `--radius 24px`. Light: `--bg #F4EBE0`, `--card #FDF8F0`. Dark gray: `#202124`/`#303136`.
Look: the iPhone app. Black background, rounded dark cards, heavy rounded numerals in pink, the calorie gauge made of small ticks in an arc with maintenance, deficit and weight beside it, slanted segmented macro bars, meals as grouped cards with emoji or photo thumbnails, a floating pink + with camera and microphone beside it. Phone width: bottom tab bar. Desktop width: a left sidebar, the day in the middle and a useful second column; it must look designed for a desktop, not a stretched phone. No glows, blobs, glass, gradients on text or 3D. Reference pictures: `/Users/apoorvdarshan/fud-ai/store/screenshots/ios/*.png`, `/Users/apoorvdarshan/fud-ai/web/assets/screenshots/*.webp`; mascots in `/Users/apoorvdarshan/fud-ai/web/assets/mascots`.

## Desktop app
`crates/desktop` is the same web app in a window of its own for macOS, Windows and Linux: `Fud AI.app` with `fud-ai-desktop` inside, `fud-ai-desktop.exe`, and `fud-ai-desktop` in an AppImage, a .deb or an .rpm. The diary folder, AI settings and page are those of `fud-ai web`; only the window is new, so the page is made once and has to be right in all of them.
- `fud-ai-desktop` opens the window, and closing it ends the app. `fud-ai-desktop mcp` is the MCP server on stdin/stdout, so AI apps don't need the `fud-ai` command. `--version` prints the version. `--check [FILE]` is for the release: it opens the window with the `FUD_AI_HOME` it is given and ends with 0 once the page has drawn, or with 1 after 60 seconds; what happened is written to `FILE`.
- Before the page's scripts run there is `window.fudDesktop = { system: "macos"|"windows"|"linux", version, program }`, where `program` is the full path of the running program, or of the AppImage it runs from. In a browser it doesn't exist. The page uses `desktop` from `lib.js` (null in a browser) and nothing else to tell them apart; styles use `[data-desktop]`, which `lib.js` sets on `<html>`. Text about a browser, a terminal or `fud-ai web` needs a version for the app.
- When a newer version is out, `window.fudDesktop.update = { version, url, installs, step }` is set and `new Event("fud-desktop-update")` is dispatched on `window`; `useUpdate()` in `lib.js` follows both. The note can be closed for that version, and Settings, About always shows it. With `installs` (a released copy on a Mac that this person may replace) the page offers `desktop.startUpdate()` instead of the link; `step` is then `{ percent }` while it downloads, when `desktop.stopUpdate()` stops it, and `{}` while it is checked and put in place. How that works is in `crates/desktop/src/renew.rs`.
- The window stays on `http://127.0.0.1:<port>`. Links to websites open in the browser, also those with `target="_blank"` and `window.open`. Downloads go to the Downloads folder.
- The window takes the page's colours. The app's own script (`crates/desktop/src/page.js`) reads `data-look` on `<html>`, the background of `<body>` and `look` in `localStorage`, and sends them with `window.ipc`. The page itself never uses `window.ipc`.
- On Linux the window is GTK 3 and WebKitGTK 4.1 from the system. The app id, the .desktop file, its icon and the window class are all `app.fud-ai.computer`, or the desktop shows the wrong name and icon. A second start brings the open window to the front, unless `FUD_AI_HOME` is set.
- The smallest window is 380x560. The Mac's web view uses the system's rounded font, which is wider than ours, so look at narrow pages there too.

## Browser extension
`extension/` is the same page, diary and AI inside Chrome, without the program: see its README. `core` and `ai` therefore also have to build for `wasm32-unknown-unknown` (`cargo clippy -p fud-extension --target wasm32-unknown-unknown`): take time, tasks and files from `fud_types::platform`, `store` and `config::fs`, and requests from `ai`'s `net`. In the page, use `extension` from `lib.js` to hide what it can't do.

## Terminal
`fud_tui::run(diary, ai) -> anyhow::Result<()>` with ratatui and crossterm. Truecolor with a 256/16-colour fallback and `NO_COLOR`, half-block and braille drawing, mouse, resize, wide emoji. Restores the terminal on every exit, also crashes.

## Commands (`crates/cli`)
`fud-ai` in a terminal: short welcome and the choices. `fud-ai web [--port n] [--no-open]`, `tui`, `log "2 eggs and toast" [--meal lunch] [--yes]`, `today`, `week`, `water 500ml`, `weight 77kg`, `ai [connect|use|list]`, `connect [address]` (phone), `link phone|computer|status|move|forget`, `demo [web|tui]`, `about`, `completions <shell>`, `export`, `import`, `backup`, `restore`, `--json` on reading commands, `--fresh` on `today` and `week` to wait for the phone, `help`, `--version`. Piped stdin with no command is the MCP server, and `fud-ai mcp` too.
