"""Makes the app's capybara and its icon out of art/capy.

    python3 tools/capy/prepare.py

sheet.png is one picture with every pose on it. Each figure is found, cut out
and stood on the same ground in a grid of equal cells: assets/capy.webp. The
rows and their order are the ones core's Capy.kt reads.
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd

ROOT = Path(__file__).resolve().parents[2]
ART, RES = ROOT / "art/capy", ROOT / "app/src/main/res"
CELL, FEET, TALL = 224, 210, 196  # a cell, where the ground is in it, a standing capybara

# Row by row: the strip of the sheet its figures are in (x, x, y, y), the
# ground they stand on, and how tall a standing one is at that strip's size.
# How high a jump goes is up to Capy.kt.
STRIPS = [
    ("idle", (0, 700, 650, 770), None, 104),
    ("walk", (735, 1536, 650, 765), None, 103),
    ("run", (0, 620, 872, 975), 970, 94),
    ("jump", (630, 1100, 870, 985), None, 90),
    ("pose", (640, 1536, 345, 580), None, 212),
]
# From the row of poses: thumbs up, showing a cartridge, waving, playing. The
# one that runs is left out: the run has frames of its own.
POSES = (0, 1, 2, 4)
FACES = ["neutral", "happy", "wink", "excited", "surprised", "thinking", "laughing", "sleeping"]
USED = {"happy", "wink", "excited", "thinking"}  # the others are here when the app wants them

def figures(a, area, least):
    x0, x1, y0, y1 = area
    part = a[y0:y1, x0:x1]
    lab, n = nd.label(part[..., 3] > 90)
    found = []
    for i, s in enumerate(nd.find_objects(lab)):
        mine = lab[s] == i + 1
        if mine.sum() < least or s[1].stop - s[1].start > 260: continue
        grow = 2
        ys = slice(max(0, s[0].start - grow), s[0].stop + grow); xs = slice(max(0, s[1].start - grow), s[1].stop + grow)
        cut = part[ys, xs].copy()
        # Its own outline only: the shadow painted under it stays behind.
        keep = nd.binary_dilation(nd.binary_fill_holes(lab[ys, xs] == i + 1), iterations=1)
        cut[~keep] = 0
        found.append((s[1].start, s[0].stop + y0, cut))
    return [(low, cut) for _, low, cut in sorted(found, key=lambda f: f[0])]

def shrink(cut, k):
    """Resized with its colours weighted by how solid they are: no dark rim."""
    f = cut.astype("f4"); f[..., :3] *= f[..., 3:] / 255
    size = max(1, round(cut.shape[1] * k)), max(1, round(cut.shape[0] * k))
    out = np.dstack([np.array(Image.fromarray(f[..., c]).resize(size, Image.LANCZOS)) for c in range(4)])
    alpha = np.clip(out[..., 3], 0, 255)
    out[..., :3] /= np.maximum(alpha, 1)[..., None] / 255
    return Image.fromarray(np.dstack([out[..., :3], alpha]).clip(0, 255).astype("u1"))

def sheet(a):
    out = Image.new("RGBA", (CELL * 8, CELL * len(STRIPS)))
    for row, (name, area, ground, tall) in enumerate(STRIPS):
        found = figures(a, area, 2000 if name != "pose" else 15000)
        if name == "pose": found = [found[i] for i in POSES]
        print(name, len(found), [f[1].shape[:2] for f in found])
        k = TALL / tall
        for col, (low, cut) in enumerate(found):
            im = shrink(cut, k)
            solid = np.array(im)[..., 3] > 128
            middle = round((np.nonzero(solid)[1]).mean())
            y = FEET - im.height + 2 - (0 if ground is None else round((ground - low) * k))
            out.paste(im, (col * CELL + CELL // 2 - middle, row * CELL + y))
    # The last cell: the soft shadow under its feet.
    y, x = np.mgrid[0:CELL, 0:CELL].astype("f4")
    d = np.hypot((x - CELL / 2) / (CELL * .36), (y - CELL / 2) / (CELL * .36))
    dark = np.zeros((CELL, CELL, 4), "u1"); dark[..., 3] = (np.clip(1 - d, 0, 1) ** 1.4 * 190).astype("u1")
    out.paste(Image.fromarray(dark), (7 * CELL, 4 * CELL))
    return out

def icon():
    """The icon's inside, carried on past its frame: every launcher cuts its
    own shape out of it, and a frame would be cut through."""
    im = Image.open(ART / "icon.png").convert("RGB"); a = np.array(im)
    n = a.shape[0]
    y, x = np.mgrid[0:n, 0:n]
    r, inset = n * .235, n * .044
    q = np.hypot(np.maximum(np.abs(x - n / 2) - (n / 2 - inset - r), 0), np.maximum(np.abs(y - n / 2) - (n / 2 - inset - r), 0))
    pad = n // 4
    out = np.pad(q > r, pad, constant_values=True)
    full = np.pad(a, ((pad, pad), (pad, pad), (0, 0)))
    near = nd.distance_transform_edt(out, return_distances=False, return_indices=True)
    full = full[near[0], near[1]]
    im = Image.fromarray(full)
    # 108 wide with the middle 72 seen, by Android's rule.
    want = (n - 2 * inset) * 1.0 * 108 / 72; m = im.width / 2
    return im.crop((round(m - want / 2), round(m - want / 2), round(m + want / 2), round(m + want / 2))).resize((432, 432), Image.LANCZOS)

if __name__ == "__main__":
    a = np.array(Image.open(ART / "sheet.png").convert("RGBA"))
    sheet(a).save(ROOT / "app/src/main/assets/capy.webp", quality=92, alpha_quality=100)
    face = figures(a, (370, 1536, 70, 215), 9000)
    print("faces", len(face))
    for name, (_, cut) in zip(FACES, face):
        if name not in USED: continue
        im = shrink(cut, 1); box = Image.new("RGBA", (max(im.size),) * 2)
        box.paste(im, ((box.width - im.width) // 2, (box.height - im.height) // 2))
        box.save(RES / f"drawable-nodpi/capy_{name}.png")
    im = Image.open(ART / "mascot.png").convert("RGBA"); im.thumbnail((560, 560), Image.LANCZOS)
    im.save(RES / "drawable-nodpi/capybara.png")
    icon().save(RES / "drawable-nodpi/icon_art.png")
