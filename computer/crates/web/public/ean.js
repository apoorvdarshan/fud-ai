// Reads EAN-13, UPC-A and EAN-8 barcodes from a picture, for browsers without their own BarcodeDetector.
const DIGITS = ["3211", "2221", "2122", "1411", "1132", "1231", "1114", "1312", "1213", "3112"].map(text => [...text].map(Number));
const FIRST = ["LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"];

export function isBarcode(code) {
  if (!/^\d{8}$|^\d{12,13}$/.test(code)) return false;
  const digits = [...code].map(Number), check = digits.pop();
  const sum = digits.reverse().reduce((all, digit, i) => all + digit * (i % 2 ? 1 : 3), 0);
  return (10 - (sum % 10)) % 10 === check;
}

/** Four bars as a digit; `flipped` tells the G set, which is the L set backwards. */
function digitOf(runs, at) {
  const four = runs.slice(at, at + 4), total = four[0] + four[1] + four[2] + four[3];
  let best = null, least = 0.75;
  for (let digit = 0; digit < 10; digit++) for (const flipped of [false, true]) {
    let off = 0;
    for (let i = 0; i < 4; i++) off += Math.abs((four[i] / total) * 7 - DIGITS[digit][flipped ? 3 - i : i]);
    if (off < least * 2) { least = off / 2; best = { digit, flipped }; }
  }
  return best;
}
const even = (runs, at, count, one) => { for (let i = 0; i < count; i++) if (runs[at + i] < one * 0.4 || runs[at + i] > one * 1.9) return false; return true; };

function readRuns(runs, dark) {
  for (const [size, half] of [[59, 6], [43, 4]]) for (let at = dark ? 0 : 1; at + size <= runs.length; at += 2) {
    let width = 0;
    for (let i = 0; i < size; i++) width += runs[at + i];
    const one = width / (half === 6 ? 95 : 67), middle = at + 3 + half * 4;
    if (!even(runs, at, 3, one) || !even(runs, middle, 5, one) || !even(runs, at + size - 3, 3, one)) continue;
    // Some white has to surround it.
    if ((runs[at - 1] ?? 99) < one * 4 || (runs[at + size] ?? 99) < one * 4) continue;
    const left = [], right = [];
    for (let i = 0; i < half; i++) { left.push(digitOf(runs, at + 3 + i * 4)); right.push(digitOf(runs, middle + 5 + i * 4)); }
    if ([...left, ...right].some(digit => !digit)) continue;
    // Read backwards when the right half has the flipped digits.
    if (right.some(digit => digit.flipped)) continue;
    let code = [...left, ...right].map(digit => digit.digit).join("");
    if (half === 6) { const first = FIRST.indexOf(left.map(digit => (digit.flipped ? "G" : "L")).join("")); if (first < 0) continue; code = first + code; } else if (left.some(digit => digit.flipped)) continue;
    if (isBarcode(code)) return code;
  }
  return null;
}

function readLine(gray) {
  // Dark or light compared with its surroundings, so shadows don't matter.
  const width = gray.length, reach = Math.max(8, Math.round(width / 16)), sums = new Float64Array(width + 1);
  for (let i = 0; i < width; i++) sums[i + 1] = sums[i] + gray[i];
  const runs = [];
  let dark = null, first = false, length = 0;
  for (let i = 0; i < width; i++) {
    const from = Math.max(0, i - reach), to = Math.min(width, i + reach), now = gray[i] < (sums[to] - sums[from]) / (to - from) - 6;
    if (dark === null) { dark = now; first = now; }
    if (now === dark) length++; else { runs.push(length); dark = now; length = 1; }
  }
  runs.push(length);
  return readRuns(runs, first) || readRuns(runs.slice().reverse(), runs.length % 2 ? first : !first);
}

/** The code in an ImageData, or null. Looks along rows, then columns. */
export function readBarcode({ data, width, height }) {
  const line = (length, at) => { const gray = new Float32Array(length); for (let i = 0; i < length; i++) { const p = at(i) * 4; gray[i] = data[p] * 0.3 + data[p + 1] * 0.59 + data[p + 2] * 0.11; } return readLine(gray); };
  for (let i = 0; i < 25; i++) {
    const part = 0.5 + (i % 2 ? -1 : 1) * Math.ceil(i / 2) * 0.035;
    const code = line(width, x => Math.floor(height * part) * width + x) || line(height, y => y * width + Math.floor(width * part));
    if (code) return code;
  }
  return null;
}
