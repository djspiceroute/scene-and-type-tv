#!/usr/bin/env python3
"""Draws the app's icon and TV banner (a "layout glyph": the icon shows the screen's own layout).

  python3 tools/gen_icons.py [out dir]   -> ic_launcher.png (192), banner.png (640x360)
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "app", "src", "main", "assets", "fonts", "BarlowCondensed-Medium.ttf")
S = 4  # supersampling


def white(alpha):
    return (255, 255, 255, round(255 * alpha))


def bg(w, h):
    img = Image.new("RGBA", (w, h), (0x0B, 0x0E, 0x16, 255))
    ImageDraw.Draw(img).rectangle([0, 0, round(h * 8 / 120) - 1, h], fill=(0xFF, 0x5A, 0x5F, 255))
    return img


def glyph(size):
    """Three left-aligned bars: short thin, wide thick (three times as tall), medium thin."""
    g = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(g)
    width, thin = size * 0.56, size * 0.07
    gap = thin * 1.1
    total = thin * 5 + gap * 2
    x, y = (size - width) / 2 + size * 0.02, (size - total) / 2
    for frac, tall, alpha in ((0.5, 1, 0.45), (1.0, 3, 1.0), (0.65, 1, 0.45)):
        d.rounded_rectangle([x, y, x + width * frac, y + thin * tall], radius=thin * 0.45, fill=white(alpha))
        y += thin * tall + gap
    return g


def icon(bg, glyph, px=192):
    img = bg(px * S, px * S)
    img.alpha_composite(glyph(px * S))
    return img.resize((px, px), Image.LANCZOS).convert("RGB")


def banner(bg, glyph, name, w=640, h=360):
    img = bg(w * S, h * S)
    g = glyph(round(h * S * 0.78))
    img.alpha_composite(g, (round(w * S * 0.0), round(h * S * 0.11)))
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype(FONT, round(h * S * 0.19))
    box = d.textbbox((0, 0), name, font=f)
    d.text((w * S * 0.93 - box[2], (h * S - (box[3] + box[1])) / 2), name, font=f, fill=(255, 255, 255, 255))
    return img.resize((w, h), Image.LANCZOS).convert("RGB")


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "app", "src", "main", "res", "drawable-nodpi")
    os.makedirs(out, exist_ok=True)
    icon(bg, glyph).save(os.path.join(out, "ic_launcher.png"))
    banner(bg, glyph, "Scene & Type").save(os.path.join(out, "banner.png"))
