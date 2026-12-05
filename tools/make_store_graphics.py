#!/usr/bin/env python3
"""Store graphics from art/specula_symbol.png: 512x512 icon and 1024x500 feature graphic.

Run from the repository root:  python3 -I tools/make_store_graphics.py
Needs Pillow and numpy (developer machine only). Uses the Montserrat font (OFL) if installed.
Writes into fastlane/metadata/android/en-US/images/.
"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SYMBOL = os.path.join(ROOT, "art", "specula_symbol.png")
PLAY_ICON = os.path.join(ROOT, "app", "src", "main", "ic_launcher-playstore.png")
OUT = os.path.join(ROOT, "fastlane", "metadata", "android", "en-US", "images")
FONT = "/usr/share/fonts/julietaula-montserrat-fonts/Montserrat-SemiBold.otf"

# Same background as the launcher icon (tools/make_icon.py).
GRADIENT = [(0.0, (0x3B, 0x44, 0x4D)), (0.5, (0x13, 0x1B, 0x24)), (1.0, (0x07, 0x0B, 0x12))]
EMERALD = (0x2E, 0xC4, 0x8A)


def gradient(w, h):
    yy, xx = np.mgrid[0:h, 0:w]
    t = (xx / w * 0.65 + yy / h * 0.35)
    out = np.zeros((h, w, 3))
    for (t0, c0), (t1, c1) in zip(GRADIENT, GRADIENT[1:]):
        m = (t >= t0) & (t <= t1)
        f = ((t - t0) / (t1 - t0))[m][:, None]
        out[m] = np.array(c0) * (1 - f) + np.array(c1) * f
    return Image.fromarray(out.astype(np.uint8), "RGB")


def gold_of(symbol):
    a = np.asarray(symbol).astype(float)
    mask = (a[..., 3] > 200) & (a[..., 0] > a[..., 2] + 40)
    return tuple(int(v) for v in a[mask][:, :3].mean(axis=0))


def feature_graphic():
    w, h = 1024, 500
    img = gradient(w, h).convert("RGBA")
    symbol = Image.open(SYMBOL).convert("RGBA")
    gold = gold_of(symbol)

    # A rising line under the name, softly glowing and fading in from the left: prices, without numbers.
    rnd = np.random.default_rng(7)
    x0 = 360
    xs = np.linspace(x0, w + 10, 60)
    base = np.linspace(470, 215, xs.size)
    ys = base + np.cumsum(rnd.normal(0, 9, xs.size)) * 0.5 + 14 * np.sin(xs / 55)
    pts = list(zip(xs, ys))
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(layer).polygon(pts + [(w + 10, h), (x0, h)], fill=EMERALD + (30,))
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(glow).line(pts, fill=EMERALD + (150,), width=10, joint="curve")
    layer = Image.alpha_composite(layer, glow.filter(ImageFilter.GaussianBlur(8)))
    ImageDraw.Draw(layer).line(pts, fill=EMERALD + (255,), width=4, joint="curve")
    fade = np.clip((np.arange(w) - x0) / 220.0, 0, 1)
    fade = fade * fade * (3 - 2 * fade)
    alpha = np.asarray(layer)[..., 3] * fade[None, :]
    layer.putalpha(Image.fromarray(alpha.astype(np.uint8)))
    img = Image.alpha_composite(img, layer)

    # Symbol on the left, name beside it.
    sh = 330
    sw = round(symbol.width * sh / symbol.height)
    img.alpha_composite(symbol.resize((sw, sh), Image.LANCZOS), (70, (h - sh) // 2))
    draw = ImageDraw.Draw(img)
    font = ImageFont.truetype(FONT, 104)
    draw.text((70 + sw + 36, h // 2 - 40), "Specula", font=font, fill=gold + (255,), anchor="lm")
    return img.convert("RGB")


def main():
    os.makedirs(OUT, exist_ok=True)
    feature_graphic().save(os.path.join(OUT, "featureGraphic.png"))
    # Play asks for a 32-bit PNG icon.
    Image.open(PLAY_ICON).convert("RGBA").save(os.path.join(OUT, "icon.png"))
    print("written to", OUT)


if __name__ == "__main__":
    main()
