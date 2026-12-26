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
import steps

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
# The row after: single figures from the bigger sheets. Where each one is, and
# its size against the sheet's, so that every head is as big as the standing one's.
SINGLES = [  # playing, asleep, in love, hurray, thumbs up, hugging a cartridge
    ("stickers", (15, 285, 345, 618), .67), ("stickers", (1240, 1520, 155, 326), .74), ("stickers", (815, 1002, 90, 338), .71),
    ("stickers", (552, 800, 38, 322), .62), ("assets", (672, 836, 250, 500), .84), ("assets", (1305, 1496, 258, 500), .84),
    # What floats over her: a heart, and sleep.
    ("stickers", (1286, 1354, 644, 712), 1.0), ("assets", (492, 570, 518, 574), 1.1),
]
# Then the things she does when nobody is about (activities.png).
ALONE = [  # melon, drink, bath, football, a game, a pillow, a ball, the sun
    ((30, 392, 90, 515), .42), ((405, 745, 90, 515), .42), ((752, 1118, 78, 515), .47), ((1120, 1525, 90, 508), .48),
    ((8, 418, 605, 948), .46), ((402, 772, 550, 955), .50), ((775, 1135, 550, 970), .47), ((1122, 1526, 550, 970), .47),
]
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
    out = Image.new("RGBA", (CELL * 8, CELL * (len(STRIPS) + 2)))
    for row, (name, area, ground, tall) in enumerate(STRIPS):
        found = figures(a, area, 2000 if name != "pose" else 15000)
        if name == "pose": found = [found[i] for i in POSES]
        print(name, len(found), [f[1].shape[:2] for f in found])
        k = TALL / tall
        for col, (low, cut) in enumerate(found):
            im = shrink(cut, k)
            solid = np.array(im)[..., 3] > 128
            # In step by the head: legs and arms swing, the head doesn't.
            head = solid[:round(im.height * .45)] if name != "pose" else solid
            middle = round((np.nonzero(head)[1]).mean())
            if name == "walk": middle -= 10
            y = FEET - im.height + 2 - (0 if ground is None else round((ground - low) * k))
            out.paste(im, (col * CELL + CELL // 2 - middle, row * CELL + y))
    for col, (name, area, k) in enumerate(SINGLES):
        x0, x1, y0, y1 = area
        part = np.array(Image.open(ART / f"{name}.png").convert("RGBA"))[y0:y1, x0:x1]
        lab, n = nd.label(part[..., 3] > 90); size = nd.sum(np.ones_like(lab), lab, range(1, n + 1))
        # The figure alone; the letters of her sleep are several pieces.
        mine = lab > 0 if col == 7 else nd.binary_fill_holes(lab == 1 + int(np.argmax(size)))
        part = part.copy(); part[~nd.binary_dilation(mine, iterations=1)] = 0
        ys, xs = np.nonzero(mine); im = shrink(part[ys.min():ys.max() + 1, xs.min():xs.max() + 1], k)
        print("single", col, im.size)
        y = FEET - im.height + 2 if col < 6 else (CELL - im.height) // 2
        out.paste(im, (col * CELL + (CELL - im.width) // 2, len(STRIPS) * CELL + max(2, y)))
    whole = np.array(Image.open(ART / "activities.png").convert("RGBA"))
    for col, ((x0, x1, y0, y1), k) in enumerate(ALONE):
        part = whole[y0:y1, x0:x1].copy()
        lab, n = nd.label(part[..., 3] > 90); size = nd.sum(np.ones_like(lab), lab, range(1, n + 1))
        # Her and what belongs to her, not the lines drawn for movement. Never a
        # piece of the figure next door, which touches this cell's edge.
        edge = set(np.unique(np.concatenate([lab[:, 0], lab[:, -1]]))) - {1 + int(np.argmax(size))}
        keep = [i + 1 for i in range(n) if size[i] > (150 if col in (2, 5) else 5000) and i + 1 not in edge]
        mine = nd.binary_fill_holes(np.isin(lab, keep))
        part[~nd.binary_dilation(mine, iterations=1)] = 0
        ys, xs = np.nonzero(mine); im = shrink(part[ys.min():ys.max() + 1, xs.min():xs.max() + 1], k)
        print("alone", col, im.size)
        out.paste(im, (col * CELL + (CELL - im.width) // 2, 6 * CELL + max(2, FEET - im.height + 2)))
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
    out = sheet(a)
    # Her steps: the sheet's own never change legs. A walk in rows 1 and 2, a run in the last.
    walk, run, still = steps.steps(CELL, FEET, TALL)
    whole = Image.new("RGBA", (out.width, out.height + CELL)); whole.paste(out)
    whole.paste((0, 0, 0, 0), (0, CELL, out.width, CELL * 3))
    for i, f in enumerate(walk): whole.paste(f, (i % 8 * CELL, (1 + i // 8) * CELL))
    for i, f in enumerate(run): whole.paste(f, (i * CELL, 7 * CELL))
    whole.save(ROOT / "app/src/main/assets/capy.webp", quality=92, alpha_quality=100)
    # And larger, for where she is large: the walk, the run, and standing.
    c = 320; walk, run, still = steps.steps(c, 300, 280)
    large = Image.new("RGBA", (c * 8, c * 4))
    for i, f in enumerate(walk + run + [still]): large.paste(f, (i % 8 * c, i // 8 * c))
    large.save(ROOT / "app/src/main/assets/steps.webp", quality=90, alpha_quality=100)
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
