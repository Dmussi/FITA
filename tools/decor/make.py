"""The flags for the wall, and how light and folds lie on the one in the painting.

    python3 tools/decor/make.py /path/to/flag-icons      (npm pack flag-icons, MIT)

Writes assets/flags/*.webp, flags/names.txt and flags/cloth.png, and says what
Decor.kt needs to know of the light in each room."""
import io, json, os, sys
import cairosvg, numpy as np, scipy.ndimage as nd
from PIL import Image, ImageDraw
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets'); F = sys.argv[1]
ROOMS = {'sunset': 'bedroom', 'morning': 'rooms/morning', 'day': 'rooms/day', 'night': 'rooms/night', 'rain': 'rooms/rain'}
img = {r: np.asarray(Image.open(f'{A}/{p}.webp').convert('RGB')).astype(float) for r, p in ROOMS.items()}
# The flag in the painting: its corners, the pins that hold it, and the box around it.
QUAD = [(1544.8, 197.3), (1652.8, 211.7), (1648.4, 292.0), (1540.0, 279.0)]; PINS = [(1547.1, 202.1, 2.9), (1649.6, 216.0, 2.7), (1543.1, 274.8, 3.3)]
X, Y, W, H = 1536, 192, 120, 104; Z = 4

d = img['day'][Y:Y + H, X:X + W]; r, g, b = d[..., 0], d[..., 1], d[..., 2]
quad = Image.new('L', (W * Z, H * Z)); D = ImageDraw.Draw(quad); D.polygon([((x - X + .0) * Z, (y - Y) * Z) for x, y in QUAD], fill=255)
inside = np.asarray(quad.resize((W, H), Image.BOX)).astype(float) / 255
green = (g > r * 1.35) & (g > b * 1.4) & (nd.minimum_filter(inside, 5) > .99)
lum = d.mean(2); w = nd.binary_erosion(green, iterations=1).astype(float)
# Folds are read off the green cloth, and carried on under the yellow.
near = nd.gaussian_filter(lum * w, 1.0) / np.maximum(nd.gaussian_filter(w, 1.0), 1e-6); far = nd.gaussian_filter(lum * w, 9) / np.maximum(nd.gaussian_filter(w, 9), 1e-6)
k = np.clip(nd.gaussian_filter(w, 2.0) * 1.4, 0, 1); fold = near * k + far * (1 - k); fold = fold / np.median(fold[inside > .9]); fold = np.clip(1 + (fold - 1) * .8, .66, 1.18) / 1.18
D = ImageDraw.Draw(quad)
for x, y, q in PINS: D.ellipse([(x - X - q) * Z, (y - Y - q) * Z, (x - X + q) * Z, (y - Y + q) * Z], fill=0)
mask = np.asarray(quad.resize((W, H), Image.BOX))
Image.fromarray(np.dstack([(fold * 255).round().astype('uint8')] * 3 + [mask])).save(f'{A}/flags/cloth.png', optimize=True)

for n, i in img.items():
    white = np.percentile(i[228:246, 1576:1600].reshape(-1, 3), 97, axis=0); rocket = np.percentile(i[256:282, 340:376].reshape(-1, 3), 98.5, axis=0)
    print(n, 'flag', (white / 255 * 1.12).round(2), 'poster', (rocket / 255).round(2))

keep = []
for c in json.load(open(F + '/country.json')):
    if not (c.get('iso') or c['code'] in ('gb-eng', 'gb-sct', 'gb-wls', 'gb-nir', 'xk')): continue
    if c['code'] in ('bv', 'hm', 'mf', 'um', 'sj', 'aq'): continue   # No flag of their own.
    p = Image.open(io.BytesIO(cairosvg.svg2png(url=f"{F}/flags/4x3/{c['code']}.svg", output_width=640, output_height=480))).convert('RGB').resize((240, 180), Image.LANCZOS)
    p.save(f"{A}/flags/{c['code']}.webp", quality=84, method=6); keep.append((c['name'], c['code']))
open(f'{A}/flags/names.txt', 'w').write(''.join(f'{c}\t{n}\n' for n, c in sorted(keep, key=lambda t: t[0].lower())))
print(len(keep), 'flags')
