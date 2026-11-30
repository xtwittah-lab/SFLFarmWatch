"""Draws the simple ORIGINAL placeholder icons used by the watch app (no game art).
Run:  python3 tools/make_placeholders.py   (needs Pillow)
Output goes to wear/src/main/res/drawable-nodpi/. Replace those PNGs with your own pictures (see docs/CUSTOM_IMAGES.md)."""
import math, os
from PIL import Image, ImageDraw
OUT = os.path.join(os.path.dirname(__file__), '..', 'wear', 'src', 'main', 'res', 'drawable-nodpi')
S = 108
DIM = (110, 110, 120, 255)

def canvas(): return Image.new('RGBA', (S, S), (0, 0, 0, 0))
def hexagon(cx, cy, r): return [(cx + r * math.cos(math.radians(60 * i + 30)), cy + r * math.sin(math.radians(60 * i + 30))) for i in range(6)]

def wood(ready):
    im = canvas(); d = ImageDraw.Draw(im)
    if ready:
        d.rectangle([48, 70, 60, 100], fill=(120, 80, 40, 255))
        d.polygon([(54, 8), (90, 76), (18, 76)], fill=(40, 170, 60, 255), outline=(20, 100, 35, 255), width=3)
    else:
        d.rectangle([40, 70, 68, 100], fill=DIM, outline=(70, 70, 80, 255), width=3)
    return im
def gold(ready):
    im = canvas(); d = ImageDraw.Draw(im); pts = [(54, 10), (98, 54), (54, 98), (10, 54)]
    if ready: d.polygon(pts, fill=(255, 205, 0, 255), outline=(170, 120, 0, 255), width=4); d.polygon([(54, 22), (74, 54), (54, 54), (34, 54)], fill=(255, 240, 150, 255))
    else: d.polygon(pts, outline=DIM, width=4)
    return im
def iron(ready):
    im = canvas(); d = ImageDraw.Draw(im); pts = hexagon(54, 54, 44)
    if ready: d.polygon(pts, fill=(150, 170, 195, 255), outline=(70, 85, 110, 255), width=4); d.polygon(hexagon(54, 54, 20), fill=(205, 220, 235, 255))
    else: d.polygon(pts, outline=DIM, width=4)
    return im
def crimstone(ready):
    im = canvas(); d = ImageDraw.Draw(im)
    if ready: d.ellipse([10, 10, 98, 98], fill=(220, 30, 40, 255), outline=(120, 10, 20, 255), width=4); d.ellipse([30, 26, 52, 48], fill=(255, 170, 170, 255))
    else: d.ellipse([10, 10, 98, 98], outline=DIM, width=4)
    return im

shapes = {'wood': wood, 'gold': gold, 'iron': iron, 'crimstone': crimstone}
for k, f in shapes.items():
    for state, r in (('ready', True), ('waiting', False)): f(r).save(os.path.join(OUT, f'farm_{k}_{state}.png'))
# combined picture for the single "Iron+Crimstone icons" complication: iron on top, crimstone below
for i in (True, False):
    for c in (True, False):
        im = Image.new('RGBA', (S, 2 * S + 8), (0, 0, 0, 0)); im.alpha_composite(iron(i), (0, 0)); im.alpha_composite(crimstone(c), (0, S + 8))
        im.save(os.path.join(OUT, f"farm_ores_iron_{'ready' if i else 'empty'}_crim_{'ready' if c else 'empty'}.png"))
print('ok')
