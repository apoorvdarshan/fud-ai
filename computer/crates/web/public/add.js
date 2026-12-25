// Adding food: words, photos, a label, a barcode, the voice, by hand, or something eaten before. All of them end at the same check before saving.
import { html, useState, useEffect, useRef, api, attempt, t, format, on, emit, openSheet, useView, useAppState, listOf, mealName, MEALS, today } from "/lib.js";
import { Sheet, Button, IconButton, Icon, IconTile, Card, List, Row, Field, Select, Segmented, FoodThumb, Notice, Empty, Skeleton, Spinner, toast } from "/ui.js";
import { FoodEditor, WhenFields, readFood, newFood, forSaving, whenFor, atIso, servingText, macroText, scaled } from "/food.js";
import { CameraView, BarcodeView, VoiceView, shrink, base64Of, pickPhotos } from "/capture.js";

const TABS = [["recent", t("Recent")], ["frequent", t("Frequent")], ["favorites", t("Favorites")], ["saved", t("Saved")], ["reference", t("Basic foods")]];
const dayName = when => format.date(when.date, "relative");

function Library({ query, when, onPick, onAdded }) {
  const [tab, setTab] = useState("recent"), [adding, setAdding] = useState(null);
  const [late, setLate] = useState(query);
  useEffect(() => { const wait = setTimeout(() => setLate(query.trim()), 160); return () => clearTimeout(wait); }, [query]);
  const { data, error } = useView("library", { query: late, tab }, { keep: true });
  // With words typed, plain foods are looked up too, so nothing depends on an AI.
  const basic = useView("library", late.length > 1 && tab !== "reference" ? { query: late, tab: "reference" } : null, { keep: true });
  const items = listOf(data, "items", "foods"), more = late.length > 1 && tab !== "reference" ? listOf(basic.data, "items", "foods").slice(0, 12) : [];
  const quick = async item => {
    setAdding(item.id);
    const done = await attempt(() => api.call("log_saved_food", { saved_food_id: item.id, servings: 1, meal: when.meal, date: when.date, time: when.time }), { done: when.date > today() ? t("Planned {name}", { name: item.name }) : t("Added {name} to {meal}", { name: item.name, meal: mealName(when.meal) }), undo: true });
    setAdding(null);
    if (done) onAdded?.();
  };
  const row = item => html`<${Row} key=${item.id} class="food-row" thumb=${html`<${FoodThumb} item=${item} size=${44} />`} title=${item.name} subtitle=${[item.brand, servingText(item), macroText(item)].filter(Boolean).join(" · ")} value=${format.kcal(item.calories)} chevron=${false} onClick=${() => onPick(item)}
    trailing=${html`<${IconButton} icon=${adding === item.id ? "check" : "plus"} kind="round" label=${t("Add {name} now", { name: item.name })} disabled=${adding === item.id} onClick=${() => quick(item)} />`} />`;
  const none = { recent: t("Foods you log show up here."), frequent: t("Foods you log often show up here."), favorites: t("Tap the heart on a food to keep it here."), saved: t("Meals you save show up here."), reference: t("Type a food, such as “banana” or “cooked rice”.") }[tab];
  return html`<div class="library"><div class="library-tabs"><${Segmented} label=${t("Foods")} options=${TABS.map(([value, label]) => ({ value, label }))} value=${tab} onChange=${setTab} /></div>
    ${error ? html`<${Notice} kind="bad">${error.message}<//>` : !data ? html`<${Card}><${Skeleton} lines=${4} /><//>` : items.length ? html`<${List} label=${t("Foods")}>${items.map(row)}<//>` : !more.length && html`<${Empty} icon=${late ? "search" : "clock"} title=${late ? t("Nothing found for “{query}”", { query: late }) : t("Nothing here yet")} text=${late && tab !== "reference" ? t("Press Enter to let your AI work it out, or enter it by hand.") : none} />`}
    ${more.length > 0 && html`<h3 class="library-more">${t("Basic foods")}</h3><${List} label=${t("Basic foods")}>${more.map(row)}<//>`}</div>`;
}

function Ways({ onWay, ai }) {
  const ways = [["camera", "camera", t("Camera"), "accent", true], ["photo", "image", t("Photo"), "accent", true], ["voice", "mic", t("Voice"), "accent", true], ["label", "label", t("Label"), "body", true], ["barcode", "barcode", t("Barcode"), "food", false], ["manual", "edit", t("By hand"), "burn", false]];
  return html`<div class="ways" role="group" aria-label=${t("Other ways to add food")}>${ways.map(([key, icon, label, color, needs]) => html`<button type="button" key=${key} class="way" onClick=${() => (needs && !ai ? openSheet("connect-ai") : onWay(key))} title=${needs && !ai ? t("Needs an AI") : undefined}><${IconTile} icon=${icon} color=${needs && !ai ? "muted" : color} size=${44} /><span>${label}</span></button>`)}</div>`;
}

const useUrls = blobs => {
  const [urls, set] = useState([]);
  useEffect(() => { const made = blobs.map(blob => URL.createObjectURL(blob)); set(made); return () => made.forEach(url => URL.revokeObjectURL(url)); }, [blobs]);
  return urls;
};

export function AddSheet({ args, onClose }) {
  const state = useAppState(), ai = !!state.ai?.ready;
  const first = { photo: "home", text: "home", search: "home", undefined: "home" }[args.mode] || args.mode;
  const [step, setStep] = useState(first === "manual" ? "review" : ["camera", "label", "voice"].includes(first) && !ai ? "home" : first);
  const [text, setText] = useState(args.text || ""), [photos, setPhotos] = useState([]), [when, setWhen] = useState(() => whenFor(args));
  const [foods, setFoods] = useState(first === "manual" ? [newFood()] : []), [at, setAt] = useState(0), [source, setSource] = useState(first === "manual" ? "manual" : "textInput");
  const [progress, setProgress] = useState(""), [question, setQuestion] = useState(null), [answer, setAnswer] = useState(""), [problem, setProblem] = useState(null), [busy, setBusy] = useState(false);
  const from = useRef(null), job = useRef(null), box = useRef(), kind = useRef("auto");
  const urls = useUrls(photos), touched = useRef(false);
  useEffect(() => () => job.current?.abort(), []);
  // Each step starts at its top, and the keyboard stays inside the window.
  useEffect(() => {
    const dialog = document.querySelector("dialog.add"); if (!dialog) return;
    dialog.querySelector(".sheet-body").scrollTop = 0;
    if (!dialog.contains(document.activeElement)) (step === "home" && matchMedia("(pointer: fine)").matches && box.current ? box.current : dialog).focus({ preventScroll: true });
  }, [step]);

  const usePhotos = async (files, as = "auto") => {
    try {
      const small = await Promise.all([...files].slice(0, 8).map(file => shrink(file)));
      kind.current = as; setPhotos(old => [...old, ...small].slice(0, 8)); setStep("home"); setProblem(null);
      setTimeout(() => box.current?.focus(), 60);
    } catch (error) { toast(error.message, { bad: true }); }
  };
  useEffect(() => on("add-photos", files => usePhotos(files)), []);
  useEffect(() => { if (args.files?.length) usePhotos(args.files); if (args.mode === "photo" && !args.files) (ai ? pickPhotos(usePhotos) : openSheet("connect-ai")); if (args.go && args.text) analyze(args.text); if (args.item) pick(args.item); }, []);

  const analyze = async (words = text, pictures = photos, as = kind.current) => {
    if (!words.trim() && !pictures.length) return;
    if (!ai) { openSheet("connect-ai"); return; }
    job.current?.abort();
    const mine = (job.current = new AbortController());
    setStep("working"); setProblem(null); setQuestion(null); setProgress(pictures.length ? t("Looking at your photo") : t("Reading what you ate"));
    try {
      const sent = await Promise.all(pictures.map(async blob => ({ data: await base64Of(blob), type: "image/jpeg" })));
      const result = await api.stream("food", { text: words.trim() || null, photos: sent, kind: as, context: { meal: when.meal, date: when.date } }, event => { if (event.type === "progress") setProgress(event.text); }, mine.signal);
      const found = listOf(result, "foods").map(readFood);
      if (result?.question && !found.length) { setQuestion(result.question); setStep("question"); return; }
      if (!found.length) throw new Error(t("No food was found. Say it in other words or use another photo."));
      setSource(as === "label" ? "nutritionLabel" : pictures.length ? "snapFood" : "textInput"); from.current = null; touched.current = false;
      setFoods(found); setAt(0); setStep("review");
    } catch (error) { if (error.name === "AbortError") return; setProblem(error.message); setStep("home"); }
  };
  const lookUp = async code => {
    setBusy(true); setProblem(null);
    try {
      const { food } = await api.ai("lookupBarcode", { code });
      if (!food) throw new Error(t("Open Food Facts doesn't know this barcode. Take a photo of the label instead."));
      setSource("barcode"); from.current = null; setPhotos([]); setFoods([readFood({ ...food, barcode: food.barcode || code })]); setAt(0); setStep("review");
    } catch (error) { setProblem(error.message); }
    setBusy(false);
  };
  const pick = async item => {
    let whole = item;
    try { whole = { ...item, ...(await api.view("food", { id: item.id })) }; } catch { /* the list has enough */ }
    const food = readFood(whole);
    from.current = { id: item.id, food }; touched.current = false;
    setSource(whole.source || "manual"); setPhotos([]); setFoods([food]); setAt(0); setStep("review");
  };
  const way = key => {
    setProblem(null);
    if (key === "photo") pickPhotos(usePhotos);
    else if (key === "manual") { from.current = null; setSource("manual"); setPhotos([]); setFoods([{ ...newFood(), name: text.trim() }]); setAt(0); setStep("review"); } else setStep(key);
  };
  const change = food => { touched.current = true; setFoods(foods.map((old, i) => (i === at ? food : old))); };

  const save = async () => {
    const nameless = foods.findIndex(food => !food.name.trim());
    if (nameless >= 0) { setAt(nameless); toast(t("Give the food a name first."), { bad: true }); return; }
    setBusy(true);
    const planned = when.date > today();
    const done = await attempt(async () => {
      const same = from.current;
      // Something logged before, only more or less of it: the diary has the rest already.
      const k = same && foods[0].serving.unit === same.food.serving.unit ? foods[0].serving.amount / same.food.serving.amount : 0;
      const plain = same && k > 0 && k <= 20 && JSON.stringify(forSaving(scaled(same.food, k))) === JSON.stringify(forSaving(foods[0]));
      if (plain) return api.call("log_saved_food", { saved_food_id: same.id, servings: +k.toFixed(4), meal: when.meal, date: when.date, time: when.time });
      const photo = photos[0] && source !== "nutritionLabel" ? (await api.addPhoto(photos[0])).id : foods.length === 1 ? foods[0].photo || undefined : undefined;
      return api.act("log_foods", { foods: foods.map(forSaving), meal: when.meal, at: atIso(when), date: when.date, time: when.time, photo, source });
    }, { done: planned ? t("Planned {n} foods", { n: foods.length }) : t("Added {n} foods", { n: foods.length }), undo: true });
    setBusy(false);
    if (done) onClose();
  };

  const back = { review: "home", camera: "home", label: "home", barcode: "home", voice: "home", question: "home" }[step];
  const title = { home: t("Add food"), camera: t("Take a photo"), label: t("Nutrition label"), barcode: t("Barcode"), voice: t("Voice"), working: t("Working it out"), question: t("One question"), review: from.current ? t("Add again") : t("Check and save") }[step];
  const leading = back && html`<${IconButton} icon="chevron-left" kind="round" label=${t("Back")} onClick=${() => { setStep(back); setProblem(null); }} />`;
  const total = foods.reduce((all, food) => all + food.calories, 0);
  const footer = step === "review" && html`<div class="save-bar"><${WhenFields} when=${when} onChange=${setWhen} /><${Button} busy=${busy} onClick=${save}>${when.date > today() ? t("Plan for {day}", { day: dayName(when) }) : t("Add {kcal}", { kcal: format.kcal(total) })}<//></div>`;
  return html`<${Sheet} title=${title} size=${step === "review" ? "l" : "m"} class=${`add at-${step}`} leading=${leading} footer=${footer} onClose=${onClose} guard=${() => step !== "review" || !touched.current || !busy}>
    ${step === "home" && html`
      <form class="ask" onSubmit=${event => { event.preventDefault(); analyze(); }}>
        ${urls.length > 0 && html`<div class="ask-photos">${urls.map((url, i) => html`<span key=${url}><img src=${url} alt=${t("Photo {n}", { n: i + 1 })} /><${IconButton} icon="close" size=${13} label=${t("Remove photo")} onClick=${() => setPhotos(photos.filter((_, one) => one !== i))} /></span>`)}</div>`}
        <textarea ref=${box} rows="2" autofocus aria-label=${t("What did you eat?")} placeholder=${photos.length ? t("Add a word about it, or leave this empty") : ai ? t("What did you eat? Such as “2 eggs, toast and a latte”") : t("Search your foods and basic foods")} value=${text} onInput=${event => setText(event.currentTarget.value)} onKeyDown=${event => { if (event.key === "Enter" && !event.shiftKey && !event.isComposing) { event.preventDefault(); analyze(); } }}></textarea>
        <div class="ask-bar"><span class="ask-when"><${Select} label=${t("Meal")} options=${MEALS.map(value => ({ value, label: mealName(value) }))} value=${when.meal} onChange=${meal => setWhen(whenFor({ date: when.date, meal }))} /><span class="muted small">${dayName(when)}</span></span>
          ${ai ? html`<${Button} type="submit" small disabled=${!text.trim() && !photos.length}>${t("Work it out")}<//>` : html`<${Button} kind="soft" small icon="ai" onClick=${() => openSheet("connect-ai")}>${t("Connect an AI")}<//>`}</div></form>
      ${problem && html`<${Notice} kind="bad" action=${html`<${Button} kind="plain" small onClick=${() => way("manual")}>${t("Enter by hand")}<//>`}>${problem}<//>`}
      ${!photos.length && html`<${Ways} onWay=${way} ai=${ai} /><${Library} query=${text} when=${when} onPick=${pick} />`}`}
    ${step === "camera" && html`<${CameraView} onPhoto=${blob => { kind.current = "auto"; setPhotos([blob]); analyze(text, [blob], "auto"); }} onFiles=${usePhotos} />`}
    ${step === "label" && html`<${CameraView} hint=${t("Hold the nutrition table straight and close enough to read.")} onPhoto=${blob => { kind.current = "label"; setPhotos([blob]); analyze("", [blob], "label"); }} onFiles=${files => usePhotos(files, "label")} />`}
    ${step === "barcode" && html`<${BarcodeView} onCode=${lookUp} busy=${busy} problem=${problem} />`}
    ${step === "voice" && html`<${VoiceView} onText=${words => { setText(words); analyze(words, [], "auto"); }} />`}
    ${step === "working" && html`<div class="working">${urls[0] ? html`<img src=${urls[0]} alt="" />` : html`<blockquote>${text}</blockquote>`}<div class="line"><${Spinner} size=${22} /><b role="status">${progress}</b></div><${Button} kind="soft" onClick=${() => { job.current?.abort(); setStep("home"); }}>${t("Stop")}<//></div>`}
    ${step === "question" && html`<form class="stack-l" onSubmit=${event => { event.preventDefault(); analyze(`${text}\n${question}\n${answer}`.trim()); }}><h3>${question}</h3><${Field} label=${t("Your answer")} value=${answer} onChange=${setAnswer} autofocus /><${Button} type="submit" disabled=${!answer.trim()}>${t("Go on")}<//></form>`}
    ${step === "review" && html`
      ${foods.length > 1 && html`<div class="found" role="group" aria-label=${t("Foods found")}>${foods.map((food, i) => html`<div key=${i} class=${i === at ? "on" : ""}><button type="button" aria-pressed=${i === at} onClick=${() => setAt(i)}><${FoodThumb} item=${{ ...food, photo: null }} size=${38} /><span class="row-text"><b>${food.name}</b><small>${format.kcal(food.calories)}</small></span></button><${IconButton} icon="close" size=${15} label=${t("Remove {name}", { name: food.name })} onClick=${() => { setFoods(foods.filter((_, one) => one !== i)); setAt(0); }} /></div>`)}</div>`}
      ${foods[at] && html`<${FoodEditor} key=${at} food=${foods[at]} onChange=${change} photo=${urls[0]} autofocus=${source === "manual" && !foods[at].name} />`}
      <p class="muted small">${t("Nutrition numbers are estimates.")}</p>`}
  <//>`;
}

/** Dropping a photo anywhere, or pasting one, adds it. */
export function useDroppedPhotos(ai) {
  const [over, setOver] = useState(false);
  useEffect(() => {
    let leaving;
    const has = event => [...(event.dataTransfer?.types || [])].includes("Files");
    const give = files => { if (!ai) return openSheet("connect-ai"); if (document.querySelector("dialog.add")) emit("add-photos", files); else openSheet("add", { files }); };
    const drag = event => { if (event.defaultPrevented || !has(event)) return; event.preventDefault(); setOver(true); clearTimeout(leaving); leaving = setTimeout(() => setOver(false), 250); };
    const drop = event => { setOver(false); if (event.defaultPrevented || !has(event)) return; event.preventDefault(); const files = [...event.dataTransfer.files].filter(file => file.type.startsWith("image/")); if (files.length) give(files); else toast(t("Drop a photo of food here."), { bad: true }); };
    const paste = event => { if (event.defaultPrevented) return; const files = [...(event.clipboardData?.files || [])].filter(file => file.type.startsWith("image/")); if (files.length) { event.preventDefault(); give(files); } };
    addEventListener("dragover", drag); addEventListener("drop", drop); addEventListener("paste", paste);
    return () => { removeEventListener("dragover", drag); removeEventListener("drop", drop); removeEventListener("paste", paste); };
  }, [ai]);
  return over;
}
