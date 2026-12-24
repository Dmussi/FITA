"""A made-up library for start.sh: invented games with invented covers."""
import json, math, random, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont
out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True); random.seed(4)
GAMES = {"gba": ["Capy Quest", "Neon River", "Moon Bakery", "Tiny Harbor"], "snes": ["Last Lantern", "Orbit Kids", "Pepper Knight", "Cloud Railway"], "n64": ["Hill Racer", "Island Post", "Robo Garden"],
         "psx": ["Night Signal", "Velvet Engine", "Paper Dragon"], "gc": ["Lighthouse Isle", "Marble Valley"], "nds": ["Pocket Detective", "Tea Garden"], "megadrive": ["Turbo Heron", "Crystal Dive"], "switch": ["Sunny Workshop", "Star Ferry"], "nes": ["Moon Patrol Cat", "Brick Garden"]}
SHAPE = {"gba": (500, 500), "snes": (700, 500), "n64": (700, 500), "psx": (500, 500), "gc": (500, 700), "nds": (560, 500), "megadrive": (500, 700), "switch": (430, 700), "nes": (500, 700)}
FONTS = ["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"]
FONT = next((f for f in FONTS if Path(f).exists()), None)
def cover(title, size):
    w, h = size; hue = random.random(); hsv = lambda dh, s, v: tuple(int(x * 255) for x in __import__("colorsys").hsv_to_rgb((hue + dh) % 1, s, v))
    im = Image.new("RGB", size); d = ImageDraw.Draw(im); top, low = hsv(0, .75, .30), hsv(.12, .65, .95)
    for y in range(h): d.line((0, y, w, y), fill=tuple(int(a + (b - a) * (y / h) ** 1.2) for a, b in zip(top, low)))
    for _ in range(40): x, y = random.randrange(w), random.randrange(h // 2); d.ellipse((x, y, x + 3, y + 3), fill=(255, 250, 230))
    r = int(min(w, h) * .22); cx = w // 2 + random.randint(-w // 8, w // 8); cy = int(h * .50); d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=hsv(.5, .25, 1))
    for k in range(3):
        base = h * (.62 + k * .12); f = random.random() * 6; pts = [(x, base + math.sin(x / w * (5 + k * 2) + f) * h * .06) for x in range(0, w + 9, 8)]; d.polygon(pts + [(w, h), (0, h)], fill=hsv(.55 + k * .04, .6, .42 - k * .11))
    size_ = int(w * .15); font = ImageFont.truetype(FONT, size_) if FONT else ImageFont.load_default()
    words = title.upper().split(); y = h * .05
    for t in words:
        f = font
        while FONT and d.textlength(t, font=f) > w * .86: f = ImageFont.truetype(FONT, f.size - 2)
        d.text((w / 2, y), t, font=f, fill="white", anchor="ma", stroke_width=max(3, w // 90), stroke_fill=hsv(.55, .7, .15)); y += f.size * 1.08
    return im
games, keys = [], []
for system, titles in GAMES.items():
    for t in titles:
        n = f"{system}-{t.lower().replace(' ', '-')}"; cover(t, SHAPE[system]).save(out / f"{n}.jpg", quality=90)
        f = f"{t} (World).zip" if system != "switch" else f"{t}.nsp"; keys.append(f"{system}/{f}")
        games.append(dict(s=system, f=f, r=f"content://made.up/{n}", p=None, a={"covers": f"file:///data/user/0/app.mussi.fita.launcher.next/files/made/{n}.jpg"}, d=f"{t} is a made-up game. It only exists to show what FITA's shelf looks like.", i="1996  ·  Adventure  ·  1 player"))
(out / "library.json").write_text(json.dumps(games))
now = 1000 * int(__import__("time").time()); day = now // 86400000
(out / "plays.json").write_text(json.dumps(dict(games={k: [3 + i, 1500 * (9 - i), now - i * 86400000] for i, k in enumerate(random.sample(keys, 7))}, days={str(day - i): random.randrange(900, 9000) for i in range(12)})))
(out / "collections.json").write_text(json.dumps([dict(name="Favorites", games=random.sample(keys, 5)), dict(name="Rainy Days", games=random.sample(keys, 4))]))
