#!/usr/bin/env python3
"""Draw Justream's brand images from the app's own sources.

The play mark is taken from res/drawable/launcher_fg.xml, the gradient from
launcher_bg.xml and the type from res/font (Inter). Run from the repository root:

    python3 tools/brand/make_brand.py

Writes docs/brand/feature-graphic-1024x500.png, docs/brand/icon-512.png and
app/src/main/res/mipmap-xhdpi/tv_banner.png (the Android TV launcher banner).
Needs Pillow.
"""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
ANDROID = "{http://schemas.android.com/apk/res/android}"
SS = 4  # supersampling for smooth edges

NAME = "Justream"
TAGLINE = ["Your videos, without the noise.", "No ads. No account needed."]


def hex_rgb(value):
    value = value.lstrip("#")[-6:]
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))


def gradient_colours():
    xml = (RES / "drawable/launcher_bg.xml").read_text()
    start = re.search(r'startColor="(#[0-9A-Fa-f]+)"', xml).group(1)
    end = re.search(r'endColor="(#[0-9A-Fa-f]+)"', xml).group(1)
    return hex_rgb(start), hex_rgb(end)


def mark_paths():
    """(alpha, [points]) per path of the launcher mark, in its 108x108 viewport."""
    tree = ET.parse(RES / "drawable/launcher_fg.xml")
    out = []
    for path in tree.getroot().iter("path"):
        alpha = float(path.get(ANDROID + "fillAlpha", "1"))
        out.append((alpha, flatten(path.get(ANDROID + "pathData"))))
    return out


def flatten(data):
    """Absolute M/L/Q/Z path data to a polygon (quadratic curves sampled)."""
    tokens = re.findall(r"[MLQZ]|-?\d+(?:\.\d+)?", data)
    pts, i, cmd, cur = [], 0, None, (0.0, 0.0)
    while i < len(tokens):
        if tokens[i] in "MLQZ":
            cmd = tokens[i]
            i += 1
            if cmd == "Z":
                continue
        nums = lambda n: [float(t) for t in tokens[i:i + n]]
        if cmd in "ML":
            cur = tuple(nums(2))
            pts.append(cur)
            i += 2
        elif cmd == "Q":
            cx, cy, x, y = nums(4)
            for s in range(1, 13):
                t = s / 12
                pts.append(((1 - t) ** 2 * cur[0] + 2 * (1 - t) * t * cx + t * t * x,
                            (1 - t) ** 2 * cur[1] + 2 * (1 - t) * t * cy + t * t * y))
            cur = (x, y)
            i += 4
    return pts


def gradient(size, start, end):
    w, h = size
    img = Image.new("RGB", size)
    px = img.load()
    span = w + h
    for y in range(h):
        for x in range(w):
            t = (x + y) / span
            px[x, y] = tuple(round(a + (b - a) * t) for a, b in zip(start, end))
    return img


def draw_mark(img, box, colour):
    """Draw the launcher mark into box (x, y, size) on an RGBA image."""
    x0, y0, size = box
    layer = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    scale = size * SS / 108
    for alpha, pts in mark_paths():
        d.polygon([(px * scale, py * scale) for px, py in pts],
                  fill=colour + (round(255 * alpha),))
    img.alpha_composite(layer.resize((size, size), Image.LANCZOS), (x0, y0))


def icon(size, start, end):
    """The launcher icon: gradient rounded square with the white mark."""
    big = size * SS
    bg = gradient((big, big), start, end).convert("RGBA")
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, big - 1, big - 1), radius=round(big * 0.22), fill=255)
    bg.putalpha(mask)
    img = bg.resize((size, size), Image.LANCZOS)
    draw_mark(img, (0, 0, size), (255, 255, 255))
    return img


def font(weight, px):
    return ImageFont.truetype(str(RES / f"font/inter_{weight}.ttf"), px)


def white_tile(size, colour):
    """A white rounded tile with the mark in the brand colour."""
    big = size * SS
    tile = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    ImageDraw.Draw(tile).rounded_rectangle((0, 0, big - 1, big - 1), radius=round(big * 0.22),
                                           fill=(255, 255, 255, 255))
    tile = tile.resize((size, size), Image.LANCZOS)
    draw_mark(tile, (0, 0, size), colour)
    return tile


def feature_graphic(start, end):
    w, h = 1024, 500
    img = gradient((w, h), start, end).convert("RGBA")
    plate = 240
    px, py = 120, (h - plate) // 2
    # a soft shadow straight below the tile
    shadow = Image.new("RGBA", (w * SS // 4, h * SS // 4), (0, 0, 0, 0))
    q = SS // 4 or 1
    ImageDraw.Draw(shadow).rounded_rectangle(
        (px * q, (py + 12) * q, (px + plate) * q, (py + plate + 12) * q), radius=53 * q,
        fill=(110, 10, 40, 70))
    from PIL import ImageFilter
    img.alpha_composite(shadow.resize((w, h)).filter(ImageFilter.GaussianBlur(14)))
    img.alpha_composite(white_tile(plate, end), (px, py))
    d = ImageDraw.Draw(img)
    tx = px + plate + 64
    d.text((tx, 150), NAME, font=font("bold", 92), fill=(255, 255, 255))
    for n, line in enumerate(TAGLINE):
        d.text((tx + 4, 278 + n * 48), line, font=font("regular", 34), fill=(255, 255, 255, 235))
    return img.convert("RGB")


def tv_banner(start, end):
    w, h = 320, 180
    img = gradient((w, h), start, end).convert("RGBA")
    tile, gap = 72, 16
    name = font("bold", 40)
    tw = ImageDraw.Draw(img).textlength(NAME, font=name)
    x0 = round((w - (tile + gap + tw)) / 2)
    img.alpha_composite(white_tile(tile, end), (x0, (h - tile) // 2))
    d = ImageDraw.Draw(img)
    asc, desc = name.getmetrics()
    d.text((x0 + tile + gap, (h - (asc + desc)) // 2 + 2), NAME, font=name, fill=(255, 255, 255))
    return img.convert("RGB")


def main():
    start, end = gradient_colours()
    brand = ROOT / "docs/brand"
    brand.mkdir(parents=True, exist_ok=True)
    feature_graphic(start, end).save(brand / "feature-graphic-1024x500.png", optimize=True)
    icon(512, start, end).save(brand / "icon-512.png", optimize=True)
    tv_banner(start, end).save(RES / "mipmap-xhdpi/tv_banner.png", optimize=True)
    print("wrote docs/brand/feature-graphic-1024x500.png, docs/brand/icon-512.png,",
          "app/src/main/res/mipmap-xhdpi/tv_banner.png")


if __name__ == "__main__":
    main()
