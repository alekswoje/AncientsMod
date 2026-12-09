"""Lift the locked column (third, x 42-62) of a tree's nodes.png so locked nodes stand clear of the night sky.

Owner 2026-12-09: on a fresh tree almost every node is locked, and the old locked art (dark slate,
about the sky's own tone) made the whole tree vanish. Each opaque pixel keeps its shape and relative
shading; its brightness is remapped into a muted lilac range (the screen's DIM text colour), and the
1-px black outline stays black so the icon still separates from stars.

    python scripts/lift_locked_nodes.py <nodes.png> [--dry out.png]
"""
import sys
from PIL import Image

ICON_W = 21
LO, HI = (0x4E, 0x4A, 0x5E), (0xB4, 0xAE, 0xC4)   # darkest fill -> brightest highlight

def lift(path, out):
    im = Image.open(path).convert('RGBA')
    px = im.load()
    for y in range(im.height):
        for x in range(2 * ICON_W, 3 * ICON_W):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            lum = (r * 299 + g * 587 + b * 114) / 1000
            if lum < 22:          # outline
                continue
            t = min(1.0, max(0.0, (lum - 22) / 90))
            px[x, y] = tuple(round(LO[i] + (HI[i] - LO[i]) * t) for i in range(3)) + (a,)
    im.save(out)

if __name__ == '__main__':
    src = sys.argv[1]
    dst = sys.argv[3] if len(sys.argv) > 3 and sys.argv[2] == '--dry' else src
    lift(src, dst)
