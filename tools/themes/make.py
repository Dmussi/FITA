"""Makes the themes' pictures, each from one painting (<theme>/room.png, by Diego with ChatGPT).

    python3 tools/themes/make.py [theme ...]        (the Arcade has its own: arcade.py)

A painting is the sunset. The other hours are the same painting in another
light: another sky behind the glass, and less or more of the day in the room.
What glows by itself, lamps and fire, stays as it is. Places are in pixels."""
import json, os, sys
import numpy as np, scipy.ndimage as nd
from PIL import Image, ImageDraw
D = os.path.dirname(os.path.abspath(__file__)); ASSETS = D + '/../../app/src/main/assets'; W, H = 1672, 941
yy, xx = np.mgrid[0:H, 0:W].astype(float)
def poly(points, k=4):
    m = Image.new('L', (W * k, H * k)); ImageDraw.Draw(m).polygon([(x * k, y * k) for x, y in points], fill=255); return np.asarray(m.resize((W, H), Image.BOX)).astype(float) / 255
def rect(a, b, c, d, r=0, k=4):
    m = Image.new('L', (W * k, H * k)); ImageDraw.Draw(m).rounded_rectangle((a * k, b * k, c * k - 1, d * k - 1), r * k, fill=255); return np.asarray(m.resize((W, H), Image.BOX)).astype(float) / 255
def blur(a, s): return nd.gaussian_filter(a, (s, s, 0) if a.ndim == 3 else s)
def ramp(stops, t):
    t = np.clip(t, 0, 1); at = [s for s, _ in stops]; return np.stack([np.interp(t, at, [c[i] / 255 for _, c in stops]) for i in range(3)], -1)
def step(a, b, x): return np.clip((x - a) / (b - a), 0, 1)

SKY = {
    'morning': [(0, (120, 165, 205)), (.55, (214, 200, 190)), (1, (255, 214, 150))], 'day': [(0, (58, 140, 222)), (.6, (128, 194, 240)), (1, (205, 232, 246))],
    'night': [(0, (10, 14, 42)), (.6, (24, 32, 78)), (1, (52, 54, 104))], 'rain': [(0, (44, 52, 72)), (.6, (74, 84, 106)), (1, (112, 116, 132))]}

THEMES = {
    'beach': dict(name='Beach House', shelf='Oak', color='Mint', hang='surf', light=[1.03, 1.0, .97],
        poster=(304, 152.5, 455, 388), screen=(1096.5, 318, 1374, 534), art=('drive', .30), lamp=[1584, 400],
        panes=[(587, 49, 821.5, 507, 0), (845, 49, 1087, 507, 0)], rain=[[587, 49, 821, 507], [845, 49, 1066, 507]], front=[(1071, 300), (1100, 285), (1100, 600), (1063, 600)],
        horizon=[(587, 404), (765, 404), (782, 350), (1087, 345)], skyend=404,
        flag=[1510, 195, 1651.7, 195, 1650.7, 313.3, 1512.3, 313.3], sag=[7, 3.7], pins=[(1519, 204, 6.2), (1642.3, 204, 6.2)],
        lamps=[(343, 58, 92, 48, 190), (1582, 393, 86, 56, 170), (1585, 525, 56, 68, 120)], paper=(1, .95, .90),
        inside=dict(morning=(1.0, 1.0, 1.02), day=(1.03, 1.06, 1.12), night=(.50, .50, .70), rain=(.70, .72, .82)), into=.10,
        garden=dict(morning=(1.0, 1.12, 1.05), day=(.92, 1.35, 1.30), night=(.26, .33, .55), rain=(.48, .60, .72)), moon=(690, 128), lit=(960, 400)),
    'video': dict(name='Video Store', shelf='Cherry', color='Amber', hang='temple', light=[1.03, .98, .93],
        poster=(322, 142.5, 462, 381), screen=(1066, 287.5, 1324, 485), art=('temple', .52), lamp=[1497, 355],
        panes=[(594, 56, 787, 483, 0), (806, 56, 1028, 483, 0)], rain=[[594, 56, 787, 483], [806, 56, 1028, 483]], front=None,
        horizon=[(594, 376), (720, 372), (790, 352), (870, 344), (922, 328), (945, 300), (1028, 288)], skyend=372, erase=(1172, 494, 1222, 507),
        flag=[1534, 196, 1649, 196, 1648.3, 292.3, 1534.3, 292.3], sag=[5.7, 1], pins=[(1539.7, 202.3, 3.6), (1642, 202.3, 3.6), (1539.7, 286.7, 3.4), (1642, 286.7, 3.4)],
        lamps=[(394, 48, 70, 34, 230), (1258, 48, 70, 34, 230), (1496, 352, 74, 58, 170)], paper=(1, .90, .82),
        inside=dict(morning=(1.08, 1.06, 1.06), day=(1.14, 1.14, 1.18), night=(.74, .72, .82), rain=(.84, .84, .90)), into=.45,
        garden=dict(morning=(1.45, 1.40, 1.15), day=(1.9, 2.15, 1.7), night=(.45, .50, .75), rain=(.72, .80, .92)), moon=(884, 108), lit=(0, 0)),
    'winter': dict(name='Winter Cabin', shelf='Walnut', color='Orange', hang='rain', light=[1.06, .97, .90],
        poster=(394, 181, 522, 398), screen=(1154.5, 276.5, 1336.5, 418), art=('rain', .22), lamp=[1584, 360], fire=[176, 530],
        panes=[(567, 107, 1068.5, 476, 0)], rain=[[567, 107, 1068, 476]], front=None, falls='snow', hours={'rain': 'Snowfall'},
        horizon=[(567, 345), (690, 340), (760, 334), (800, 330), (850, 322), (900, 312), (960, 300), (1000, 292), (1068, 288)], skyend=330, snow=True,
        flag=[1536, 176, 1647.7, 179.3, 1646.7, 258, 1536, 254.7], sag=[5.3, 4.3], pins=[(1541.3, 178, 3.8), (1643, 181.3, 3.8)],
        lamps=[(176, 530, 74, 82, 210), (120, 205, 26, 42, 60), (270, 235, 16, 30, 45), (303, 243, 16, 28, 45), (1583, 357, 64, 46, 150)] + [(x, y, 9, 11, 34) for x, y in
            [(272, 16), (306, 43), (359, 67), (420, 77), (487, 60), (544, 31), (636, 9), (665, 33), (735, 57), (796, 67), (842, 64), (890, 57), (948, 38), (978, 14), (1093, 29), (1144, 60), (1204, 73), (1253, 73), (1306, 60), (1349, 38), (1380, 12), (1501, 47), (1553, 71), (1600, 64), (1638, 43)]], paper=(.98, .88, .78),
        inside=dict(morning=(1.05, 1.04, 1.06), day=(1.10, 1.12, 1.20), night=(.66, .62, .70), rain=(.78, .78, .84)), into=.40,
        garden=dict(morning=(1.55, 1.50, 1.10), day=(1.75, 2.0, 1.45), night=(.46, .56, .72), rain=(.85, 1.0, .86)), moon=(905, 150), lit=(0, 0)),
    'space': dict(name='Space Station', shelf='White', color='Sky', hang='moon', light=[1.0, .98, 1.02],
        poster=(341.5, 198, 485.5, 440.5), screen=(1107.5, 309, 1369, 512), art=('moon', .20), lamp=[1537, 395],
        panes=[(557, 100, 1037.5, 527, 46)], rain=[[557, 100, 1037, 316]], front=None, falls='meteors', hours={'morning': 'Sunrise', 'day': 'Day Side', 'sunset': 'Dusk', 'night': 'Night Side', 'rain': 'Meteor Shower'},
        flag=[1534.3, 224.3, 1649.7, 224.3, 1649, 331.7, 1533.7, 331.7], sag=[6.7, -3.5], pins=[(1540.3, 231.3, 3.8), (1642.3, 231.3, 3.8), (1540.3, 324, 3.8), (1642.3, 324, 3.8)],
        lamps=[(400, 62, 76, 44, 220), (1283, 62, 74, 44, 220), (1537, 393, 74, 52, 170), (227, 390, 26, 42, 110), (82, 152, 62, 58, 50), (84, 293, 56, 46, 50), (1240, 546, 52, 14, 30), (95, 60, 50, 22, 40), (278, 60, 60, 12, 40), (572, 47, 80, 12, 45), (853, 47, 125, 12, 45), (1117, 47, 75, 12, 45), (1390, 58, 45, 10, 40), (1555, 47, 58, 18, 40)], paper=(1, .93, .86),
        inside=dict(morning=(1.05, 1.0, .98), day=(1.0, 1.05, 1.16), night=(.66, .66, .78), rain=(.72, .70, .84)), into=.25),
}

def sky_mask(t, room, lum, pane):
    edge = np.interp(xx, *zip(*t['horizon'])); m = step(.33, .43, lum) * step(0, 4, edge - yy) * pane
    if t.get('snow'):
        # Snow on the pines is as bright as the sky, but bluer and paler.
        r, g, b = room[..., 0], room[..., 1], room[..., 2]; pale = g / np.maximum((r + b) / 2, .01)
        trees = np.maximum(poly([(610, 132), (640, 200), (662, 260), (672, 300), (690, 330), (567, 330), (567, 190), (590, 170)]), poly([(1032, 246), (1068, 262), (1068, 300), (925, 300), (990, 278), (1010, 270)]))
        m = m * (1 - np.clip(blur(((pale > .70) & (b > r * .92)).astype(float), .7) * 1.5, 0, 1) * trees)
    return np.clip(blur(m, .6) * 1.1, 0, 1)

def moon(s, at, r=26):
    x, y = at; d = np.hypot(xx - x, yy - y); e = np.hypot(xx - x - r * .57, yy - y + r * .34); m = np.clip(r + 1 - d, 0, 1) * np.clip(e - r * .87, 0, 1)
    return s * (1 - m[..., None]) + m[..., None] * np.array([1, .98, .90]) + (np.exp(-(d / 60) ** 2) * .16)[..., None] * np.array([.8, .85, 1])
def stars(s, rng, box, n, low):
    dots = np.zeros((H, W)); dots[rng.integers(box[1], box[3], n), rng.integers(box[0], box[2], n)] = rng.uniform(.35, 1, n) ** 1.6
    return s + (np.clip(blur(dots, .55) * 3.4, 0, 1) * step(0, 120, low - yy))[..., None] * np.array([.95, .97, 1])

def outside(t, hour, room, lum, pane, rng):
    s, box = SKY[hour], [int(min(p[0] for p in t['panes'])), int(min(p[1] for p in t['panes'])), int(max(p[2] for p in t['panes'])), t['skyend']]
    sky = sky_mask(t, room, lum, pane); v = (yy - box[1]) / (box[3] - box[1])
    # The painted clouds stay: how much lighter or darker they are than the air about them.
    clouds = (lum - nd.gaussian_filter(lum * sky, 26) / np.maximum(nd.gaussian_filter(sky, 26), .02)) * sky
    air = ramp(s, v) * (1 + clouds * dict(night=.8, rain=1.6).get(hour, 2.4))[..., None]
    if hour == 'night': air = moon(stars(air, rng, box, 130, box[3] - 40), t['moon'])
    g = room * np.array(t['garden'][hour]); grey = (g @ [.3, .59, .11])[..., None]
    if hour == 'day' : g = g * .82 + grey * .18
    if hour in ('rain', 'night'): g = g * .72 + grey * .28 * np.array([.85, .95, 1.25])
    haze = {'rain': .12, 'day': .05}.get(hour, 0); g = g * (1 - haze) + haze * ramp(s, np.ones_like(v))
    # Somebody is home: lit windows stay lit after dark.
    r, b = room[..., 0], room[..., 2]; home = np.clip(blur(step(.30, .48, r - b) * step(.45, .6, lum), .5), 0, 1) * (yy > np.interp(xx, *zip(*t['horizon'])) + 6) * pane
    if t['lit'][0]:
        # The town along the beach: a light here and there.
        x, y = t['lit']; dots = np.zeros((H, W)); n = 420; dots[rng.integers(y - 34, y + 3, n), rng.integers(775, 1064, n)] = rng.uniform(.4, 1, n); town = np.clip(blur(dots, .7) * 4.5, 0, 1) * step(.30, .42, lum) * (yy > 356); home = home * 0
        if hour in ('night', 'rain'): g = g + (town * (1 if hour == 'night' else .6))[..., None] * np.array([1, .78, .42])
    g = g * (1 - home[..., None]) + room * home[..., None] * (.62 if hour == 'day' else 1)
    out = g * (1 - sky[..., None]) + air * sky[..., None]
    if hour == 'rain' and t.get('falls') == 'snow':
        for size, n, a in ((.7, 900, .55), (1.2, 320, .8), (1.9, 90, .9)):
            dots = np.zeros((H, W)); dots[rng.integers(107, 476, n), rng.integers(567, 1068, n)] = 1; f = np.clip(blur(dots, size) * size * size * 6.5, 0, 1) * a; out = out * (1 - f[..., None]) + f[..., None] * np.array([.93, .95, 1])
    return out

def orbit(t, hour, room, lum, pane, rng):
    """The planet below: its line of air is the painted one."""
    a, b, c, d = 557, 100, 1037, 527; line = np.zeros(W)
    for x in range(a, c): col = lum[b + 150:b + 300, x]; line[x] = b + 150 + col.argmax()
    fit = np.polyfit(np.arange(a + 20, c - 20), nd.median_filter(line[a + 20:c - 20], 25), 2); rim = np.polyval(fit, xx); below = step(0, 3, yy - rim); deep = np.clip((yy - rim) / (d - rim), 0, 1)
    up = np.maximum(rim - yy, 0); space = room.copy(); lift = np.clip((lum - .10) / .55, 0, 1)
    dark = ramp([(0, (6, 8, 26)), (1, (12, 16, 48))], (yy - b) / 220)
    far = np.clip(room - blur(room, 5) * 1.15, 0, 1) * 2.2 * step(24, 60, up)[..., None]   # The painted stars.
    if hour == 'morning':
        sun = np.hypot(xx - 905, (yy - np.polyval(fit, 905)) * 1.15); s = dark + far + (np.exp(-up / 16) * .9)[..., None] * np.array([1, .62, .30]) + (np.exp(-up / 60) * .35)[..., None] * np.array([.45, .5, 1])
        g = ramp([(0, (30, 34, 78)), (.35, (112, 82, 118)), (.7, (236, 158, 120)), (1, (255, 226, 190))], lift * (1.25 - .35 * deep)); out = s * (1 - below[..., None]) + g * below[..., None]
        return out + (np.exp(-(sun / 13) ** 2) * 1.2 + np.exp(-sun / 46) * .75 + np.exp(-sun / 150) * .28)[..., None] * np.array([1, .86, .62])
    if hour == 'day':
        s = dark + far * .5 + (np.exp(-up / 9) * 1.0)[..., None] * np.array([.55, .85, 1]) + (np.exp(-up / 38) * .5)[..., None] * np.array([.16, .42, 1])
        g = ramp([(0, (18, 62, 140)), (.30, (38, 108, 190)), (.55, (150, 192, 226)), (1, (255, 255, 255))], np.clip(lift * 1.55, 0, 1)); hazy = np.exp(-(yy - rim) / 34)[..., None] * .75
        g = g * (1 - hazy) + hazy * np.array([.66, .86, 1]); return s * (1 - below[..., None]) + g * below[..., None]
    s = dark * .8 + far * 1.2 + (np.exp(-up / 5) * .55)[..., None] * np.array([.35, .75, .95]) + (np.exp(-up / 26) * .22)[..., None] * np.array([.18, .55, .55])
    g = room * np.array([.20, .25, .42]) * (.9 + .3 * deep)[..., None]
    # Towns under the clouds.
    seeds = np.zeros((H, W)); n = 46; cx = rng.integers(a, c, n); cy = rng.uniform(0, 1, n) ** 1.3
    for x, k in zip(cx, cy):
        y0 = np.polyval(fit, x) + 12 + k * 180; m = rng.integers(6, 34); px = np.clip(x + rng.normal(0, 5 + 16 * k, m), a, c - 1).astype(int); py = np.clip(y0 + rng.normal(0, 1.5 + 6 * k, m), b, d - 1).astype(int); seeds[py, px] = np.maximum(seeds[py, px], rng.uniform(.4, 1, m))
    lights = np.clip(blur(seeds, .7) * 3.2, 0, 1) + blur(seeds, 5) * 2.6; g = g + (lights * (1.15 - lift))[..., None] * np.array([1, .72, .36])
    out = s * (1 - below[..., None]) + g * below[..., None]
    if hour == 'night': return moon(out, (905, 172), 24)
    for x, y, l in ((655, 150, 74), (812, 196, 52), (985, 132, 92), (905, 236, 40)):
        # A few that stand still, for who has the moving ones off.
        q = ((x - xx) * .82 + (yy - y) * .57) ; n = np.abs((x - xx) * -.57 + (yy - y) * .82); along = np.clip(1 - q / l, 0, 1) * (q > 0); out = out + (np.exp(-(n / 1.1) ** 2) * (1 - along) * (q > 0) * (q < l) * .75)[..., None] * np.array([.85, .93, 1])
    return out

def make(id):
    t = THEMES[id]; rng = np.random.default_rng(7); OUT = f'{ASSETS}/themes/{id}'; os.makedirs(OUT, exist_ok=True)
    room = np.asarray(Image.open(f'{D}/{id}/room.png').convert('RGB')).astype(float) / 255
    if 'erase' in t:
        a, b, c, d = t['erase']; m = rect(a, b, c, d, 3); room = room * (1 - m[..., None]) + blur(np.where(m[..., None] > 0, room[(b + d) // 2, a - 12], room), 3) * m[..., None]   # Letters that mean nothing.
    lum = room @ [.3, .59, .11]
    pane = np.max([rect(*p) for p in t['panes']], 0) * (1 - (poly(t['front']) if t.get('front') else 0))
    paper = rect(*t['poster'])
    # The glass as it is painted, and a game of FITA's own on it while nobody plays.
    a, b, c, d = t['screen']; mid = room[int((b + d) / 2), int((a + c) / 2)]; flat = nd.binary_opening(np.abs(room - mid).max(2) < .07, iterations=2); l, _ = nd.label(flat); glass = np.clip(blur(nd.binary_dilation(nd.binary_fill_holes(l == l[int((b + d) / 2), int((a + c) / 2)])).astype(float), .8), 0, 1)
    ia, ib, ic, id_ = int(a) - 3, int(b) - 3, int(c) + 4, int(d) + 4; w, h = ic - ia, id_ - ib; art = Image.open(f"{ASSETS}/posters/{t['art'][0]}.webp").convert('RGB'); tall = int(art.width * h / w); top = int((art.height - tall) * t['art'][1])
    art = np.asarray(art.crop((0, top, art.width, top + tall)).resize((w, h), Image.LANCZOS)).astype(float) / 255
    v, u = np.mgrid[0:h, 0:w]; q = np.stack([u / (w / 2) - 1, v / (h / 2) - 1]); art = art * (.9 + .1 * np.cos(v * np.pi)[..., None]) * (1.04 - .32 * (q ** 4).max(0))[..., None] + (np.exp(-((q[0] + .5) ** 2 + (q[1] + .62) ** 2) * 5) * .07)[..., None]
    shown = np.zeros_like(room); shown[ib:id_, ia:ic] = art; halo = blur(shown * glass[..., None], 26) * .9
    k = np.zeros((H, W))
    for x, y, rx, ry, reach in t['lamps']:
        e = np.sqrt(((xx - x) / rx) ** 2 + ((yy - y) / ry) ** 2); k = 1 - (1 - k) * (1 - np.maximum(step(1.25, .9, e), .72 * np.exp(-(np.maximum(e - 1, 0) * min(rx, ry) / reach * 1.5) ** 2)))
    k = (k * (1 - pane))[..., None]; box = [min(p[0] for p in t['panes']), min(p[1] for p in t['panes']), max(p[2] for p in t['panes']), max(p[3] for p in t['panes'])]
    near = np.exp(-((np.maximum(np.maximum(box[0] - xx, xx - box[2]), 0) / 420) ** 2 + (np.maximum(np.maximum(box[1] - yy, yy - box[3]), 0) / 330) ** 2))
    for hour in ('sunset', 'morning', 'day', 'night', 'rain'):
        inside = np.array(t['inside'].get(hour, (1, 1, 1)))
        if hour == 'sunset': r = room.copy(); light = np.ones_like(room)
        else:
            day = dict(morning=.6, day=1).get(hour, 0) * t['into']; light = inside * (1 + day * near[..., None]); keep = k * (.35 if hour in ('morning', 'day') else 1)
            light = light * (1 - keep) + keep; p = pane[..., None]; r = room * light * (1 - p) + (orbit if id == 'space' else outside)(t, hour, room, lum, pane, rng) * p
        # White paper there, in the light of the hour: a poster is laid over it.
        a, b, c, d = t['poster']; white = np.array(t['paper']) * (.93 + .09 * step(b, d, yy))[..., None] * np.minimum(light, 1.03) * (.93 if hour == 'sunset' else 1); r = r * (1 - paper[..., None]) + np.clip(white, 0, 1) * paper[..., None]
        r = r * (1 - glass[..., None]) + shown * glass[..., None] + halo * (1 - glass[..., None]) * .45
        im = Image.fromarray((np.clip(r, 0, 1) * 255).round().astype('uint8')); im.save(f'{OUT}/{hour}.webp', quality=89, method=6)
        Image.fromarray((np.clip(blur(np.asarray(im.resize((384, 216), Image.BOX)).astype(float), 5), 0, 255)).round().astype('uint8')).save(f'{OUT}/{hour}_soft.webp', quality=88, method=6)
    # The cloth a flag is laid on, with the painted pins over it.
    f = t['flag']; x0 = int(min(f[0::2])) - 8; y0 = int(min(f[1::2])) - 8; x1 = min(W, int(max(f[0::2])) + 9); y1 = int(max(f[1::2])) + 17; e = np.linspace(0, 1, 25); low = 4 * e * (1 - e)
    up = [(f[0] + (f[2] - f[0]) * i, f[1] + (f[3] - f[1]) * i + t['sag'][0] * j) for i, j in zip(e, low)]; down = [(f[6] + (f[4] - f[6]) * i, f[7] + (f[5] - f[7]) * i + t['sag'][1] * j) for i, j in zip(e, low)]
    m = poly(up + down[::-1])
    for px, py, q in t['pins']: m = m * (1 - np.clip(q + .5 - np.hypot(xx - px, yy - py), 0, 1))
    m = (m[y0:y1, x0:x1] * 255).round().astype('uint8'); Image.fromarray(np.dstack([np.full(m.shape + (3,), 255, 'uint8'), m])).save(OUT + '/cloth.png', optimize=True)
    a, b, c, d = t['screen']; p = t['poster']; cx, cy = (f[0] + f[4]) / 2, (f[1] + f[5]) / 2
    o = dict(name=t['name'], screen=[(a + c) / 2, (b + d) / 2, (c - a) / 2, (d - b) / 2], lamp=t['lamp'], window=t['rain'], poster=[p[0], p[1], p[2], p[1], p[2], p[3], p[0], p[3]],
        flag=dict(at=[round(v + (.8 if v > (cx if i % 2 == 0 else cy) else -.8), 1) for i, v in enumerate(f)], sag=t['sag'], cloth=[x0, y0]), light=t['light'], shelf=t['shelf'], color=t['color'], hang=t['hang'])
    for x in ('fire', 'falls', 'hours'):
        if x in t: o[x] = t[x]
    json.dump(o, open(OUT + '/theme.json', 'w'), indent=1); print(id, 'done')

for id in sys.argv[1:] or THEMES: make(id)
