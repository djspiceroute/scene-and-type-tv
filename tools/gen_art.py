#!/usr/bin/env python3
"""Draws the bundled art: four 1920x1080 ridge wallpapers, and with `festivals` the 16 festival pictures.
The icon and banner come from tools/gen_icons.py.

Everything is drawn from code (no third-party images). Needs Pillow only.
Run from anywhere: python3 tools/gen_art.py
"""
import math
import os
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "app", "src", "main", "res")
OUT = os.path.join(RES, "drawable-nodpi")
FONT = os.path.join(RES, "font", "outfit.ttf")
W, H = 1920, 1080
MAX_BYTES = 300 * 1024


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def sky(stops):
    """Vertical gradient from (position, colour) stops, position 0 at the top."""
    col = Image.new("RGB", (1, H))
    px = col.load()
    for y in range(H):
        t = y / (H - 1)
        for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                px[0, y] = lerp(c0, c1, (t - p0) / (p1 - p0) if p1 > p0 else 0)
                break
    return col.resize((W, H), Image.BILINEAR)


def glow(img, cx, cy, radius, colour, strength):
    """Adds a soft round light (sun or moon haze) with screen blending."""
    size = int(radius * 2)
    g = Image.radial_gradient("L").resize((size, size), Image.BILINEAR)
    # Pillow's radial gradient only reaches its end value in the corners: at the middle of each edge it is still
    # about a third lit, which drew a faint box in the sky. Rescale so the light is fully out inside the square.
    g = ImageChops.invert(g).point(lambda v: int(255 * ((max(0, v - 84) / 171) ** 2.0) * strength))
    layer = Image.new("RGB", (W, H), (0, 0, 0))
    layer.paste(Image.merge("RGB", [g.point(lambda v, c=c: v * c // 255) for c in colour]),
                (int(cx - radius), int(cy - radius)))
    return ImageChops.screen(img, layer)


def ridge(rng, base, amp, rough):
    """One ridge line: a few sine waves plus midpoint-displaced detail, as a y value per x."""
    waves = [(rng.uniform(0.6, 1.4) * amp / (i + 1), rng.uniform(0.8, 1.6) * (i + 1) * 2 * math.pi / W,
              rng.uniform(0, 2 * math.pi)) for i in range(4)]
    n = 257
    pts = [0.0] * n
    step, scale = n - 1, amp * rough
    while step > 1:
        half = step // 2
        for i in range(half, n - 1, step):
            pts[i] = (pts[i - half] + pts[i + half]) / 2 + rng.uniform(-scale, scale)
        step, scale = half, scale * 0.55
    ys = []
    for x in range(W + 1):
        f = x / W * (n - 1)
        i = min(int(f), n - 2)
        detail = pts[i] + (pts[i + 1] - pts[i]) * (f - i)
        ys.append(base + detail + sum(a * math.sin(k * x + ph) for a, k, ph in waves))
    return ys


def ridges(img, rng, far, near, count=6, top=0.50, bottom=0.93):
    """Stacks ridges from far (hazy, close to the sky colour) to near (darkest), with mist between them."""
    for i in range(count):
        t = i / (count - 1)
        base = H * (top + (bottom - top) * t ** 0.9)
        ys = ridge(rng, base, 30 + 55 * t, 0.9)
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        d = ImageDraw.Draw(layer)
        d.polygon([(x, ys[x]) for x in range(0, W + 1, 2)] + [(W, H), (0, H)], fill=lerp(far, near, t ** 0.8) + (255,))
        # Mist: the ridge fades towards the sky colour lower down, where the next ridge will cover it.
        fade = Image.new("L", (1, H), 0)
        fp = fade.load()
        for y in range(H):
            fp[0, y] = int(max(0, min(1, (y - base) / 260)) * 90 * (1 - t))
        mist = Image.new("RGBA", (W, H), far + (0,))
        mist.putalpha(ImageChops.multiply(fade.resize((W, H)), layer.getchannel("A")))
        img.paste(layer, (0, 0), layer)
        img.paste(mist, (0, 0), mist)
    return img


def stars(img, rng, count, limit_y):
    d = ImageDraw.Draw(img)
    for _ in range(count):
        x, y = rng.randrange(W), int(rng.random() ** 1.6 * limit_y)
        v = rng.randrange(110, 235)
        fade = 1 - y / limit_y * 0.7
        c = tuple(int(ch * fade) for ch in (v, v, min(255, v + 15)))
        if rng.random() < 0.08:
            d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=c)
        else:
            d.point((x, y), fill=c)
    return img


def grain(img, amount):
    """A little noise so the sky gradient does not band on the panel."""
    noise = Image.effect_noise((W, H), 12).convert("RGB")
    return Image.blend(img, ImageChops.overlay(img, noise), amount)


def save(img, name):
    path = os.path.join(OUT, name)
    for quality in (88, 84, 80, 76, 72, 68):
        img.save(path, "JPEG", quality=quality, optimize=True, progressive=False, subsampling=0)
        if os.path.getsize(path) <= MAX_BYTES:
            break
    print(f"{name}: {os.path.getsize(path) // 1024} KB, quality {quality}")


def dawn():
    rng = random.Random(11)
    img = sky([(0, (22, 26, 52)), (0.30, (58, 48, 84)), (0.50, (150, 86, 92)), (0.62, (214, 138, 96)), (1, (120, 80, 80))])
    img = glow(img, W * 0.70, H * 0.60, 620, (255, 190, 130), 0.55)
    img = ridges(img, rng, far=(132, 92, 104), near=(14, 13, 26))
    return grain(img, 0.05)


def blue_hour():
    rng = random.Random(23)
    img = sky([(0, (8, 14, 38)), (0.35, (20, 40, 86)), (0.58, (58, 92, 142)), (0.68, (112, 132, 168)), (1, (50, 70, 110))])
    img = stars(img, rng, 220, int(H * 0.40))
    img = glow(img, W * 0.50, H * 0.66, 760, (150, 175, 220), 0.30)
    img = ridges(img, rng, far=(70, 98, 146), near=(6, 10, 24))
    return grain(img, 0.05)


def dusk():
    rng = random.Random(37)
    img = sky([(0, (20, 14, 40)), (0.28, (62, 30, 70)), (0.48, (140, 52, 74)), (0.60, (212, 100, 62)), (0.66, (236, 150, 80)), (1, (90, 50, 60))])
    img = glow(img, W * 0.30, H * 0.63, 560, (255, 170, 90), 0.60)
    img = ridges(img, rng, far=(128, 66, 84), near=(16, 9, 20))
    return grain(img, 0.05)


def moonlit():
    rng = random.Random(53)
    img = sky([(0, (3, 6, 16)), (0.40, (8, 16, 34)), (0.62, (20, 34, 58)), (1, (12, 22, 40))])
    img = stars(img, rng, 520, int(H * 0.56))
    mx, my = W * 0.76, H * 0.24
    img = glow(img, mx, my, 420, (150, 170, 210), 0.35)
    d = ImageDraw.Draw(img)
    d.ellipse([mx - 34, my - 34, mx + 34, my + 34], fill=(232, 236, 244))
    img = ridges(img, rng, far=(30, 46, 74), near=(2, 4, 10))
    return grain(img, 0.04)


# ------------------------------------------------------------------------------------------- festival looks

def lights(img, rng, points, colour, size, blur):
    """Small warm lights with a soft halo: lamps, sparks, fireworks. points is a list of (x, y)."""
    layer = Image.new("RGB", (W, H), (0, 0, 0))
    d = ImageDraw.Draw(layer)
    for x, y in points:
        r = size * rng.uniform(0.7, 1.3)
        d.ellipse([x - r * 2.2, y - r * 2.2, x + r * 2.2, y + r * 2.2], fill=tuple(c // 2 for c in colour))
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    img = ImageChops.screen(img, layer)
    d = ImageDraw.Draw(img)
    for x, y in points:
        r = size * 0.5
        d.ellipse([x - r, y - r, x + r, y + r], fill=tuple(min(255, c + 60) for c in colour))
    return img


def burst(rng, cx, cy, radius, rays=18, per=7):
    pts = []
    for i in range(rays):
        a = 2 * math.pi * i / rays + rng.uniform(-0.08, 0.08)
        for j in range(2, per + 1):
            r = radius * j / per
            pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r + (r / radius) ** 2 * radius * 0.12))
    return pts


def scatter(rng, count, x0, x1, y0, y1):
    return [(rng.uniform(x0, x1) * W, rng.uniform(y0, y1) * H) for _ in range(count)]


def kites(img, rng, count):
    d = ImageDraw.Draw(img)
    colours = [(226, 74, 60), (246, 190, 60), (60, 150, 200), (120, 190, 90), (220, 110, 170)]
    for i in range(count):
        # Kept to the left two thirds: the clock sits top right.
        x, y, s = rng.uniform(0.08, 0.62) * W, rng.uniform(0.10, 0.42) * H, rng.uniform(14, 30)
        d.polygon([(x, y - s), (x + s * 0.75, y), (x, y + s * 1.15), (x - s * 0.75, y)], fill=colours[i % len(colours)])
        d.line([(x, y + s * 1.15), (x - s * 0.6, y + s * 2.4), (x + s * 0.2, y + s * 3.4)], fill=(60, 50, 60), width=2)
    return img


def crescent(img, cx, cy, r, colour, sky_colour):
    d = ImageDraw.Draw(img)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=colour)
    o = r * 0.42
    d.ellipse([cx - r + o, cy - r - o * 0.35, cx + r + o, cy + r - o * 0.35], fill=sky_colour)
    return img


def new_year():
    rng = random.Random(101)
    img = sky([(0, (4, 6, 20)), (0.45, (12, 16, 44)), (0.66, (34, 30, 66)), (1, (16, 16, 36))])
    img = stars(img, rng, 300, int(H * 0.5))
    for cx, cy, r, col in [(0.22, 0.26, 150, (255, 200, 110)), (0.44, 0.18, 110, (255, 150, 170)), (0.58, 0.34, 130, (150, 200, 255))]:
        img = lights(img, rng, burst(rng, cx * W, cy * H, r), col, 2.6, 5)
    return grain(ridges(img, rng, far=(44, 40, 80), near=(4, 4, 12)), 0.04)


def lohri():
    rng = random.Random(103)
    img = sky([(0, (10, 8, 22)), (0.45, (40, 20, 34)), (0.66, (120, 52, 30)), (1, (50, 24, 24))])
    img = stars(img, rng, 160, int(H * 0.4))
    img = glow(img, W * 0.40, H * 0.70, 640, (255, 150, 60), 0.70)
    img = ridges(img, rng, far=(110, 56, 44), near=(14, 7, 10))
    img = lights(img, rng, scatter(rng, 70, 0.28, 0.52, 0.30, 0.66), (255, 170, 70), 2.0, 4)
    return grain(img, 0.05)


def sankranti():
    rng = random.Random(107)
    img = sky([(0, (30, 60, 110)), (0.40, (86, 130, 176)), (0.60, (226, 170, 110)), (0.68, (244, 200, 130)), (1, (120, 110, 110))])
    img = glow(img, W * 0.34, H * 0.62, 560, (255, 220, 150), 0.55)
    img = kites(img, rng, 9)
    return grain(ridges(img, rng, far=(130, 130, 140), near=(18, 22, 30)), 0.05)


def tricolour(seed, sun_x):
    rng = random.Random(seed)
    img = sky([(0, (120, 60, 20)), (0.30, (214, 120, 40)), (0.52, (238, 190, 130)), (0.66, (236, 232, 220)), (1, (150, 170, 150))])
    img = glow(img, W * sun_x, H * 0.60, 520, (255, 240, 210), 0.45)
    return grain(ridges(img, rng, far=(120, 160, 120), near=(6, 26, 14)), 0.05)


def holi():
    rng = random.Random(113)
    img = sky([(0, (28, 20, 52)), (0.40, (70, 44, 96)), (0.62, (170, 96, 130)), (1, (90, 60, 90))])
    for cx, cy, r, col in [(0.16, 0.36, 360, (255, 70, 150)), (0.36, 0.22, 320, (255, 200, 40)), (0.52, 0.42, 340, (60, 190, 230)),
                           (0.30, 0.56, 300, (110, 220, 90)), (0.66, 0.60, 300, (255, 120, 50))]:
        img = glow(img, cx * W, cy * H, r, col, 0.50)
    return grain(ridges(img, rng, far=(130, 80, 130), near=(14, 8, 24)), 0.05)


def eid():
    rng = random.Random(127)
    top = (4, 22, 30)
    img = sky([(0, top), (0.45, (8, 46, 56)), (0.66, (30, 84, 88)), (1, (12, 40, 46))])
    img = stars(img, rng, 380, int(H * 0.52))
    img = glow(img, W * 0.30, H * 0.24, 360, (190, 220, 200), 0.30)
    img = crescent(img, W * 0.30, H * 0.24, 46, (240, 240, 220), (7, 36, 44))
    return grain(ridges(img, rng, far=(34, 80, 84), near=(2, 10, 12)), 0.04)


def ugadi():
    rng = random.Random(131)
    img = sky([(0, (20, 50, 44)), (0.36, (60, 110, 80)), (0.56, (200, 190, 90)), (0.66, (246, 214, 110)), (1, (110, 130, 80))])
    img = glow(img, W * 0.36, H * 0.62, 560, (255, 230, 130), 0.55)
    return grain(ridges(img, rng, far=(110, 150, 90), near=(8, 26, 12)), 0.05)


def rakhi():
    rng = random.Random(137)
    img = sky([(0, (40, 18, 44)), (0.34, (110, 40, 80)), (0.54, (214, 100, 110)), (0.66, (246, 180, 120)), (1, (120, 70, 80))])
    img = glow(img, W * 0.32, H * 0.62, 540, (255, 200, 130), 0.55)
    return grain(ridges(img, rng, far=(160, 90, 110), near=(22, 8, 22)), 0.05)


def janmashtami():
    rng = random.Random(139)
    img = sky([(0, (4, 8, 34)), (0.42, (10, 28, 80)), (0.64, (20, 70, 120)), (1, (10, 34, 70))])
    img = stars(img, rng, 460, int(H * 0.54))
    mx, my = W * 0.28, H * 0.22
    img = glow(img, mx, my, 440, (160, 190, 240), 0.40)
    ImageDraw.Draw(img).ellipse([mx - 38, my - 38, mx + 38, my + 38], fill=(236, 240, 250))
    return grain(ridges(img, rng, far=(26, 74, 120), near=(2, 6, 20)), 0.04)


def ganesh():
    rng = random.Random(149)
    img = sky([(0, (60, 14, 20)), (0.34, (150, 40, 30)), (0.54, (226, 110, 40)), (0.66, (250, 180, 70)), (1, (130, 60, 40))])
    img = glow(img, W * 0.36, H * 0.62, 580, (255, 210, 110), 0.60)
    return grain(ridges(img, rng, far=(170, 80, 50), near=(26, 8, 10)), 0.05)


def dussehra():
    rng = random.Random(151)
    img = sky([(0, (24, 10, 20)), (0.34, (90, 24, 26)), (0.54, (200, 70, 30)), (0.66, (246, 140, 50)), (1, (100, 40, 30))])
    img = glow(img, W * 0.30, H * 0.64, 600, (255, 160, 70), 0.65)
    img = ridges(img, rng, far=(140, 60, 44), near=(16, 6, 8))
    img = lights(img, rng, scatter(rng, 50, 0.18, 0.44, 0.30, 0.62), (255, 180, 80), 1.8, 4)
    return grain(img, 0.05)


def diwali():
    rng = random.Random(157)
    img = sky([(0, (10, 6, 30)), (0.42, (34, 16, 66)), (0.64, (84, 36, 90)), (1, (30, 16, 50))])
    img = stars(img, rng, 320, int(H * 0.5))
    img = lights(img, rng, burst(rng, 0.20 * W, 0.24 * H, 120), (255, 200, 110), 2.4, 5)
    img = lights(img, rng, burst(rng, 0.46 * W, 0.16 * H, 90), (255, 140, 190), 2.2, 5)
    img = ridges(img, rng, far=(80, 44, 100), near=(8, 4, 18))
    # Rows of lamps along the hills.
    img = lights(img, rng, scatter(rng, 140, 0.02, 0.98, 0.62, 0.96), (255, 176, 70), 3.0, 7)
    return grain(img, 0.04)


def gurpurab():
    rng = random.Random(163)
    img = sky([(0, (4, 10, 34)), (0.42, (12, 30, 76)), (0.62, (60, 70, 110)), (0.68, (150, 120, 90)), (1, (20, 30, 60))])
    img = stars(img, rng, 360, int(H * 0.5))
    img = glow(img, W * 0.40, H * 0.68, 640, (255, 200, 110), 0.50)
    img = ridges(img, rng, far=(50, 66, 110), near=(4, 6, 18))
    img = lights(img, rng, scatter(rng, 90, 0.02, 0.98, 0.66, 0.96), (255, 190, 90), 2.8, 7)
    return grain(img, 0.04)


def rajyotsava():
    rng = random.Random(167)
    img = sky([(0, (120, 80, 10)), (0.34, (214, 160, 20)), (0.56, (250, 210, 60)), (0.66, (252, 226, 120)), (1, (150, 60, 40))])
    img = glow(img, W * 0.34, H * 0.60, 560, (255, 240, 170), 0.50)
    return grain(ridges(img, rng, far=(200, 70, 50), near=(40, 6, 8)), 0.05)


def christmas():
    rng = random.Random(173)
    img = sky([(0, (4, 14, 22)), (0.42, (10, 36, 44)), (0.64, (40, 80, 84)), (1, (20, 44, 48))])
    img = stars(img, rng, 420, int(H * 0.54))
    sx, sy = W * 0.30, H * 0.20
    img = glow(img, sx, sy, 300, (255, 236, 190), 0.55)
    img = lights(img, rng, [(sx, sy)], (255, 240, 200), 5, 6)
    img = ridges(img, rng, far=(150, 176, 186), near=(6, 26, 22))
    d = ImageDraw.Draw(img)
    for _ in range(420):
        x, y, r = rng.randrange(W), rng.randrange(H), rng.choice([1, 1, 1, 2, 2, 3])
        v = rng.randrange(170, 245)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(v, v, v))
    return grain(img, 0.04)


FESTIVALS = {
    "new_year": new_year, "lohri": lohri, "sankranti": sankranti, "republic": lambda: tricolour(109, 0.34),
    "holi": holi, "eid": eid, "ugadi": ugadi, "independence": lambda: tricolour(211, 0.42), "rakhi": rakhi,
    "janmashtami": janmashtami, "ganesh": ganesh, "dussehra": dussehra, "diwali": diwali, "gurpurab": gurpurab,
    "rajyotsava": rajyotsava, "christmas": christmas,
}


def font(size, weight):
    f = ImageFont.truetype(FONT, size)
    f.set_variation_by_axes([weight])
    return f


if __name__ == "__main__":
    import sys
    os.makedirs(OUT, exist_ok=True)
    if "festivals" in sys.argv:
        MAX_BYTES = 90 * 1024
        for key, draw in FESTIVALS.items():
            save(draw(), f"fest_{key}.jpg")
        sys.exit(0)
    save(dawn(), "wall_dawn.jpg")
    save(blue_hour(), "wall_blue_hour.jpg")
    save(dusk(), "wall_dusk.jpg")
    save(moonlit(), "wall_moonlit.jpg")
