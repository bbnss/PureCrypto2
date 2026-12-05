#!/usr/bin/env python3
"""Store screenshots: each raw 1080x1920 capture under a short caption, on the icon's background.

Run from the repository root:
    python3 -I tools/make_store_screenshots.py RAW_DIR OUT_DIR

RAW_DIR/<locale>/ holds 1_market.png, 2_detail.png, 3_portfolio.png, 4_alerts.png, 5_sources.png and
6_widgets.png, captured from a release build at 1080x1920 (adb shell wm size 1080x1920).
Writes OUT_DIR/<locale>/images/phoneScreenshots/1.png … 6.png, in the fastlane layout.
Needs Pillow and numpy (developer machine only), Montserrat and Noto Sans CJK.
"""
import importlib.util
import os
import re
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.dont_write_bytecode = True  # no __pycache__ in tools/
_spec = importlib.util.spec_from_file_location("store_graphics", os.path.join(HERE, "make_store_graphics.py"))
graphics = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(graphics)

LATIN_FONT = "/usr/share/fonts/julietaula-montserrat-fonts/Montserrat-SemiBold.otf"
CJK_FONT = "/usr/share/fonts/google-noto-sans-cjk-vf-fonts/NotoSansCJK-VF.ttc"
CJK_SC_INDEX = 2  # Noto Sans CJK SC in the collection; checked by name below.

W, H = 1080, 1920
SHOT_WIDTH = 860
SHOT_TOP = 340
CORNER = 46
CAPTION_BOX = (60, 70, W - 60, SHOT_TOP - 40)

# Store order. Raw file name, then the caption per locale.
SCREENS = ["1_market", "2_detail", "3_portfolio", "6_widgets", "4_alerts", "5_sources"]
CAPTIONS = {
    "en-US": [
        "Prices from four sources, cross-checked",
        "Charts from 24 hours to 1 year",
        "Your portfolio stays on your phone",
        "Widgets for your home screen",
        "Price alerts, even with the app closed",
        "If a source fails, Specula switches to the next",
    ],
    "it-IT": [
        "Prezzi da quattro fonti, verificati tra loro",
        "Grafici da 24 ore a 1 anno",
        "Il tuo portfolio resta sul telefono",
        "Widget per la schermata Home",
        "Avvisi di prezzo, anche ad app chiusa",
        "Se una fonte si ferma, Specula passa alla successiva",
    ],
    "es-ES": [
        "Precios de cuatro fuentes, contrastados",
        "Gráficos de 24 horas a 1 año",
        "Tu cartera se queda en tu teléfono",
        "Widgets para la pantalla de inicio",
        "Alertas de precio, incluso con la app cerrada",
        "Si una fuente falla, Specula pasa a la siguiente",
    ],
    "fr-FR": [
        "Des cours de quatre sources, recoupés",
        "Graphiques de 24 heures à 1 an",
        "Votre portefeuille reste sur votre téléphone",
        "Des widgets pour l’écran d’accueil",
        "Alertes de prix, même appli fermée",
        "Si une source tombe, Specula passe à la suivante",
    ],
    "ru-RU": [
        "Цены из четырёх источников с перекрёстной проверкой",
        "Графики от 24 часов до 1 года",
        "Портфель хранится только на телефоне",
        "Виджеты для главного экрана",
        "Оповещения о ценах, даже когда приложение закрыто",
        "Источник не отвечает? Specula переключится на другой",
    ],
    "zh-CN": [
        "四个数据源，价格相互核对",
        "从 24 小时到 1 年的图表",
        "投资组合只保存在你的手机上",
        "主屏幕小部件",
        "价格提醒，应用关闭也能收到",
        "数据源出错时，Specula 自动切换",
    ],
}


def font(locale, size):
    if locale.startswith("zh"):
        f = ImageFont.truetype(CJK_FONT, size, index=CJK_SC_INDEX)
        assert "SC" in f.getname()[0], f.getname()
        f.set_variation_by_name("Bold")
        return f
    return ImageFont.truetype(LATIN_FONT, size)


def cjk_tokens(text):
    """Chinese breaks between characters, but never inside a Latin word or number."""
    return re.findall(r"[A-Za-z0-9]+|.", text)


def wrap(text, f, width, cjk):
    """Greedy wrap by words, or by characters for Chinese."""
    tokens = cjk_tokens(text) if cjk else text.split(" ")
    sep = "" if cjk else " "
    lines, line = [], ""
    for t in tokens:
        candidate = t if not line else line + sep + t
        if f.getlength(candidate) <= width or not line:
            line = candidate
        else:
            lines.append(line)
            line = t.lstrip() if cjk else t
    lines.append(line)
    return lines


def balanced(text, f, width, cjk):
    """Two lines of similar length, rather than a long first line and one word on the second."""
    tokens = cjk_tokens(text) if cjk else text.split(" ")
    sep = "" if cjk else " "
    best = None
    for i in range(1, len(tokens)):
        a, b = sep.join(tokens[:i]).strip(), sep.join(tokens[i:]).strip()
        if cjk and b[:1] in "，。、？！：；":
            continue
        widest = max(f.getlength(a), f.getlength(b))
        if widest <= width and (best is None or widest < best[0]):
            best = (widest, [a, b])
    return best[1] if best else None


def caption_layout(locale, text):
    """Largest size from 70px down that fits in two lines, balanced when it takes two."""
    x0, y0, x1, y1 = CAPTION_BOX
    cjk = locale.startswith("zh")
    for size in range(70, 40, -2):
        f = font(locale, size)
        lines = wrap(text, f, x1 - x0, cjk)
        if len(lines) == 1:
            return f, lines, size
        if len(lines) == 2:
            return f, balanced(text, f, x1 - x0, cjk) or lines, size
    return f, lines, size


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, img.width - 1, img.height - 1), radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def compose(raw_path, locale, text, gold):
    canvas = graphics.gradient(W, H).convert("RGBA")

    shot = Image.open(raw_path).convert("RGB")
    assert shot.size == (W, H), f"{raw_path}: {shot.size}, expected {W}x{H}"
    sh = round(H * SHOT_WIDTH / W)
    shot = rounded(shot.resize((SHOT_WIDTH, sh), Image.LANCZOS), CORNER)
    x = (W - SHOT_WIDTH) // 2

    # Soft shadow, then a thin light rim so light screens don't melt into the glow.
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle((x, SHOT_TOP + 14, x + SHOT_WIDTH, SHOT_TOP + sh + 14), CORNER, fill=(0, 0, 0, 150))
    canvas = Image.alpha_composite(canvas, shadow.filter(ImageFilter.GaussianBlur(24)))
    canvas.alpha_composite(shot, (x, SHOT_TOP))
    ImageDraw.Draw(canvas).rounded_rectangle((x, SHOT_TOP, x + SHOT_WIDTH - 1, SHOT_TOP + sh - 1), CORNER, outline=(255, 255, 255, 40), width=2)

    f, lines, size = caption_layout(locale, text)
    draw = ImageDraw.Draw(canvas)
    line_h = round(size * 1.28)
    x0, y0, x1, y1 = CAPTION_BOX
    top = y0 + ((y1 - y0) - line_h * len(lines)) // 2
    for i, line in enumerate(lines):
        draw.text((W // 2, top + i * line_h + line_h // 2), line, font=f, fill=gold + (255,), anchor="mm")
    return canvas.convert("RGB")


def main(raw_dir, out_dir):
    gold = graphics.gold_of(Image.open(graphics.SYMBOL).convert("RGBA"))
    for locale, captions in CAPTIONS.items():
        target = os.path.join(out_dir, locale, "images", "phoneScreenshots")
        os.makedirs(target, exist_ok=True)
        for n, (screen, text) in enumerate(zip(SCREENS, captions), start=1):
            raw = os.path.join(raw_dir, locale, screen + ".png")
            compose(raw, locale, text, gold).save(os.path.join(target, f"{n}.png"), optimize=True)
        print("written", target)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
