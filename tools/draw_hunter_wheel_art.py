"""Draws AncientsMod's gui/hunter/wheel_art.png: the faint picture HunterTreeScreen puts behind each Map 6 Hunter
tree wheel (owner 2026-12-19), in the mining tree's "soft glow" style. One 128x128 cell per art name, in ART order,
7 per row. The server sends the names (PrisonsCore hunter-tree-map6-wheels.txt, HunterWheelArtTest): append a name
here and in HunterTreeScreen.ART, never reorder.
Run: python tools/draw_hunter_wheel_art.py
"""
import math
import os

from draw_mining_wheel_art import CELL, PER_ROW, arc, burst, circ, write_sheet

ART = ["damage", "melee", "projectile", "wand", "bow", "sword", "axe", "crit", "haste", "move", "area", "armour", "life",
       "leech", "shock", "ignite", "poison", "bleed", "duration"]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "ancientsmod",
                   "textures", "gui", "hunter", "wheel_art.png")

# Near the server's stat colours (HunterTreeIcons.statRgb), lifted where those are too dark to glow.
COLOUR = {"damage": (255, 96, 84), "melee": (232, 112, 82), "projectile": (255, 184, 64), "wand": (167, 123, 255),
          "bow": (140, 226, 110), "sword": (255, 150, 112), "axe": (214, 154, 74), "crit": (255, 236, 96),
          "haste": (64, 200, 200), "move": (232, 232, 240), "area": (232, 168, 72), "armour": (110, 214, 240),
          "life": (255, 122, 150), "leech": (226, 60, 72), "shock": (90, 180, 255), "ignite": (248, 120, 40),
          "poison": (120, 210, 54), "bleed": (214, 48, 74), "duration": (206, 150, 190)}


def turn(shape, deg, dx=0.0, dy=0.0, s=1.0):
    """A shape's parts turned clockwise by deg degrees, scaled by s and moved."""
    c, n = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return [(kind, [((x * c - y * n) * s + dx, (x * n + y * c) * s + dy) for x, y in ps]) for kind, ps in shape]


def drop(cx, cy, r):
    """A drop of blood: a round belly of radius r under a point."""
    return [(cx, cy - 2.1 * r)] + arc(cx, cy, r, math.radians(-28), math.radians(208), 16)


SWORD = [("poly", [(0, -1.05), (0.23, -0.75), (0.23, 0.35), (-0.23, 0.35), (-0.23, -0.75)]),
         ("line", [(-0.52, 0.42), (0.52, 0.42)]), ("line", [(0, 0.45), (0, 0.95)])]
# The pair crossed for melee: thin blades, or the cross blurs into one blob.
SLIM = [("poly", [(0, -1.2), (0.12, -0.95), (0.1, 0.5), (-0.1, 0.5), (-0.12, -0.95)]),
        ("line", [(-0.32, 0.55), (0.32, 0.55)]), ("line", [(0, 0.55), (0, 1.0)])]
AXE = [("line", [(0, -0.95), (0, 1.0)]),
       ("poly", [(0.06, -0.72), (0.45, -0.95)] + arc(0.1, -0.4, 0.78, math.radians(-42), math.radians(42), 8)
        + [(0.45, 0.15), (0.06, -0.12)])]
ARROW = [("poly", [(-0.1, -0.5), (0.1, -0.5), (0.1, 0.8), (-0.1, 0.8)]), ("poly", [(0, -1.1), (0.46, -0.32), (0, -0.5), (-0.46, -0.32)]),
         ("poly", [(0, 0.45), (0.34, 0.72), (0.34, 1.1), (0, 0.85), (-0.34, 1.1), (-0.34, 0.72)])]
CHEVRON = [("poly", [(-0.3, -0.75), (0.02, -0.75), (0.5, 0), (0.02, 0.75), (-0.3, 0.75), (0.18, 0)])]


def claw(x):
    """One curved claw mark, thick in the middle."""
    return [(x + 0.38, -0.95), (x + 0.22, -0.2), (x - 0.12, 0.45), (x - 0.42, 0.95), (x - 0.32, 0.3), (x - 0.04, -0.35)]


SYMBOLS = {
    "damage": [("poly", claw(-0.55)), ("poly", claw(0.02)), ("poly", claw(0.59))],
    "melee": turn(SLIM, 45) + turn(SLIM, -45),
    "projectile": turn(ARROW, 45, 0.1, -0.1, 0.95) + [("line", [(-0.95, 0.1), (-0.45, -0.4)]), ("line", [(-0.1, 0.95), (0.4, 0.45)])],
    "wand": [("poly", [(-0.9, 0.8), (0.14, -0.28), (0.3, -0.12), (-0.72, 0.97)]), ("poly", [(p[0] * 0.62 + 0.42, p[1] * 0.62 - 0.42) for p in burst(4, 0.34, 1.0)]),
             ("poly", circ(-0.45, -0.55, 0.11, 8)), ("poly", circ(0.62, 0.5, 0.11, 8))],
    "bow": turn([("poly", arc(-0.35, 0, 1.06, math.radians(-68), math.radians(68), 14) + arc(-0.62, 0, 0.98, math.radians(64), math.radians(-64), 14)),
                 ("line", [(0.02, -0.93), (-0.3, 0), (0.02, 0.93)]), ("line", [(-0.3, 0), (0.95, 0)]),
                 ("poly", [(1.2, 0), (0.7, -0.28), (0.7, 0.28)])], -45),
    "sword": turn(SWORD, 42),
    "axe": turn(AXE, 30, -0.12, 0.05),
    # A four-point glint with a ring broken round it.
    "crit": [("poly", burst(4, 0.26, 1.08, -math.pi / 2))]
            + [("line", arc(0, 0, 0.74, math.radians(a + 22), math.radians(a + 68), 6)) for a in (0, 90, 180, 270)],
    "haste": turn(CHEVRON, 0, -0.62, 0, 0.95) + turn(CHEVRON, 0, 0.0, 0, 0.95) + turn(CHEVRON, 0, 0.62, 0, 0.95),
    # A boot with three speed lines behind its heel.
    "move": [("poly", [(-0.2, -0.9), (0.38, -0.9), (0.36, -0.1), (0.95, 0.22), (1.0, 0.58), (-0.28, 0.58), (-0.3, 0.1)]),
             ("line", [(-0.28, 0.78), (1.0, 0.78)]), ("line", [(-0.95, -0.5), (-0.5, -0.5)]),
             ("line", [(-1.05, -0.08), (-0.55, -0.08)]), ("line", [(-0.95, 0.34), (-0.55, 0.34)])],
    "area": [("poly", circ(0, 0, 0.24, 14)), ("line", circ(0, 0, 0.58, 28) + [(0.58, 0)])]
            + [("line", arc(0, 0, 0.98, math.radians(a + 12), math.radians(a + 78), 8)) for a in (0, 90, 180, 270)],
    "armour": [("poly", [(0, -0.98), (0.8, -0.7), (0.76, 0.1), (0.48, 0.6), (0, 1.0)]),
               ("dim", [(0, -0.98), (-0.8, -0.7), (-0.76, 0.1), (-0.48, 0.6), (0, 1.0)]),
               ("line", [(0, -0.98), (-0.8, -0.7), (-0.76, 0.1), (-0.48, 0.6), (0, 1.0)])],
    "life": [("poly", [(0, 0.95), (-0.82, 0.12)] + arc(-0.45, -0.32, 0.5, math.radians(150), math.radians(335), 12)
              + arc(0.45, -0.32, 0.5, math.radians(205), math.radians(390), 12) + [(0.82, 0.12)])],
    # Two fangs and the drop between them.
    "leech": [("poly", arc(0, -1.5, 1.2, math.radians(42), math.radians(138), 10) + [(-0.9, -0.95), (0.9, -0.95)]),
              ("poly", [(-0.78, -0.65), (-0.22, -0.42), (-0.42, 0.42)]), ("poly", [(0.78, -0.65), (0.22, -0.42), (0.42, 0.42)]),
              ("poly", drop(0, 0.72, 0.25))],
    "shock": [("poly", [(0.18, -1.0), (-0.55, 0.12), (-0.05, 0.12), (-0.28, 1.0), (0.58, -0.18), (0.06, -0.18), (0.36, -1.0)]),
              ("line", [(-0.95, -0.55), (-0.68, -0.3), (-0.85, -0.1), (-0.6, 0.15)][:3]),
              ("line", [(0.95, 0.6), (0.68, 0.35), (0.85, 0.12)])],
    "ignite": [("poly", [(0.08, -1.05), (0.3, -0.55), (0.62, -0.2), (0.74, 0.3), (0.5, 0.78), (0.0, 0.98), (-0.5, 0.78),
                         (-0.74, 0.3), (-0.6, -0.12), (-0.4, -0.38), (-0.28, -0.02), (-0.08, -0.4)]),
               ("cut", [(0.05, 0.1), (-0.2, 0.45), (0.0, 0.75), (0.22, 0.45), (0.05, 0.1)])],
    # A round flask with bubbles.
    "poison": [("poly", circ(0, 0.36, 0.6, 22)), ("poly", [(-0.2, -0.75), (0.2, -0.75), (0.2, -0.1), (-0.2, -0.1)]),
               ("line", [(-0.34, -0.8), (0.34, -0.8)]), ("cut", [(-0.5, 0.26), (-0.15, 0.36), (0.15, 0.2), (0.5, 0.3)]),
               ("poly", circ(0.55, -0.55, 0.13, 8)), ("poly", circ(0.78, -0.2, 0.09, 8))],
    "bleed": [("poly", drop(-0.2, 0.34, 0.48)), ("poly", drop(0.62, 0.0, 0.25)), ("poly", drop(0.5, 0.85, 0.17))],
    "duration": [("line", [(-0.62, -0.95), (0.62, -0.95)]), ("line", [(-0.62, 0.95), (0.62, 0.95)]),
                 ("line", [(-0.5, -0.9), (-0.46, -0.45), (-0.06, 0), (-0.46, 0.45), (-0.5, 0.9)]),
                 ("line", [(0.5, -0.9), (0.46, -0.45), (0.06, 0), (0.46, 0.45), (0.5, 0.9)]),
                 ("poly", [(-0.34, -0.45), (0.34, -0.45), (0, -0.05)]), ("poly", [(0, 0.4), (0.42, 0.88), (-0.42, 0.88)])],
}

if __name__ == "__main__":
    write_sheet(ART, SYMBOLS, COLOUR, OUT)
