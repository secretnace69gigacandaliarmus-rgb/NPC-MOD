#!/usr/bin/env python3
"""Erzeugt einen einfachen 64x64-Testskin (Ritter in blauer Ruestung) fuer den Client-Test."""
from PIL import Image
import os

img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
px = img.load()

def rect(x0, y0, x1, y1, c):
    for x in range(x0, x1):
        for y in range(y0, y1):
            px[x, y] = c

SKIN = (236, 188, 150, 255)
HAIR = (200, 140, 40, 255)
ARMOR = (60, 90, 200, 255)
ARMOR_D = (35, 55, 140, 255)
PANTS = (70, 70, 80, 255)
BOOTS = (60, 40, 25, 255)
GOLD = (240, 200, 60, 255)

# Kopf
rect(0, 0, 32, 16, SKIN)
rect(8, 0, 16, 8, HAIR)       # oben
rect(24, 8, 32, 16, HAIR)     # hinten
rect(0, 8, 8, 11, HAIR); rect(16, 8, 24, 11, HAIR)  # Seiten
rect(8, 8, 16, 10, HAIR)      # Stirn
px[10, 11] = (255, 255, 255, 255); px[11, 11] = (40, 90, 200, 255)
px[13, 11] = (40, 90, 200, 255); px[14, 11] = (255, 255, 255, 255)
rect(11, 14, 13, 15, (170, 90, 80, 255))
# Koerper (Ruestung)
rect(16, 16, 40, 32, ARMOR)
rect(20, 20, 28, 22, ARMOR_D)
rect(23, 22, 25, 30, GOLD)
# Arme
rect(40, 16, 56, 32, ARMOR)
rect(40, 28, 56, 32, SKIN)
rect(32, 48, 48, 64, ARMOR)
rect(32, 60, 48, 64, SKIN)
# Beine
rect(0, 16, 16, 32, PANTS)
rect(0, 28, 16, 32, BOOTS)
rect(16, 48, 32, 64, PANTS)
rect(16, 60, 32, 64, BOOTS)

out = os.path.join(os.path.dirname(__file__), "test_skin.png")
img.save(out)
print(out)
