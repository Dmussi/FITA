"""Where the headband is on the plush Cappy of each room and on the Cappy with
the board, and which colors each flag gives it.

    python3 tools/decor/band.py

Writes flags/colors.txt, a band.png for each room and flags/board.png. In those,
alpha says how much of a pixel is headband and red where across it that is: 0 at
its upper edge, 255 at its lower. Decor.kt knows the boxes from the names."""
import glob, os
import numpy as np
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__)); A = os.path.join(HERE, '../../app/src/main/assets'); R = os.path.join(HERE, '../../app/src/main/res/drawable-nodpi')
# The room, the box around the headband, and its three lines: upper edge, where the stripes meet, lower edge.
ROOMS = {
    'bedroom': (1430, 448, 72, 48, [(9.5, 12.5), (11, 10.2), (20, 9.8), (30, 11.2), (40, 15.5), (50, 21), (60, 28.5), (64.5, 33)], [(9.5, 13), (20, 13.5), (30, 15.8), (40, 20.5), (50, 26.5), (60, 34.5), (64.5, 38)], [(5, 16.5), (10, 17.5), (20, 19.8), (30, 23), (40, 28.5), (50, 34.5), (60, 40.5), (64.5, 43.5)]),
    'arcade': (1480, 392, 66, 44, [(12, 12), (15, 9.5), (20, 8.3), (30, 8.3), (40, 13), (50, 19.5), (57, 27), (59, 30)], [(12, 12.5), (20, 11.5), (30, 14), (40, 19), (50, 26.5), (59, 33.5)], [(10, 16), (20, 17), (30, 20), (40, 25), (50, 31), (59, 38)]),
    'beach': (1440, 462, 80, 50, [(12, 12), (16, 9), (22, 7.8), (30, 7.8), (40, 10.5), (50, 15), (60, 20.5), (70, 28), (75, 33)], [(12, 12.5), (20, 12), (30, 12.8), (40, 16), (50, 21.5), (60, 28.5), (70, 36.5), (74.5, 39.8)], [(9, 16.5), (15, 17.2), (22, 18.5), (30, 20), (40, 24), (50, 30), (60, 36.5), (70, 43.5), (73.5, 45.5)]),
    'space': (1440, 458, 68, 42, [(11, 11.5), (15, 9), (20, 8.2), (30, 9.5), (40, 14), (50, 19), (57, 23.5), (59, 25)], [(11, 12), (20, 11.8), (30, 14), (40, 18.5), (50, 24), (59, 27.8)], [(9, 15), (20, 16), (30, 19), (40, 23.5), (50, 28.5), (59.5, 33.5)]),
    'video': (1400, 444, 68, 40, [(8, 9.5), (10, 6.8), (20, 6.2), (30, 7.2), (40, 11), (50, 16.5), (60, 24), (63, 28)], [(8, 10), (20, 9.8), (30, 12), (40, 16.5), (50, 23), (60, 29.5), (63.5, 31.8)], [(4.5, 13.5), (10, 14.2), (20, 16), (30, 19.2), (40, 23.8), (50, 29.8), (60, 36), (63.5, 37)]),
    'winter': (1482, 392, 60, 42, [(6, 12), (10, 7.5), (20, 7.2), (28, 8), (35, 11.5), (45, 18), (52, 24.5), (56, 30)], [(6, 12.5), (15, 11.5), (25, 14), (35, 18), (45, 25), (56, 34)], [(5, 15.5), (15, 16), (25, 19), (35, 24), (45, 30.5), (56, 39)]),
}

def rooms():
    for t, (x, y, w, h, top, mid, low) in ROOMS.items():
        S = 8; m = Image.new('L', (w * S, h * S)); ImageDraw.Draw(m).polygon([(a * S, b * S) for a, b in top + low[::-1]], fill=255)
        alpha = np.asarray(m.resize((w, h), Image.BOX))
        q = np.arange(w) + .5; a, b, c = (np.interp(q, *zip(*l)) for l in (top, mid, low)); v = np.arange(h)[:, None] + .5
        at = np.where(v < b, .5 * (v - a) / np.maximum(b - a, .5), .5 + .5 * (v - b) / np.maximum(c - b, .5)).clip(0, 1)
        Image.fromarray(np.dstack([(at * 255).astype('uint8')] * 3 + [alpha])).save(f'{A}/flags/band.png' if t == 'bedroom' else f'{A}/themes/{t}/band.png', optimize=True)

def board():
    i = np.asarray(Image.open(f'{R}/capy_sign.webp').convert('RGBA')).astype(float)[90:270]; p = i[..., :3]; r, g, b = p[..., 0], p[..., 1], p[..., 2]
    kinds = [(np.array(c), at) for c, at in (((62, 168, 52), 0), ((28, 92, 24), 128), ((255, 203, 2), 255))]; dark = np.array((62, 18, 2)); alpha = np.zeros(r.shape); red = np.zeros(r.shape)
    import scipy.ndimage as nd
    for c, at in kinds:
        core = (np.abs(p - c).sum(2) < 60) & (i[..., 3] > 200); lab, n = nd.label(core); size = np.bincount(lab.ravel()); core &= size[lab] > 40
        print('board', at, int(core.sum()), p[core].mean(0).round()); near = nd.binary_dilation(core, iterations=3)
        d = c - dark; k = (((p - dark) @ d) / (d @ d)).clip(0, 1); k = np.where(core, 1, np.where(near, k, 0)) * (i[..., 3] > 60)
        red = np.where(k > alpha, at, red); alpha = np.maximum(alpha, k)
    ys, xs = np.where(alpha > .1); print('board box', xs.min(), xs.max(), ys.min() + 90, ys.max() + 90)
    Image.fromarray(np.dstack([red.astype('uint8')] * 3 + [(alpha * 255).astype('uint8')])).save(f'{A}/flags/board.png', optimize=True)

def colors(p):
    i = np.asarray(Image.open(p).convert('RGB')).astype(int); q = i.reshape(-1, 3); left = np.ones(len(q), bool); found = []
    while left.sum() > len(q) * .05 and len(found) < 9:
        keys = (q[left] // 24); u, n = np.unique(keys, axis=0, return_counts=True); c = np.median(q[left][(keys == u[n.argmax()]).all(1)], axis=0)
        for _ in range(2): c = np.median(q[left & (np.abs(q - c).sum(1) < 80)], axis=0)
        mine = left & (np.abs(q - c).sum(1) < 95); found.append((mine.mean(), c, mine)); left &= ~mine
    found = sorted([f for f in found if f[0] >= .045], key=lambda f: -f[0])[:3]; h, w = i.shape[:2]
    # In the flag's own order: down it when its stripes lie, across it when they stand.
    lie = np.mean([np.abs(np.diff(i, axis=0)).sum(), 0]) >= np.mean([np.abs(np.diff(i, axis=1)).sum(), 0])
    def place(f): y, x = np.where(f[2].reshape(h, w)); return y.mean() / h if lie else x.mean() / w
    return ['%02x%02x%02x' % tuple(int(v) for v in f[1]) for f in sorted(found, key=place)]

if __name__ == '__main__':
    rooms(); board()
    with open(f'{A}/flags/colors.txt', 'w') as out:
        for p in sorted(glob.glob(f'{A}/flags/??*.webp')): out.write(os.path.basename(p)[:-5] + '\t' + ' '.join(colors(p)) + '\n')
