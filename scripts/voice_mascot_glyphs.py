#!/usr/bin/env python3
"""Make one-colour glyphs of the voice mascots for the system "Talk to Fud AI" entry points.

Lock Screen and Control Center controls on iOS draw only symbol images, and Android's
Quick Settings tile tints a single-colour icon, so neither can show the mascot artwork
itself. This traces each mascot's artwork (ios/calorietracker/Assets.xcassets) into a
silhouette with its eyes, mouth and inner lines cut out, then writes:

  ios/FudAIWidgets/ControlSymbols.xcassets/ControlMascot<Name>.symbolset   (custom SF Symbol)
  android/app/src/main/res/drawable/ic_tile_mascot_<name>.xml             (vector drawable)

The Classic Orb has no glyph here: iOS keeps a system symbol and Android ic_voice_orb.

Needs potrace and swiftdraw (brew install potrace swiftdraw) and Python with Pillow.
Run from anywhere: python3 scripts/voice_mascot_glyphs.py
"""
import json
import os
import re
import subprocess
import tempfile

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, "ios/calorietracker/Assets.xcassets")
SYMBOLS = os.path.join(ROOT, "ios/FudAIWidgets/ControlSymbols.xcassets")
DRAWABLES = os.path.join(ROOT, "android/app/src/main/res/drawable")
SIZE = 1024

# Per mascot: the asset suffix, the luminance below which a pixel is a feature to cut out,
# how far in from the edge cutting starts (fraction of the side), how much to thicken the
# cut lines (px), the speck size potrace drops, and where the smile goes (the mouth points
# in VoiceMascotPreferences.swift). Some mascots need one of two extra rules:
#   dark_top  - a lighter threshold above a line, for the croissant's creases;
#   separate  - keep the eyes apart from a darker region above them (the flan's caramel).
MASCOTS = [
    dict(name="brulee", asset="", dark=100, rim=0.03, grow=9, speck=900, mouth=(0.477, 0.787), mouth_stroke=0.03),
    dict(name="alien", asset="Alien", dark=70, rim=0.03, grow=3, speck=200, mouth=(0.521, 0.773)),
    dict(name="star", asset="Star", dark=95, rim=0.03, grow=3, speck=60, mouth=(0.514, 0.576)),
    dict(name="croissantCat", asset="CroissantCat", dark=80, rim=0.03, grow=4, speck=300, mouth=(0.501, 0.606),
         dark_top=(125, 0.4)),
    dict(name="bomboloni", asset="Bomboloni", dark=100, rim=0.03, grow=0, speck=300, mouth=(0.495, 0.652),
         separate=(45, 0.52, 12)),
    dict(name="cherry", asset="Cherry", dark=80, rim=0.03, grow=4, speck=200, mouth=(0.506, 0.721)),
    dict(name="teddy", asset="Teddy", dark=95, rim=0.03, grow=3, speck=60, mouth=(0.529, 0.714)),
    dict(name="jam", asset="Jam", dark=80, rim=0.03, grow=5, speck=300, mouth=(0.496, 0.584)),
]

# iOS symbols are at most this much wider than tall, so a wide mascot does not spill out
# of the round Lock Screen button.
MAX_SYMBOL_ASPECT = 1.35


def morph(mask, px, grow):
    filt = ImageFilter.MaxFilter if grow else ImageFilter.MinFilter
    while px > 0:
        step = min(px, 6)
        mask = mask.filter(filt(2 * step + 1))
        px -= step
    return mask


def band(top_fraction=None, below_fraction=None):
    mask = Image.new("L", (SIZE, SIZE), 0)
    if top_fraction is not None:
        ImageDraw.Draw(mask).rectangle([0, 0, SIZE, int(SIZE * top_fraction)], fill=255)
    else:
        ImageDraw.Draw(mask).rectangle([0, int(SIZE * below_fraction), SIZE, SIZE], fill=255)
    return mask


def glyph_mask(p):
    art = os.path.join(ART, "VoiceMascot%s.imageset" % p["asset"])
    png = sorted(f for f in os.listdir(art) if f.endswith(".png"))[0]
    image = Image.open(os.path.join(art, png)).convert("RGBA").resize((SIZE, SIZE), Image.LANCZOS)
    body = image.split()[3].point(lambda a: 255 if a > 110 else 0)
    lum = image.convert("RGB").convert("L")
    dark = lum.point(lambda v: 255 if v < p["dark"] else 0)
    if "dark_top" in p:
        limit, fraction = p["dark_top"]
        lighter = lum.point(lambda v: 255 if v < limit else 0)
        dark = ImageChops.lighter(dark, ImageChops.multiply(lighter, band(top_fraction=fraction)))
    if "separate" in p:
        limit, fraction, ring = p["separate"]
        eyes = ImageChops.multiply(lum.point(lambda v: 255 if v < limit else 0), band(below_fraction=fraction))
        dark = ImageChops.lighter(ImageChops.subtract(dark, morph(eyes, ring, grow=True)), eyes)
    inner = morph(body, int(SIZE * p["rim"]), grow=False)
    holes = ImageChops.multiply(dark, inner)
    if p["grow"]:
        holes = ImageChops.multiply(morph(holes, p["grow"], grow=True), inner)
    # The resting smile VoiceMascotView draws, drawn bolder so it reads at icon size.
    draw = ImageDraw.Draw(holes)
    mx, my = p["mouth"][0] * SIZE, p["mouth"][1] * SIZE
    half, depth = SIZE * 0.05, SIZE * 0.035
    width = int(SIZE * p.get("mouth_stroke", 0.022))
    points = []
    for i in range(41):
        t = i / 40
        points.append(((1 - t) ** 2 * (mx - half) + 2 * (1 - t) * t * mx + t ** 2 * (mx + half),
                       (1 - t) ** 2 * my + 2 * (1 - t) * t * (my + depth) + t ** 2 * my))
    draw.line(points, fill=255, width=width, joint="curve")
    for x, y in (points[0], points[-1]):
        draw.ellipse([x - width / 2, y - width / 2, x + width / 2, y + width / 2], fill=255)
    return ImageChops.subtract(body, holes)


def trace(mask, speck, folder, name):
    pbm = os.path.join(folder, name + ".pbm")
    mask.point(lambda v: 0 if v > 127 else 255).convert("1").save(pbm)
    svg = os.path.join(folder, name + ".svg")
    subprocess.run(["potrace", pbm, "-b", "svg", "--flat", "-t", str(speck), "-a", "1.0", "-O", "0.6", "-o", svg],
                   check=True)
    text = open(svg).read()
    path = re.search(r'<path d="([^"]+)"', text).group(1)
    return " ".join(path.split())


def frame(box, aspect=None, square=False):
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    if square:
        w = h = max(w, h)
    elif w / h > aspect:
        h = w / aspect
    pad = (0.04 if square else 0.01) * max(w, h)
    w, h = w + 2 * pad, h + 2 * pad
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    # Potrace writes y up in tenths of a pixel; this maps it into the frame.
    return w, h, -(cx - w / 2), SIZE - (cy - h / 2)


def symbol_name(name):
    return "ControlMascot" + name[0].upper() + name[1:]


def drawable_name(name):
    return "ic_tile_mascot_" + re.sub(r"([A-Z])", lambda m: "_" + m.group(1).lower(), name)


def write_symbol(folder, name, path, box):
    w, h, tx, ty = frame(box, aspect=MAX_SYMBOL_ASPECT)
    source = os.path.join(folder, name + "-framed.svg")
    with open(source, "w") as f:
        f.write('<svg xmlns="http://www.w3.org/2000/svg" width="%.3f" height="%.3f" viewBox="0 0 %.3f %.3f">'
                '<g transform="translate(%.3f,%.3f) scale(0.1,-0.1)"><path d="%s"/></g></svg>\n'
                % (w, h, w, h, tx, ty, path))
    symbol = symbol_name(name)
    out = os.path.join(SYMBOLS, symbol + ".symbolset")
    os.makedirs(out, exist_ok=True)
    subprocess.run(["swiftdraw", source, "--format", "sfsymbol", "--insets", "0,0,0,0", "--quiet",
                    "--output", os.path.join(out, symbol + ".svg")], check=True)
    with open(os.path.join(out, "Contents.json"), "w") as f:
        json.dump({"info": {"author": "xcode", "version": 1},
                   "symbols": [{"filename": symbol + ".svg", "idiom": "universal"}]}, f, indent=2)
        f.write("\n")


def write_drawable(name, path, box):
    side, _, tx, ty = frame(box, square=True)
    label = next(p for p in MASCOTS if p["name"] == name)["name"]
    with open(os.path.join(DRAWABLES, drawable_name(name) + ".xml"), "w") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                '<!-- Generated by scripts/voice_mascot_glyphs.py from the %s mascot: a one-colour\n'
                '     glyph for the Quick Settings tile. White so the system can tint it. -->\n'
                '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
                '    android:width="24dp"\n'
                '    android:height="24dp"\n'
                '    android:viewportWidth="%.2f"\n'
                '    android:viewportHeight="%.2f">\n'
                '    <group\n'
                '        android:translateX="%.2f"\n'
                '        android:translateY="%.2f"\n'
                '        android:scaleX="0.1"\n'
                '        android:scaleY="-0.1">\n'
                '        <path\n'
                '            android:fillColor="#FFFFFFFF"\n'
                '            android:pathData="%s" />\n'
                '    </group>\n'
                '</vector>\n' % (label, side, side, tx, ty, path))


def main():
    os.makedirs(SYMBOLS, exist_ok=True)
    with open(os.path.join(SYMBOLS, "Contents.json"), "w") as f:
        json.dump({"info": {"author": "xcode", "version": 1}}, f, indent=2)
        f.write("\n")
    with tempfile.TemporaryDirectory() as folder:
        for p in MASCOTS:
            mask = glyph_mask(p)
            box = mask.point(lambda v: 255 if v > 127 else 0).getbbox()
            path = trace(mask, p["speck"], folder, p["name"])
            write_symbol(folder, p["name"], path, box)
            write_drawable(p["name"], path, box)
            print("wrote", symbol_name(p["name"]), "and", drawable_name(p["name"]))


if __name__ == "__main__":
    main()