"""Draws AncientsMod's wheel_art.png: the faint picture MiningTreeScreen puts behind each Map 6 mining tree wheel
(owner 2026-12-18, style C "soft glow"). One 128x128 cell per art name, in ART order, 7 per row; the wheel's
radius is a third of the cell. The server sends the names (PrisonsCore mining-tree-map6-wheels.txt, WheelArtTest):
append a name here and in MiningTreeScreen.ART, never reorder.
Run: python tools/draw_mining_wheel_art.py
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter

ART = ["energy", "powerball", "shatter", "ore", "capacity", "tax", "xp", "speed", "proc", "jewel", "shard",
       "meteorite", "key", "chart"]
CELL, PER_ROW = 128, 7
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "ancientsmod",
                   "textures", "gui", "mining", "wheel_art.png")


def to_px(p, size, scale):
    return (size / 2 + p[0] * scale, size / 2 + p[1] * scale)


COLOUR = {"energy": (240, 128, 112), "powerball": (255, 110, 70), "shatter": (255, 216, 74), "ore": (235, 195, 107),
          "capacity": (220, 120, 110), "tax": (200, 120, 100), "xp": (119, 170, 255), "speed": (238, 238, 204),
          "proc": (142, 221, 153), "jewel": (202, 136, 238), "shard": (119, 221, 221), "meteorite": (255, 159, 67),
          "key": (224, 160, 64), "chart": (216, 192, 138)}


def circ(cx, cy, r, n=24, a0=0.0):
    return [(cx + r * math.cos(a0 + 2 * math.pi * i / n), cy + r * math.sin(a0 + 2 * math.pi * i / n)) for i in range(n)]


def arc(cx, cy, r, a0, a1, n=10):
    return [(cx + r * math.cos(a0 + (a1 - a0) * i / n), cy + r * math.sin(a0 + (a1 - a0) * i / n)) for i in range(n + 1)]


def burst(n, r0, r1, rot=0.0):
    return [(math.cos(rot + math.pi * i / n) * (r1 if i % 2 == 0 else r0),
             math.sin(rot + math.pi * i / n) * (r1 if i % 2 == 0 else r0)) for i in range(2 * n)]


SYMBOLS = {
    "energy": [("poly", [(0.18, -1.0), (-0.55, 0.12), (-0.05, 0.12), (-0.28, 1.0), (0.58, -0.18), (0.06, -0.18), (0.36, -1.0)])],
    "powerball": [("poly", circ(0, 0, 0.5, 16)), ("line", arc(0, 0, 0.85, math.radians(200), math.radians(340), 8)),
                  ("poly", circ(0.62, -0.62, 0.14, 8)), ("poly", circ(-0.78, 0.38, 0.12, 8)), ("poly", circ(0.55, 0.72, 0.1, 8))],
    "shatter": [("poly", burst(7, 0.42, 1.0, -math.pi / 2)), ("line", [(0, 0), (0.15, -0.3)]), ("line", [(0, 0), (-0.3, 0.12)])],
    "ore": [("poly", [(-0.75, -0.15), (-0.35, -0.72), (0.38, -0.78), (0.86, -0.12), (0.62, 0.6), (-0.08, 0.82), (-0.78, 0.42)]),
            ("line", [(-0.35, -0.72), (-0.05, -0.1), (0.38, -0.78)]), ("line", [(-0.05, -0.1), (0.62, 0.6)]),
            ("line", [(-0.05, -0.1), (-0.78, 0.42)])],
    "capacity": [("poly", [(-0.18, -0.95), (0.18, -0.95), (0.18, -0.45), (0.62, -0.1), (0.62, 0.85), (-0.62, 0.85), (-0.62, -0.1), (-0.18, -0.45)]),
                 ("line", [(-0.62, 0.25), (0.62, 0.25)])],
    "tax": [("line", [(0, -0.85), (0, 0.8)]), ("line", [(-0.75, -0.55), (0.75, -0.55)]), ("line", [(-0.4, 0.8), (0.4, 0.8)]),
            ("line", [(-0.75, -0.55), (-0.98, 0.05), (-0.52, 0.05), (-0.75, -0.55)]),
            ("line", [(0.75, -0.55), (0.52, 0.05), (0.98, 0.05), (0.75, -0.55)])],
    "xp": [("poly", [(-0.92, -0.55), (-0.04, -0.4), (-0.04, 0.72), (-0.92, 0.58)]),
           ("poly", [(0.92, -0.55), (0.04, -0.4), (0.04, 0.72), (0.92, 0.58)]),
           ("line", [(-0.75, -0.2), (-0.2, -0.1)]), ("line", [(0.75, -0.2), (0.2, -0.1)]),
           ("line", [(-0.75, 0.15), (-0.2, 0.25)]), ("line", [(0.75, 0.15), (0.2, 0.25)])],
    # A pickaxe swung up to the right, three speed lines behind it.
    "speed": [("line", [(-0.62, 0.78), (0.42, -0.26)]),
              ("poly", [(-0.25, -0.62), (0.2, -0.78), (0.62, -0.62), (0.9, -0.3), (1.0, 0.1), (0.82, -0.12),
                        (0.55, -0.38), (0.2, -0.52), (-0.05, -0.55)]),
              ("line", [(-0.95, 0.2), (-0.55, -0.2)]), ("line", [(-0.98, 0.55), (-0.72, 0.29)]), ("line", [(-0.55, 0.98), (-0.25, 0.68)])],
    "proc": [("poly", circ(-0.36, -0.36, 0.34, 12)), ("poly", circ(0.36, -0.36, 0.34, 12)),
             ("poly", circ(-0.36, 0.36, 0.34, 12)), ("poly", circ(0.36, 0.36, 0.34, 12)), ("line", [(0.3, 0.3), (0.85, 0.98)])],
    "jewel": [("poly", [(-0.55, -0.6), (0.55, -0.6), (0.95, -0.15), (0, 0.95), (-0.95, -0.15)]),
              ("line", [(-0.95, -0.15), (0.95, -0.15)]), ("line", [(-0.55, -0.6), (-0.25, -0.15), (0, 0.95), (0.25, -0.15), (0.55, -0.6)])],
    "shard": [("poly", [(-0.15, 0.9), (-0.38, 0.6), (-0.3, -0.6), (-0.05, -0.98), (0.18, -0.6), (0.1, 0.6)]),
              ("poly", [(0.25, 0.9), (0.18, 0.62), (0.5, -0.2), (0.78, -0.42), (0.85, -0.1), (0.5, 0.72)]),
              ("poly", [(-0.45, 0.9), (-0.72, 0.6), (-0.9, -0.05), (-0.75, -0.25), (-0.45, 0.1), (-0.35, 0.62)])],
    "meteorite": [("poly", circ(0.42, 0.42, 0.38, 14)), ("line", [(0.12, 0.15), (-0.85, -0.85)]),
                  ("line", [(0.2, 0.0), (-0.45, -0.95)]), ("line", [(0.0, 0.25), (-0.95, -0.4)])],
    "key": [("poly", circ(-0.5, -0.5, 0.36, 14)), ("line", [(-0.25, -0.25), (0.88, 0.88)]),
            ("line", [(0.5, 0.5), (0.72, 0.28)]), ("line", [(0.7, 0.7), (0.92, 0.48)])],
    # A map folded in three, the middle panel in shadow, a route across it.
    "chart": [("poly", [(-0.92, -0.58), (-0.32, -0.76), (-0.32, 0.62), (-0.92, 0.8)]),
              ("dim", [(-0.32, -0.76), (0.32, -0.58), (0.32, 0.8), (-0.32, 0.62)]),
              ("poly", [(0.32, -0.58), (0.92, -0.76), (0.92, 0.62), (0.32, 0.8)]),
              ("cut", [(-0.7, 0.45), (-0.4, 0.05), (0.0, 0.25), (0.45, -0.2), (0.7, -0.4)])],
}


def style_glow(symbol, col, size, r):
    """A soft glow of the theme's colour shaped like the symbol, bleeding a little past the ring."""
    img = Image.new("RGBA", (size, size))
    d = ImageDraw.Draw(img)
    c = size / 2
    halo = Image.new("RGBA", (size, size))
    hd = ImageDraw.Draw(halo)
    hd.ellipse([c - r * 1.15, c - r * 1.15, c + r * 1.15, c + r * 1.15], fill=col + (26,))
    halo = halo.filter(ImageFilter.GaussianBlur(r * 0.35))
    sc = r * 0.68
    for kind, ps in symbol:
        q = [to_px(p, size, sc) for p in ps]
        if kind == "poly":
            d.polygon(q, fill=col + (70,))
        elif kind == "dim":
            d.polygon(q, fill=col + (36,))
        elif kind == "cut":
            d.line(q, fill=(0, 0, 0, 0), width=4)
        else:
            d.line(q, fill=col + (70,), width=5)
    img = img.filter(ImageFilter.GaussianBlur(3))
    out = Image.alpha_composite(halo, img)
    fade = Image.new("L", (size, size))
    fade.putdata([int(255 * max(0.0, min(1.0, (size / 2 - math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2)) / (size * 0.12))))
                  for y in range(size) for x in range(size)])
    out.putalpha(_mul(out.getchannel("A"), fade))
    return out


def _mul(a, b):
    return Image.frombytes("L", a.size, bytes(x * y // 255 for x, y in zip(a.tobytes(), b.tobytes())))


def write_sheet(art, symbols, colours, path):
    """One CELL per art name, PER_ROW to a row (tools/draw_hunter_wheel_art.py uses this too)."""
    rows = (len(art) + PER_ROW - 1) // PER_ROW
    sheet = Image.new("RGBA", (CELL * PER_ROW, CELL * rows))
    for i, key in enumerate(art):
        sheet.alpha_composite(style_glow(symbols[key], colours[key], CELL, CELL / 3), ((i % PER_ROW) * CELL, (i // PER_ROW) * CELL))
    sheet.save(os.path.normpath(path))
    print("wrote", os.path.normpath(path), sheet.size)


if __name__ == "__main__":
    write_sheet(ART, SYMBOLS, COLOUR, OUT)
