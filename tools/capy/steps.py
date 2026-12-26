"""Cappy's walk and run, made out of her side view.

The sheet's own frames never put the other leg in front, so in any order she
only shuffles. Here her side view is taken apart into a body, an arm and a leg,
and put together again step by step: a foot lands, stays where it is while she
goes over it, pushes off and swings forward, and the arms go the other way.
"""
import math
from pathlib import Path
import cv2
import numpy as np
from PIL import Image
from scipy import ndimage as nd

ART = Path(__file__).resolve().parents[2] / "art/capy"
UP = 4                       # worked at this many times the size
GROUND, HIP, SHOULDER = 197, (62, 150), (66, 106)
FAR_HIP, FAR_SHOULDER = (60, 150), (76, 108)
HIGH = 8                     # her legs a little longer than drawn, or the steps wouldn't be seen
W, H, OX, OY = 220, 260, 44, 40   # room around her, before enlarging

def side():
    a = np.array(Image.open(ART / "sheet.png").convert("RGBA"))[362:567, 323:455]
    lab, n = nd.label(a[..., 3] > 90); size = nd.sum(np.ones_like(lab), lab, range(1, n + 1))
    a[~nd.binary_dilation(nd.binary_fill_holes(lab == 1 + int(np.argmax(size))), iterations=1)] = 0
    a[201:] = 0
    # The shadow painted under her: neither fur nor outline, and see-through.
    y, x = np.mgrid[0:a.shape[0], 0:a.shape[1]]
    a[(y > 188) & ((x < 20) | (x > 99))] = 0
    a[(y > 185) & (a[..., 3] < 200)] = 0
    return a

def big(a):
    f = a.astype("f4"); f[..., :3] *= f[..., 3:] / 255
    f = cv2.resize(f, None, fx=UP, fy=UP, interpolation=cv2.INTER_CUBIC).clip(0, 255)
    f[..., :3] = np.minimum(f[..., :3], f[..., 3:]); return f   # colours times how solid

def inside(points, shape, soft):
    m = np.zeros(shape[:2], "f4"); p = np.array(points, "f4") * UP
    cv2.fillPoly(m, [p.round().astype("i4")], 1.0, cv2.LINE_AA)
    return cv2.GaussianBlur(m, (0, 0), soft * UP) if soft else m

def curve(points, n=60):
    from scipy.interpolate import splprep, splev
    t, _ = splprep(np.array(points, float).T, s=0, k=min(3, len(points) - 1)); return np.array(splev(np.linspace(0, 1, n), t)).T

BELLY = [(9, 157), (17, 166), (32, 174), (52, 178), (72, 176), (87, 170), (95, 162)]
ARM = [(53, 100), (49, 110), (54, 126), (58.5, 138), (59, 150), (64, 156), (74, 160), (85, 157), (92, 148), (92, 136), (88, 118), (82, 104), (76, 98)]

def parts():
    a = side(); f = big(a); s = f.shape
    # The arm: hard at its outline, melting into the fur at the shoulder.
    y = np.mgrid[0:s[0], 0:s[1]][0] / UP
    arm = f * (inside(curve(ARM + ARM[:1], 200), s, .3) * np.clip((y - 97) / 12, 0, 1))[..., None]
    # What is behind it: fur from around, with the grain of the fur beside it.
    hole = cv2.dilate((inside(curve(ARM + ARM[:1], 200), s, 0) > .1).astype("u1"), np.ones((5 * UP,) * 2))
    hole = np.maximum(hole, (inside([(56, 146), (57, 160), (66, 169), (84, 168), (94, 158), (95, 140)], s, 0) > .5).astype('u1'))
    hole[:int(103 * UP)] = 0
    # Its shadow stays out: the colour is the fur's beside it, row by row.
    around = np.stack([np.median(np.concatenate([a[v, 22:42, :3], a[v, 97:101, :3]]).astype("f4"), 0) for v in range(100, 172)])
    around = cv2.GaussianBlur(around[:, None], (0, 0), 6)[:, 0]
    small = a[..., :3].astype("f4").copy(); small[100:172] = around[:, None]
    grain = a[..., :3].astype("f4") - cv2.GaussianBlur(a[..., :3].astype("f4"), (0, 0), 3)
    fine = np.concatenate([grain[100:136, 18:44], grain[100:136, 18:44][:, ::-1]], 1) * .7; fine = np.tile(np.concatenate([fine, fine[::-1]]), (3, 3, 1))[:a.shape[0], :a.shape[1]]
    laid = np.zeros_like(grain); laid[100:170, 48:98] = fine[100:170, 48:98]
    small = (small + cv2.GaussianBlur(laid, (0, 0), .4) * .8).clip(0, 255)
    fill = cv2.resize(small, (s[1], s[0]), interpolation=cv2.INTER_CUBIC).clip(0, 255)
    m = cv2.GaussianBlur(hole.astype("f4"), (0, 0), 2 * UP)[..., None]
    body = f.copy(); body[..., :3] = f[..., :3] * (1 - m) + fill * m * f[..., 3:] / 255
    # The body ends in a round belly, with the outline carried on under it.
    edge = curve(BELLY, 120)
    keep = inside(list(edge[::-1]) + [(-5, 150), (-5, -5), (140, -5), (140, 150)], s, .25)[..., None]
    # Fur over the lines and the brown of the legs that were there.
    fine = cv2.resize(fine, (s[1], s[0]), interpolation=cv2.INTER_CUBIC)
    under = np.zeros(s[:2], "f4"); cv2.fillPoly(under, [(np.concatenate([edge, [(88, 160), (60, 163), (30, 158), (18, 156)]]) * UP).round().astype("i4")], 1.0)
    under = cv2.GaussianBlur(under, (0, 0), 1.5 * UP)[..., None]
    fur = np.array([214, 116, 30], "f4") + fine * .8
    body[..., :3] = body[..., :3] * (1 - under) + fur * under; body[..., 3:] = np.maximum(body[..., 3:], under * 255)
    body *= keep
    # A little darker towards the belly, as in the drawing.
    line = np.zeros(s[:2], "f4"); cv2.polylines(line, [(edge * UP).round().astype("i4")], False, 1.0, int(2.6 * UP), cv2.LINE_AA)
    body = body * (1 - line[..., None]); body[..., 3] += line * 255; body[..., :3] += line[..., None] * np.array([16, 9, 6], "f4")
    # The leg: her near foot, and a thigh that goes up behind the belly.
    mask = inside([(47.5, 172), (47.5, 190), (49.5, 196), (54, 200.5), (100.5, 200.5), (100.5, 180), (90, 178), (88, 172)], s, .2)
    leg = f * mask[..., None]
    # A round heel, with its outline.
    heel = np.zeros(s[:2], "f4"); cv2.polylines(heel, [(curve([(48.6, 180), (48.8, 190), (51, 195.5), (56, 198.6), (64, 199)]) * UP).round().astype("i4")], False, 1.0, int(2.4 * UP), cv2.LINE_AA)
    leg = leg * (1 - heel[..., None]); leg[..., 3] += heel * 255; leg[..., :3] += heel[..., None] * np.array([16, 9, 6], "f4")
    def thigh(points):
        m = np.zeros(s[:2], "f4"); cv2.fillPoly(m, [(curve(points, 80) * UP).round().astype("i4")], 1.0, cv2.LINE_AA)
        rim = cv2.dilate(m, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(5.2 * UP),) * 2))
        gy = np.clip((y - 172) / 14, 0, 1)[..., None]
        skin = np.array([222, 122, 32], "f4") * (1 - gy) + np.array([134, 74, 46], "f4") * gy + fine * .8 * (1 - gy)
        t = np.zeros(s, "f4"); t[..., 3] = rim * 255; t[..., :3] = np.array([16, 9, 6], "f4") * rim[..., None]
        t[..., :3] = t[..., :3] * (1 - m[..., None]) + skin.clip(0, 255) * m[..., None]; return t
    low = np.clip((y - 181) / 4, 0, 1)[..., None]                  # the drawn foot from here down
    t = thigh([(50, 190), (49, 176), (44, 160), (44, 142), (62, 130), (82, 142), (88, 160), (87, 176), (88, 188)]) * (1 - low) + leg * low
    # The near one is one with her body: its lines and its fur fade upwards.
    near = t * np.clip((y - 157) / 16, 0, 1)[..., None]
    return body, arm, near, t

def placed(p, pivot, turn, dx=0., dy=0., shade=1.):
    """[p] turned about [pivot] (degrees, a foot goes forward), in the large room."""
    m = cv2.getRotationMatrix2D((pivot[0] * UP, pivot[1] * UP), turn, 1.0); m[0, 2] += (dx + OX) * UP; m[1, 2] += (dy + OY) * UP
    out = cv2.warpAffine(p, m, (W * UP, H * UP), flags=cv2.INTER_LINEAR); out[..., :3] *= shade; return out

def over(a, b): return a * (1 - b[..., 3:] / 255) + b

def frame(all_, t, stride, lift, swing, lean, bob, hop, stance):
    body, arm, near, far = all_
    down = GROUND - HIP[1] + HIGH
    def pose(p):
        """Where a foot is, forward and up."""
        p %= 1
        if p < stance: return stride * (1 - 2 * p / stance), 0.
        v = (p - stance) / (1 - stance); e = v * v * (3 - 2 * v)
        return stride * (2 * e - 1), lift * math.sin(math.pi * v) ** .8
    def a_leg(leg, p, hip, shade, back):
        x, high = pose(p); turn = math.degrees(math.asin(max(-.9, min(.9, x / down))))
        if high > 0 and x < 0: turn -= 12 * math.sin(math.pi * min(1, high / lift)) * (1 if hop == 0 else 2)  # the heel follows
        g = placed(leg, HIP, turn, hip[0] - HIP[0], -HIGH, shade)
        # Its sole on the ground, or as high over it as the step is.
        low = np.nonzero(g[..., 3].max(1) > 128)[0].max() / UP - OY
        move = np.float32([[1, 0, 0], [0, 1, (GROUND - back - high - hop_now - low) * UP]])
        return cv2.warpAffine(g, move, (W * UP, H * UP))
    hop_now = hop * max(0., math.sin(4 * math.pi * (t - stance)) ) if hop else 0.
    rise = HIGH + bob * -math.cos(4 * math.pi * (t - .05)) + hop_now
    sway = -swing * math.cos(2 * math.pi * (t - .03))
    tilt = lean + 1.2 * math.sin(4 * math.pi * t)
    # The body leans about the hips, and the arms go with it.
    turn = math.radians(-tilt); hx, hy = HIP
    def at(p): x, y = p[0] - hx, p[1] - hy; return (x * math.cos(turn) - y * math.sin(turn)) * 1 + hx, x * math.sin(turn) + y * math.cos(turn) + hy
    def limb(pivot, angle, shade):
        q = at((pivot[0], pivot[1])); q = (2 * hx - 0 + (q[0] - 2 * hx), q[1])
        return placed(arm, SHOULDER, angle - tilt, q[0] - SHOULDER[0], q[1] - SHOULDER[1] - rise, shade)
    out = np.zeros((H * UP, W * UP, 4), "f4")
    out = over(out, limb(FAR_SHOULDER, -sway * .7, .82))
    out = over(out, a_leg(far, t + .5, FAR_HIP, .78, 3))
    out = over(out, placed(body, HIP, -tilt, 0, -rise))
    out = over(out, a_leg(near, t, HIP, 1., 0))
    return over(out, limb(SHOULDER, sway, 1.))

def finished(f, cell, feet, tall):
    """In a cell of the sheet, her soles at [feet]."""
    k = tall / (199 + HIGH) / UP
    m = np.float32([[k, 0, cell / 2 - (OX + 62) * UP * k], [0, k, feet - (OY + GROUND + 2) * UP * k]])
    small = cv2.GaussianBlur(f, (0, 0), .5 / k * .75)
    o = cv2.warpAffine(small, m, (cell, cell), flags=cv2.INTER_LINEAR)
    al = np.clip(o[..., 3], 0, 255); o[..., :3] = o[..., :3] / np.maximum(al, 1)[..., None] * 255; o[..., 3] = al
    return Image.fromarray(o.clip(0, 255).astype("u1"))

WALK = dict(stride=25, lift=12, swing=24, lean=0, bob=2.0, hop=0, stance=.58)
RUN = dict(stride=30, lift=22, swing=44, lean=9, bob=1.0, hop=11, stance=.36)

def steps(cell, feet, tall):
    """Sixteen frames of a walk, eight of a run, and standing."""
    p = parts()
    still = dict(WALK, stride=0.01, lift=0, swing=0, bob=0)
    return ([finished(frame(p, i / 16, **WALK), cell, feet, tall) for i in range(16)], [finished(frame(p, i / 8, **RUN), cell, feet, tall) for i in range(8)], finished(frame(p, 0, **still), cell, feet, tall))
