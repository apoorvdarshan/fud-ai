// The browser's own database, where the extension keeps the diary, its settings and photos.
// The worker writes; the background script only reads photos and adds their small copies.
const NAMES = ["rows", "undo", "files", "photos", "small"];
const MONTH = 30 * 86_400_000;
/** The shorter side of a small copy, as `crates/core/src/thumbnail.rs` makes it. */
const SIDE = 240;

let opening = null;
const database = () => (opening ||= new Promise((done, failed) => {
  const request = indexedDB.open("fud-ai", 1);
  request.onupgradeneeded = () => { for (const name of NAMES) request.result.createObjectStore(name); };
  request.onsuccess = () => {
    const found = request.result;
    found.onversionchange = () => { found.close(); opening = null; };
    found.onclose = () => { opening = null; };
    done(found);
  };
  request.onerror = () => { opening = null; failed(request.error); };
}));

const result = request => new Promise((done, failed) => { request.onsuccess = () => done(request.result); request.onerror = () => failed(request.error); });

/** All of it is written, or nothing. */
async function change(names, make) {
  const work = (await database()).transaction(names, "readwrite", { durability: "strict" });
  const finished = new Promise((done, failed) => { work.oncomplete = () => done(); work.onabort = () => failed(work.error); });
  try { make(name => work.objectStore(name)); } catch (error) { work.abort(); await finished.catch(() => {}); throw error; }
  return finished;
}

/** Saves what the diary hands over, in its order: see `takeSaves` in `src/lib.rs`. */
export const save = list => change(NAMES, store => {
  for (const [what, ...rest] of list) {
    if (what === "row") { const [kind, id, data] = rest; if (data === null) store("rows").delete([kind, id]); else store("rows").put(data, [kind, id]); }
    else if (what === "undo" || what === "file") { const [key, data] = rest, one = store(what === "undo" ? "undo" : "files"); if (data === null) one.delete(key); else one.put(data, key); }
    else if (what === "photo") { const [id, data] = rest; store("photos").put({ data, at: Date.now() }, id); store("small").delete(id); }
    else if (what === "no-photos") { store("photos").clear(); store("small").clear(); }
    else throw new Error(`Can't save ${what}`);
  }
});

/** { rows: [[kind, id, data]], undo: [data], files: [[name, data]] } */
export async function readAll() {
  const work = (await database()).transaction(["rows", "undo", "files"]);
  const both = async name => { const store = work.objectStore(name), [keys, data] = await Promise.all([result(store.getAllKeys()), result(store.getAll())]); return keys.map((key, i) => [key, data[i]]); };
  const [rows, undo, files] = await Promise.all(["rows", "undo", "files"].map(both));
  return { rows: rows.map(([[kind, id], data]) => [kind, id, data]), undo: undo.map(([, data]) => data), files };
}

const get = async (name, key) => result((await database()).transaction(name).objectStore(name).get(key));
export const readPhoto = async id => (await get("photos", id))?.data || null;

/** A small copy for lists, made the first time it is needed. */
export async function readSmallPhoto(id) {
  const kept = await get("small", id);
  if (kept) return kept;
  const photo = await readPhoto(id);
  if (!photo) return null;
  try {
    const picture = await createImageBitmap(new Blob([photo]), { imageOrientation: "from-image" });
    const share = Math.min(1, SIDE / Math.min(picture.width, picture.height));
    const canvas = new OffscreenCanvas(Math.max(1, Math.round(picture.width * share)), Math.max(1, Math.round(picture.height * share)));
    const context = canvas.getContext("2d");
    context.imageSmoothingQuality = "high";
    context.drawImage(picture, 0, 0, canvas.width, canvas.height);
    picture.close();
    const small = new Uint8Array(await (await canvas.convertToBlob({ type: "image/jpeg", quality: 0.8 })).arrayBuffer());
    await change(["photos", "small"], store => {
      // It may have been deleted while this was made.
      const still = store("photos").getKey(id);
      still.onsuccess = () => { if (still.result !== undefined) store("small").put(small, id); };
    });
    return small;
  } catch { return photo; }
}

/** Removes photos nothing in the diary mentions any more, a month after they were made. */
export const removeOldPhotos = used => change(["photos", "small"], store => {
  const keep = new Set(used), cursor = store("photos").openCursor();
  cursor.onsuccess = () => {
    const at = cursor.result;
    if (!at) return;
    if (!keep.has(at.key) && Date.now() - at.value.at > MONTH) { store("small").delete(at.key); at.delete(); }
    at.continue();
  };
});
