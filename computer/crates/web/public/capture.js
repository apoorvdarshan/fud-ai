// The camera, the microphone, barcodes and photos from files.
import { html, useState, useEffect, useRef, api, desktop, t } from "/lib.js";
import { Button, IconButton, Icon, Notice, Select, Spinner, Field } from "/ui.js";
import { readBarcode, isBarcode } from "/ean.js";

/** A JPEG no larger than an AI needs, turned the right way up. */
export async function shrink(file, most = 1600) {
  let picture;
  try { picture = await createImageBitmap(file, { imageOrientation: "from-image" }); } catch { const name = file.name || t("that photo"); throw new Error(desktop ? t("Fud AI can't open {name}. Use a JPEG, PNG or WebP.", { name }) : t("This browser can't open {name}. Use a JPEG, PNG or WebP.", { name })); }
  const k = Math.min(1, most / Math.max(picture.width, picture.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(picture.width * k); canvas.height = Math.round(picture.height * k);
  canvas.getContext("2d").drawImage(picture, 0, 0, canvas.width, canvas.height);
  picture.close();
  return new Promise((resolve, reject) => canvas.toBlob(blob => (blob ? resolve(blob) : reject(new Error(t("That photo can't be read.")))), "image/jpeg", 0.86));
}
export const base64Of = blob => new Promise((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(String(reader.result).split(",")[1]); reader.onerror = reject; reader.readAsDataURL(blob); });
export const imagesIn = list => [...(list || [])].filter(file => file?.type?.startsWith("image/"));

/** Opens the file window. */
export function pickPhotos(done, multiple = true) {
  const input = document.createElement("input");
  input.type = "file"; input.accept = "image/*"; input.multiple = multiple;
  input.onchange = () => { const files = imagesIn(input.files); if (files.length) done(files); };
  input.click();
}

/** Where to allow it: next to the address in a browser, in the system's settings for the desktop app. */
const mayNotUse = {
  camera: () => ({
    macos: t("Fud AI may not use the camera. Turn on Fud AI in System Settings, Privacy & Security, Camera, then close Fud AI and open it again."),
    windows: t("Fud AI may not use the camera. In Windows, open Settings, Privacy & security, Camera, and let desktop apps use the camera. Then try again."),
    linux: t("The camera doesn't work here. Update this computer's system, then open Fud AI again."),
  })[desktop?.system] || t("The browser may not use the camera. Allow it next to the address, then try again."),
  microphone: () => ({
    macos: t("Fud AI may not use the microphone. Turn on Fud AI in System Settings, Privacy & Security, Microphone, then close Fud AI and open it again."),
    windows: t("Fud AI may not use the microphone. In Windows, open Settings, Privacy & security, Microphone, and let desktop apps use the microphone. Then try again."),
    linux: t("The microphone doesn't work here. Update this computer's system, then open Fud AI again."),
  })[desktop?.system] || t("The browser may not use the microphone. Allow it next to the address, then try again."),
};
const cameraProblem = error => ({
  NotAllowedError: mayNotUse.camera(),
  NotFoundError: t("No camera was found on this computer."),
  OverconstrainedError: t("No camera was found on this computer."), // the same in WebKitGTK
  NotReadableError: t("Another app is using the camera. Close it, then try again."),
}[error?.name] || t("The camera didn't start."));

function useCamera() {
  const video = useRef(), stream = useRef();
  const [state, set] = useState({ ready: false, problem: null, cameras: [], id: null });
  const start = async id => {
    stream.current?.getTracks().forEach(track => track.stop());
    set(old => ({ ...old, ready: false, problem: null }));
    try {
      if (!navigator.mediaDevices) throw new Error("none");
      const now = await navigator.mediaDevices.getUserMedia({ video: { ...(id ? { deviceId: { exact: id } } : { facingMode: "environment" }), width: { ideal: 1920 }, height: { ideal: 1080 } }, audio: false });
      if (!video.current) { now.getTracks().forEach(track => track.stop()); return; }
      stream.current = now; video.current.srcObject = now;
      await video.current.play().catch(() => {});
      const cameras = (await navigator.mediaDevices.enumerateDevices()).filter(one => one.kind === "videoinput");
      set({ ready: true, problem: null, cameras, id: now.getVideoTracks()[0]?.getSettings().deviceId || id });
    } catch (error) { set(old => ({ ...old, ready: false, problem: cameraProblem(error) })); }
  };
  useEffect(() => { start(); return () => { stream.current?.getTracks().forEach(track => track.stop()); }; }, []);
  return { video, start, ...state };
}
const frameOf = (video, most = 1600) => {
  const k = Math.min(1, most / Math.max(video.videoWidth, video.videoHeight, 1)), canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(video.videoWidth * k)); canvas.height = Math.max(1, Math.round(video.videoHeight * k));
  canvas.getContext("2d", { willReadFrequently: true }).drawImage(video, 0, 0, canvas.width, canvas.height);
  return canvas;
};
const Viewfinder = ({ camera, children }) => html`<div class="viewfinder"><video ref=${camera.video} playsinline muted aria-label=${t("Camera picture")}></video>
  ${!camera.ready && !camera.problem && html`<span class="viewfinder-wait"><${Spinner} size=${28} label=${t("Starting the camera")} /></span>`}${camera.ready && children}</div>`;
const Cameras = ({ camera }) => camera.cameras.length > 1 && html`<${Select} label=${t("Camera")} options=${camera.cameras.map((one, i) => ({ value: one.deviceId, label: one.label || t("Camera {n}", { n: i + 1 }) }))} value=${camera.id} onChange=${camera.start} />`;

export function CameraView({ hint, onPhoto, onFiles }) {
  const camera = useCamera(), shutter = useRef();
  useEffect(() => { if (camera.ready) shutter.current?.querySelector("button")?.focus(); }, [camera.ready]);
  if (camera.problem) return html`<div class="stack-l"><${Notice} kind="bad">${camera.problem}<//><div class="line wrap"><${Button} kind="soft" icon="refresh" onClick=${() => camera.start()}>${t("Try again")}<//><${Button} kind="soft" icon="image" onClick=${() => pickPhotos(onFiles)}>${t("Choose a photo")}<//></div></div>`;
  return html`<div class="stack-l"><${Viewfinder} camera=${camera} />
    <div class="camera-bar"><${Button} kind="plain" icon="image" onClick=${() => pickPhotos(onFiles)}>${t("Choose a photo")}<//>
      <span ref=${shutter}><button type="button" class="shutter" aria-label=${t("Take photo")} title=${t("Take photo")} disabled=${!camera.ready} onClick=${() => frameOf(camera.video.current).toBlob(onPhoto, "image/jpeg", 0.88)}></button></span>
      <span class="camera-pick"><${Cameras} camera=${camera} /></span></div>
    ${hint && html`<p class="muted small center">${hint}</p>`}</div>`;
}

let detector;
async function codeIn(canvas) {
  if (detector === undefined) {
    try { detector = "BarcodeDetector" in window && (await BarcodeDetector.getSupportedFormats()).includes("ean_13") ? new BarcodeDetector({ formats: ["ean_13", "ean_8", "upc_a", "upc_e"] }) : null; } catch { detector = null; }
  }
  if (detector) { try { const found = (await detector.detect(canvas))[0]?.rawValue; if (found) return found; } catch { detector = null; } }
  return readBarcode(canvas.getContext("2d", { willReadFrequently: true }).getImageData(0, 0, canvas.width, canvas.height));
}

export function BarcodeView({ onCode, busy, problem }) {
  const camera = useCamera();
  const [typed, setTyped] = useState(""), [photo, setPhoto] = useState(null);
  const waiting = useRef(false); waiting.current = !!busy;
  useEffect(() => {
    if (!camera.ready) return;
    let here = true, last = null;
    const look = async () => {
      while (here) {
        if (!waiting.current && !document.hidden && camera.video.current?.videoWidth) {
          const code = await codeIn(frameOf(camera.video.current, 1100)).catch(() => null);
          // Twice the same, so a blur isn't taken for another product.
          if (here && code && code === last) { last = null; waiting.current = true; onCode(code); } else last = code;
        }
        await new Promise(next => setTimeout(next, 140));
      }
    };
    look();
    return () => { here = false; };
  }, [camera.ready, camera.id]);
  const fromPhoto = files => shrink(files[0], 1800).then(createImageBitmap).then(async picture => {
    const canvas = document.createElement("canvas"); canvas.width = picture.width; canvas.height = picture.height; canvas.getContext("2d").drawImage(picture, 0, 0);
    const code = await codeIn(canvas);
    if (code) { setPhoto(null); onCode(code); } else setPhoto(t("No barcode was found in that photo. Type its number instead."));
  }).catch(error => setPhoto(error.message));
  const digits = typed.replace(/\D/g, "");
  return html`<div class="stack-l">
    ${camera.problem ? html`<${Notice}>${camera.problem} ${t("You can also type the number.")}<//>` : html`<${Viewfinder} camera=${camera}><span class="barcode-frame"></span><//>`}
    ${(problem || photo) && html`<${Notice} kind="bad">${problem || photo}<//>`}
    <form class="barcode-type" onSubmit=${event => { event.preventDefault(); if (digits.length >= 8) onCode(digits); }}>
      <${Field} label=${t("Number under the barcode")} inputmode="numeric" autocomplete="off" value=${typed} onChange=${setTyped} hint=${digits.length > 7 && !isBarcode(digits) ? t("One digit may be wrong. You can still look it up.") : null} />
      <${Button} type="submit" busy=${busy} disabled=${digits.length < 8}>${t("Look up")}<//></form>
    <div class="line wrap between"><${Button} kind="plain" small icon="image" onClick=${() => pickPhotos(fromPhoto, false)}>${t("Use a photo of the barcode")}<//><${Cameras} camera=${camera} /></div>
    <p class="muted small">${t("Products come from Open Food Facts. Only the number is sent.")}</p></div>`;
}

export function VoiceView({ onText }) {
  const [state, set] = useState("starting"), [problem, setProblem] = useState(null), [seconds, setSeconds] = useState(0);
  const recorder = useRef(), meter = useRef(), keep = useRef(true), here = useRef(true);
  const start = async () => {
    set("starting"); setProblem(null); setSeconds(0); keep.current = true;
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      if (!here.current) { stream.getTracks().forEach(track => track.stop()); return; }
      const type = ["audio/webm;codecs=opus", "audio/mp4", "audio/ogg;codecs=opus"].find(one => MediaRecorder.isTypeSupported(one));
      const record = new MediaRecorder(stream, type ? { mimeType: type } : {}), parts = [];
      recorder.current = record;
      record.ondataavailable = event => parts.push(event.data);
      const sound = new AudioContext(), listen = sound.createAnalyser(); listen.fftSize = 256; sound.createMediaStreamSource(stream).connect(listen);
      const levels = new Uint8Array(listen.fftSize), history = Array(28).fill(0), began = Date.now();
      const draw = setInterval(() => {
        listen.getByteTimeDomainData(levels);
        history.push(Math.min(1, Math.sqrt(levels.reduce((all, v) => all + ((v - 128) / 128) ** 2, 0) / levels.length) * 5)); history.shift();
        [...(meter.current?.children || [])].forEach((bar, i) => { bar.style.scale = `1 ${0.08 + history[i] * 0.92}`; });
        const now = Math.floor((Date.now() - began) / 1000); setSeconds(now);
        if (now >= 120) record.state === "recording" && record.stop();
      }, 70);
      record.onstop = async () => {
        clearInterval(draw); sound.close(); stream.getTracks().forEach(track => track.stop());
        if (!keep.current || !here.current) return;
        set("reading");
        try {
          const answer = await api.transcribe(new Blob(parts, { type: record.mimeType || "audio/webm" }), navigator.language);
          if (!here.current) return;
          if (answer.text?.trim()) onText(answer.text.trim()); else { set("failed"); setProblem(t("Nothing was heard. Speak a little closer to the microphone.")); }
        } catch (error) { if (here.current) { set("failed"); setProblem(error.message); } }
      };
      record.start(); set("recording");
    } catch (error) { set("failed"); setProblem(["NotFoundError", "OverconstrainedError"].includes(error?.name) ? t("No microphone was found on this computer.") : mayNotUse.microphone()); }
  };
  useEffect(() => { start(); return () => { here.current = false; keep.current = false; if (recorder.current?.state === "recording") recorder.current.stop(); }; }, []);
  useEffect(() => { if (state === "recording") document.querySelector(".voice > .btn")?.focus(); }, [state]);
  if (problem) return html`<div class="voice"><${Notice} kind="bad">${problem}<//><${Button} kind="soft" icon="mic" onClick=${start}>${t("Try again")}<//></div>`;
  return html`<div class="voice"><h3 role="status">${state === "reading" ? t("Writing down what you said") : state === "recording" ? t("Say what you ate") : t("Starting the microphone")}</h3>
    <p class="muted">${t("Such as “two eggs on toast and a latte”.")}</p>
    <div class="meter" ref=${meter} aria-hidden="true">${Array.from({ length: 28 }, (_, i) => html`<i key=${i}></i>`)}</div>
    <span class="muted num">${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}</span>
    ${state === "reading" ? html`<${Spinner} size=${32} label=${t("Working")} />` : html`<${Button} icon="check" autofocus disabled=${state !== "recording"} onClick=${() => recorder.current?.stop()}>${t("Done")}<//>`}</div>`;
}
