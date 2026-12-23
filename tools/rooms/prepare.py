"""Diego's bedroom at other times of day, out of the one painting.

    python3 tools/rooms/prepare.py

Writes assets/rooms/<name>.webp and <name>_soft.webp (out of focus, small).
The sky in the window is painted anew behind the tree and the roofs, and the
light in the room follows it. The lamp and the television stay on.
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
base = np.array(Image.open(ASSETS / "bedroom.webp").convert("RGB")).astype("f4") / 255
H, W = base.shape[:2]
Y, X = np.mgrid[0:H, 0:W].astype("f4"); U, V = X / W, Y / H

def smooth(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
def lum(c): return c @ np.array([.3, .59, .11], "f4")
def mix(a, b, t): return a + (b - a) * (t[..., None] if np.ndim(t) == 2 else t)

L = lum(base)
# The glass: two panes. Sky is what is light there; tree, roofs and frame are dark.
def pane(x0, x1, y0, y1, s=.002): return smooth(x0 - s, x0 + s, U) * smooth(x1 + s, x1 - s, U) * smooth(y0 - s, y0 + s, V) * smooth(y1 + s, y1 - s, V)
glass = np.maximum(pane(.3865, .4705, .022, .495), pane(.4795, .5925, .022, .495))
red, green, blue = base[..., 0], base[..., 1], base[..., 2]
# The sky is brighter than anything leafy, and above the hills.
sky = smooth(.17, .30, np.maximum(blue, red * .92)) * glass * smooth(.445, .395, V)
sky *= smooth(-.02, .06, np.maximum(blue - green, red - green * 1.25 + .02))
sky = nd.gaussian_filter(sky, .8)
clouds = L - nd.gaussian_filter(L, 40)
# Light from the lamp and the set keeps its own colour.
def round_(x, y, r): return np.exp(-(((U - x) * W / H) ** 2 + (V - y) ** 2) / r ** 2)
lamp = np.clip(round_(.909, .40, .26), 0, 1); tv = pane(.638, .811, .300, .548, .004); near = np.clip(round_(.7245, .425, .24), 0, 1)

def gradient(stops):
    at = np.clip(V / .42, 0, 1); out = np.zeros((H, W, 3), "f4")
    xs = [s[0] for s in stops]
    for c in range(3): out[..., c] = np.interp(at, xs, [s[1][c] for s in stops])
    return out

def room(stops, cloud, tint, gain, gamma, beam, keep, stars=False, wash=None):
    g = np.power(base, gamma) * np.array(tint, "f4") * gain
    if wash is not None: g = mix(g, lum(g)[..., None] * np.array(wash[1], "f4"), wash[0])
    # Daylight falls in from the window and spreads.
    if beam: g = g + np.array(beam, "f4") * (np.clip(round_(.49, .30, .52), 0, 1) * (.25 + base.mean(2) * 1.6))[..., None]
    g = mix(g, base, np.clip(lamp * keep + near * keep * .55, 0, 1)); g = mix(g, base, tv)
    s = gradient(stops) + clouds[..., None] * np.array(cloud, "f4")
    if stars:
        rng = np.random.default_rng(5); dots = np.zeros((H, W), "f4"); n = 90
        ys, xs = (rng.random(n) * H * .36 + H * .02).astype(int), (rng.random(n) * W * .2 + W * .388).astype(int); dots[ys, xs] = rng.random(n) * .8 + .5
        s += (nd.gaussian_filter(dots, .8) * 5)[..., None] * np.array([.9, .95, 1.1], "f4")
        d = np.hypot((U - .555) * W / H, V - .115); moon = smooth(.036, .033, d) ; bite = smooth(.036, .033, np.hypot((U - .567) * W / H, V - .103))
        s = mix(s, np.array([1, .97, .86], "f4") * np.ones_like(s), np.clip(moon - bite, 0, 1)); s += (np.exp(-(d / .07) ** 2) * .16)[..., None]
    return np.clip(mix(g, np.clip(s, 0, 1), sky), 0, 1)

ROOMS = {
    "morning": room([(0, (.45, .66, .86)), (.55, (.86, .80, .76)), (1, (1., .82, .62))], (.9, .75, .6), (1.16, 1.04, .90), 1.12, .80, (.34, .23, .12), .55),
    "day": room([(0, (.24, .55, .90)), (.6, (.50, .76, .96)), (1, (.80, .91, .98))], (1.1, 1.0, .9), (1.10, 1.08, 1.02), 1.22, .72, (.26, .28, .27), .30),
    "night": room([(0, (.015, .025, .085)), (.7, (.045, .075, .19)), (1, (.09, .13, .27))], (.18, .22, .34), (.52, .62, .98), .74, 1.10, None, .85, stars=True),
    "rain": room([(0, (.17, .22, .28)), (1, (.36, .41, .46))], (.30, .32, .34), (.72, .86, .98), .84, 1.02, (.03, .05, .07), .85, wash=(.25, (.86, 1.0, 1.1))),
}

if __name__ == "__main__":
    out = ASSETS / "rooms"; out.mkdir(exist_ok=True)
    for name, a in ROOMS.items():
        im = Image.fromarray((a * 255 + .5).astype("u1")); im.save(out / f"{name}.webp", quality=84)
        soft = np.dstack([nd.gaussian_filter(a[..., c], 20) for c in range(3)])
        Image.fromarray((soft * 255 + .5).astype("u1")).resize(Image.open(ASSETS / "bedroom_soft.webp").size, Image.LANCZOS).save(out / f"{name}_soft.webp", quality=90)
    sheet = Image.new("RGB", (W * 2, H * 2))
    for i, a in enumerate(ROOMS.values()): sheet.paste(Image.fromarray((a * 255).astype("u1")), (i % 2 * W, i // 2 * H))
    sheet.resize((1800, int(1800 * H / W))).save("/tmp/rooms.jpg", quality=88)
