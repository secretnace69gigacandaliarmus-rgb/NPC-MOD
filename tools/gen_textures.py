#!/usr/bin/env python3
"""Erzeugt die Pixel-Texturen der Mod (NPC-Werkzeug) und das Logo."""
from PIL import Image
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")

def tool():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    stick_dark = (92, 60, 30, 255)
    stick = (137, 96, 52, 255)
    stick_light = (171, 128, 78, 255)
    # diagonaler Stab von unten links nach oben rechts
    for i in range(2, 12):
        x, y = i, 15 - i
        px[x, y] = stick
        if x + 1 < 16:
            px[x + 1, y] = stick_dark
        if y - 1 >= 0 and i % 3 == 0:
            px[x, y - 1] = stick_light
    # Griffband
    for i in (3, 4):
        px[i, 15 - i] = (60, 90, 160, 255)
        px[i + 1, 15 - i] = (40, 60, 120, 255)
    # Kristall oben rechts
    gem = {
        (11, 2): (120, 255, 200, 255), (12, 2): (60, 220, 160, 255),
        (10, 3): (120, 255, 200, 255), (11, 3): (200, 255, 235, 255), (12, 3): (60, 220, 160, 255), (13, 3): (30, 160, 110, 255),
        (10, 4): (60, 220, 160, 255), (11, 4): (60, 220, 160, 255), (12, 4): (30, 160, 110, 255), (13, 4): (20, 120, 80, 255),
        (11, 5): (30, 160, 110, 255), (12, 5): (20, 120, 80, 255),
        (12, 1): (200, 255, 235, 255),
    }
    for (x, y), c in gem.items():
        px[x, y] = c
    # Funkeln
    for (x, y) in [(14, 1), (9, 1), (14, 6)]:
        px[x, y] = (255, 255, 210, 255)
    out = os.path.join(ROOT, "assets", "npcmod", "textures", "item", "npc_tool.png")
    img.save(out)
    print(out)

def logo():
    # Kleines Logo: Spielerkopf-artiges Gesicht mit Sprechblase
    s = 8
    img = Image.new("RGBA", (16 * s, 16 * s), (0, 0, 0, 0))
    px = img.load()
    def block(x, y, c):
        for dx in range(s):
            for dy in range(s):
                px[x * s + dx, y * s + dy] = c
    skin = (230, 180, 140, 255)
    hair = (80, 50, 30, 255)
    eye_w = (255, 255, 255, 255)
    eye_b = (50, 80, 200, 255)
    for x in range(2, 12):
        for y in range(4, 14):
            block(x, y, skin)
    for x in range(2, 12):
        block(x, 4, hair)
        block(x, 5, hair)
    block(2, 6, hair); block(11, 6, hair)
    block(4, 8, eye_w); block(5, 8, eye_b); block(8, 8, eye_b); block(9, 8, eye_w)
    for x in range(5, 9):
        block(x, 11, (150, 80, 70, 255))
    # Sprechblase
    for x in range(10, 16):
        for y in range(0, 4):
            block(x, y, (255, 255, 255, 255))
    block(10, 4, (255, 255, 255, 255))
    for x in (11, 13, 15):
        block(x if x < 16 else 15, 1, (60, 60, 60, 255))
    out = os.path.join(ROOT, "logo.png")
    img.save(out)
    print(out)

tool()
logo()
