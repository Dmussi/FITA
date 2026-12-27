"""Makes the Arcade theme's pictures from one painting (arcade/room.png, by Diego with ChatGPT).

    python3 tools/themes/arcade.py

The painting is the sunset. The other hours are the same painting in another
light: another sky behind the glass, and less or more of the day in the room.
What glows by itself, the neon and the lamp, stays as it is."""
import os
import numpy as np, scipy.ndimage as nd
from PIL import Image, ImageDraw
D = os.path.dirname(os.path.abspath(__file__)); OUT = D + '/../../app/src/main/assets/themes/arcade'; os.makedirs(OUT, exist_ok=True)
W, H = 1672, 941; rng = np.random.default_rng(7)
room = np.asarray(Image.open(D + '/arcade/room.png').convert('RGB')).astype(float) / 255
yy, xx = np.mgrid[0:H, 0:W].astype(float)
def poly(points, k=4):
    m = Image.new('L', (W * k, H * k)); ImageDraw.Draw(m).polygon([(x * k, y * k) for x, y in points], fill=255); return np.asarray(m.resize((W, H), Image.BOX)).astype(float) / 255
def blur(a, s): return nd.gaussian_filter(a, (s, s, 0) if a.ndim == 3 else s)
def ramp(stops, t):
    t = np.clip(t, 0, 1); at = [s for s, _ in stops]; return np.stack([np.interp(t, at, [c[i] / 255 for _, c in stops]) for i in range(3)], -1)
lum = room @ [.3, .59, .11]

# ---- The screen shows a game of FITA's own while nobody plays.
art = Image.open(D + '/../../app/src/main/assets/posters/surf.webp').convert('RGB'); w = art.width; h = int(w * 152 / 222)
art = np.asarray(art.crop((0, 335, w, 335 + h)).resize((222, 152), Image.LANCZOS)).astype(float) / 255
v, u = np.mgrid[0:152, 0:222]; q = np.stack([u / 110.5 - 1, v / 75.5 - 1]); art = art * (.9 + .1 * np.cos(v * np.pi)[..., None]) * (1.06 - .30 * (q ** 4).max(0))[..., None]
glass = np.zeros((H, W)); pad = Image.new('L', (222 * 4, 152 * 4)); ImageDraw.Draw(pad).rounded_rectangle((2, 2, 885, 605), 26, fill=255); glass[235:387, 1159:1381] = np.asarray(pad.resize((222, 152), Image.BOX)) / 255.
shown = np.zeros_like(room); shown[235:387, 1159:1381] = art
halo = blur(shown, 26) * .9

# ---- What is where.
paper = poly([(395, 181), (523.4, 181), (523.4, 398), (395, 398)])
pane = poly([(573, 107), (1069, 107), (1069, 473), (573, 473)])
# The sky: what is bright behind the glass, above the hills. The church stands before it.
church = poly([(885 + x, 295 + y) for x, y in [(20.5, 53.5), (23.5, 49), (23.3, 29), (21.3, 28), (24.5, 22), (28, 21), (29.2, 15.5), (30.4, 21), (34.5, 23), (35, 28), (35.2, 38.5), (40, 35.5), (43.5, 34), (46, 35.5), (51.5, 35),
    (52.5, 30), (51, 27), (54, 24), (56.3, 22), (57.6, 16), (59.6, 20), (60.2, 23), (64.6, 26), (64, 30), (61.6, 33), (84, 36), (92, 42), (105, 48), (105, 60), (20.5, 60)]]); hill = np.interp(xx, [573, 700, 770, 860, 905, 1000, 1069], [392, 392, 386, 362, 350, 350, 340])
sky = np.clip((lum - .33) / .10, 0, 1) * np.clip((hill - yy) / 5, 0, 1) * pane * (1 - church); sky = np.clip(blur(sky, .6) * 1.1, 0, 1)
warm = np.clip((room[..., 0] - room[..., 2] - .42) / .18, 0, 1) * (yy > 408) * pane   # The lit windows.
sat = room.max(2) - room.min(2)
glow = np.clip((lum - .42) / .25, 0, 1) * np.clip((sat - .25) / .2, 0, 1) * (1 - pane) * (yy < 520)
glow = np.maximum(glow, poly([(1520, 312), (1642, 312), (1642, 405), (1520, 405)])); glow = np.clip(blur(glow, 3) * 1.2, 0, 1)
# How near the glass: the day reaches into the room from there.
near = np.exp(-(((np.maximum(np.abs(xx - 821) - 248, 0)) / 420) ** 2 + (np.maximum(np.abs(yy - 290) - 183, 0) / 330) ** 2))

def hour(name, top, inside, garden, day, stars=False, moon=False, haze=0.0, flat=0.0):
    r = room.copy(); t = (yy - 107) / 280
    # The painted clouds stay: how much lighter or darker they are than the air about them.
    clouds = (lum - nd.gaussian_filter(lum * sky, 26) / np.maximum(nd.gaussian_filter(sky, 26), .02)) * sky
    s = ramp(top, t) * (1 + clouds * (2.4 - flat))[..., None]
    if stars:
        dots = np.zeros((H, W)); n = 120; px = rng.integers(578, 1064, n); py = rng.integers(110, 330, n); dots[py, px] = rng.uniform(.35, 1, n) ** 1.6
        s = s + (np.clip(blur(dots, .55) * 3.4, 0, 1) * np.clip((330 - yy) / 160, 0, 1))[..., None] * np.array([.95, .97, 1])
    if moon:
        d = np.hypot(xx - 884, yy - 172); e = np.hypot(xx - 899, yy - 163); m = np.clip(27 - d, 0, 1) * np.clip(e - 23, 0, 1)
        s = s * (1 - m[..., None]) + m[..., None] * np.array([1, .98, .90]) + (np.exp(-(d / 60) ** 2) * .16)[..., None] * np.array([.8, .85, 1])
    g = r * garden; g = g * (1 - haze) + haze * ramp(top, np.ones_like(t))
    lit = warm[..., None]; g = g * (1 - lit) + r * lit * (1 if day < .5 else .55 + .0)
    out = g * (1 - sky[..., None]) + s * sky[..., None]
    k = glow[..., None]; wall = r * (np.array(inside) * (1 + day * .9 * near[..., None]) + day * .16)
    wall = wall * (1 - k) + r * k
    p = pane[..., None]
    return np.clip(wall * (1 - p) + out * p, 0, 1)

hours = {
    'sunset': room,
    'morning': hour('morning', [(0, (120, 165, 205)), (.55, (214, 200, 190)), (1, (255, 214, 150))], (1.12, 1.07, 1.02), (1.35, 1.28, 1.05), .45),
    'day': hour('day', [(0, (58, 140, 222)), (.6, (128, 194, 240)), (1, (205, 232, 246))], (1.22, 1.22, 1.24), (1.5, 1.75, 1.45), .75),
    'night': hour('night', [(0, (10, 14, 42)), (.6, (24, 32, 78)), (1, (52, 54, 104))], (.62, .62, .74), (.34, .40, .62), 0, stars=True, moon=True, flat=1.6),
    'rain': hour('rain', [(0, (44, 52, 72)), (.6, (74, 84, 106)), (1, (112, 116, 132))], (.74, .76, .84), (.50, .58, .70), 0, haze=.10, flat=.8),
}
for name, r in hours.items():
    # White paper there, in the light of the hour: a poster is laid over it.
    light = {'sunset': (.80, .72, .80), 'morning': (.94, .88, .84), 'day': (1, .98, .97), 'night': (.46, .43, .60), 'rain': (.60, .60, .70)}[name]
    shade = (.94 + .10 * np.clip((yy - 181) / 217, 0, 1) - .06 * np.clip((523 - xx) / 128, 0, 1))[..., None]
    r = r * (1 - paper[..., None]) + np.array(light) * shade * paper[..., None]
    r = r * (1 - glass[..., None]) + shown * glass[..., None] + halo * (1 - glass[..., None]) * .55
    im = Image.fromarray((np.clip(r, 0, 1) * 255).round().astype('uint8')); im.save(f'{OUT}/{name}.webp', quality=90, method=6)
    Image.fromarray((np.clip(blur(np.asarray(im.resize((384, 216), Image.BOX)).astype(float), 5), 0, 255)).round().astype('uint8')).save(f'{OUT}/{name}_soft.webp', quality=88, method=6)

# ---- The cloth on the board: where a flag is laid, 128 by 104 from (1530, 166).
X, Y, w, h = 1530, 166, 128, 104; c = room[Y:Y + h, X:X + w]; cloth = np.clip((c[..., 2] / np.maximum(c[..., 0], .01) - .42) / .12, 0, 1)
edge = poly([(1537.2, 175.4), (1560, 178.6), (1592, 182.4), (1620, 182.6), (1647.8, 180.6), (1645.8, 259), (1600, 261.4), (1570, 259.4), (1538.4, 255)])[Y:Y + h, X:X + w]
pins = np.zeros((h, w)); 
for px, py, q in ((1547.4, 178.6, 3.6), (1642.4, 182.8, 3.4)): pins = np.maximum(pins, np.clip(q + .5 - np.hypot(xx - px, yy - py), 0, 1)[Y:Y + h, X:X + w])
Image.fromarray(np.dstack([np.full((h, w, 3), 255, 'uint8'), (np.clip(edge * (1 - pins), 0, 1) * 255).round().astype('uint8')])).save(OUT + '/cloth.png', optimize=True)
