"""Generates the Christmas GUI sprite sheet: assets/ancientsmod/textures/gui/christmas/snow.png.

Run from the repo root:  python tools/christmas_gui_art.py

The sheet holds the snow that rests on the top edge of panels, cut into pieces that GlassRender
lays side by side, so any panel width gets a natural drift that never visibly repeats:

  band MENU (rows 0..15):  left end | right end | flat column | mound A | B | C | D
  band HUD  (rows 16..23): the same pieces, lower and without icicles, for the always-on HUDs

Each band has a baseline row where the panel's top edge sits (MENU_BASE / HUD_BASE). Mounds start
and end at the flat height so the pieces join without a step. Light comes from the upper left:
rising slopes catch a two-pixel highlight, falling slopes fall into shade, the overhang bulges
under the bigger mounds and casts a soft shadow onto the panel.

Keep PIECES, the band sizes and the bases in sync with GlassRender (SNOW_* constants).
"""
import math
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets',
                   'ancientsmod', 'textures', 'gui', 'christmas', 'snow.png')

# ── Palette ──────────────────────────────────────────────────────────────────
OUTLINE   = (28, 48, 66, 170)    # sel-out around the top of the silhouette
HILITE    = (255, 255, 255, 255)
BODY      = (238, 245, 251, 255)
BODY_SH   = (215, 230, 242, 255)
SHADE     = (188, 209, 226, 255)
UNDER     = (150, 178, 202, 255)
UNDER_DK  = (104, 132, 160, 255)
CAST      = (0, 8, 4, 40)        # shadow the overhang casts on the panel
ICE_ROOT  = (214, 238, 252, 240)
ICE       = (168, 210, 238, 215)
ICE_TIP   = (140, 190, 226, 140)
GLINT     = (255, 255, 255, 255)

SHEET_W = 128
MENU_H, MENU_BASE = 16, 6
HUD_H, HUD_BASE = 8, 4
END_W = 8
PIECES = {               # name: (x, width), same in both bands
    'left':  (0, END_W),
    'right': (8, END_W),
    'flat':  (16, 1),
    'a':     (17, 16),
    'b':     (33, 22),
    'c':     (55, 28),
    'd':     (83, 19),
}

img = Image.new('RGBA', (SHEET_W, MENU_H + HUD_H), (0, 0, 0, 0))


def put(x, y, c):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), c)


def draw_snow(x0, heights, unders, oy, base, cast=True, soft=False):
    """Paint a run of snow columns. heights[i]: rows of snow above the panel edge; unders[i]:
    rows hanging at/below it (the overhang, counting the edge row itself)."""
    n = len(heights)
    for i in range(n):
        h, u = heights[i], unders[i]
        if h <= 0 and u <= 0:
            continue
        left = heights[i - 1] if i > 0 else h
        right = heights[i + 1] if i < n - 1 else h
        slope = right - left            # >0 rising to the right: faces the light
        top = base - h
        bottom = base + u - 1           # inclusive
        put(x0 + i, oy + top - 1, OUTLINE)
        for y in range(top, bottom + 1):
            d_top = y - top
            d_bot = bottom - y
            if d_bot == 0:
                c = UNDER if soft else UNDER_DK
            elif d_bot == 1:
                c = SHADE if soft else UNDER
            elif d_top == 0:
                c = HILITE if slope >= 0 else BODY
            elif d_top == 1:
                c = HILITE if slope > 0 else (BODY_SH if slope < 0 else BODY)
            elif d_bot == 2:
                c = SHADE
            else:
                c = BODY
            put(x0 + i, oy + y, c)
        if cast:
            put(x0 + i, oy + bottom + 1, CAST)


def icicle(x, y, length, oy, wide=False):
    """A tapered icicle hanging from (x, y). Wide icicles have a two-pixel root."""
    for i in range(length):
        c = ICE_ROOT if i == 0 else (ICE_TIP if i == length - 1 else ICE)
        put(x, oy + y + i, c)
    if wide:
        put(x + 1, oy + y, ICE)
        if length >= 4:
            put(x + 1, oy + y + 1, ICE_TIP)
    put(x - 1 if not wide else x + 2, oy + y, CAST)


def profile(w, lo, peak, skew=0.42):
    """Asymmetric rounded mound: rises to its peak at `skew` of the width, then falls."""
    out = []
    for i in range(w):
        t = (i + 0.5) / w
        if t < skew:
            v = math.sin(math.pi / 2 * t / skew)
        else:
            v = math.cos(math.pi / 2 * (t - skew) / (1 - skew))
        v = v * v * (3 - 2 * v)          # smoothstep: long shallow runs at the foot and the crest
        out.append(int(round(lo + (peak - lo) * v)))
    return out


def bulge(w, lo, extra):
    """Overhang that sags under the middle of a mound."""
    return [lo + int(round(extra * math.sin(math.pi * (i + 0.5) / w) ** 2)) for i in range(w)]


def band(oy, base, big):
    flat_h, flat_u = (2, 2) if big else (1, 1)
    soft = not big
    draw_snow(PIECES['flat'][0], [flat_h], [flat_u], oy, base, soft=soft)
    spec = {   # name: (peak, skew, sag, icicles [(col, len, wide)])
        'a': (4, 0.40, 0, [(10, 3, False)]),
        'b': (5, 0.45, 1, [(6, 5, True), (16, 2, False)]),
        'c': (6, 0.38, 1, [(9, 3, False), (19, 6, True)]),
        'd': (4, 0.55, 1, []),
    } if big else {
        'a': (3, 0.40, 0, []),
        'b': (3, 0.45, 0, []),
        'c': (4, 0.38, 1, []),
        'd': (3, 0.55, 0, []),
    }
    for name, (peak, skew, sag, ics) in spec.items():
        x0, w = PIECES[name]
        hs = profile(w, flat_h, peak, skew)
        us = bulge(w, flat_u, sag)
        draw_snow(x0, hs, us, oy, base, soft=soft)
        for (col, ln, wide) in ics:
            icicle(x0 + col, base + us[col], ln, oy, wide)
        # a single glint on the crest of the bigger mounds
        if big and peak >= 5:
            crest = hs.index(max(hs))
            put(x0 + crest + 1, oy + base - max(hs), GLINT)
    # end caps: columns 0..1 overhang the panel's side, the snow rounds over the corner
    if big:
        end_h = [1, 2, 3, 3, 3, 3, 2, 2]
        end_u = [3, 4, 3, 3, 2, 2, 2, 2]
    else:
        end_h = [0, 1, 2, 2, 2, 1, 1, 1]
        end_u = [1, 2, 2, 2, 1, 1, 1, 1]
    lx, _ = PIECES['left']
    rx, _ = PIECES['right']
    draw_snow(lx, end_h, end_u, oy, base, soft=soft)
    draw_snow(rx, end_h[::-1], end_u[::-1], oy, base, soft=soft)
    if big:
        icicle(lx + 1, base + 4, 3, oy)
        icicle(rx + END_W - 2, base + 4, 3, oy)


band(0, MENU_BASE, True)
band(MENU_H, HUD_BASE, False)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT)
print('wrote', os.path.normpath(OUT))
