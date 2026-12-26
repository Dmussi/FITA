"""Makes what Cappy's own room needs out of art/capy.

    python3 tools/capy/pet.py

assets/pet.webp: twenty-four poses, twice as big as the shelf's, four in a row on
the same ground. assets/petitems.webp: the things in her room, eight in a row.
The order of both is the one core's Pet.kt gives.
"""
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as nd
from prepare import ART, ROOT, POSES, STRIPS, ALONE, figures, shrink

CELL, FEET, ITEM = 448, 424, 128
BALL = 320, 327  # the football in the picture of her kicking it

def load(name): return np.array(Image.open(ART / f"{name}.png").convert("RGBA"))

def one(a, area, extra=None):
    """The figure in an area, and pieces apart from it bigger than [extra]."""
    x0, x1, y0, y1 = area
    part = a[y0:y1, x0:x1].copy()
    lab, n = nd.label(part[..., 3] > 90); size = nd.sum(np.ones_like(lab), lab, range(1, n + 1))
    big = 1 + int(np.argmax(size)); edge = set(np.unique(np.concatenate([lab[:, 0], lab[:, -1]])))
    keep = [i + 1 for i in range(n) if i + 1 == big or extra and size[i] > extra and i + 1 not in edge]
    mine = nd.binary_fill_holes(np.isin(lab, keep))
    part[~nd.binary_dilation(mine, iterations=1)] = 0
    ys, xs = np.nonzero(mine)
    return part[ys.min():ys.max() + 1, xs.min():xs.max() + 1]

def poses():
    sheet, stickers, assets, alone = map(load, ("sheet", "stickers", "assets", "activities"))
    name, area, _, tall = STRIPS[-1]
    wave = [c for _, c in figures(sheet, area, 15000)][POSES[2]]
    act = [(one(alone, b, 150 if i in (2, 5) else 5000), k * 2) for i, (b, k) in enumerate(ALONE)]
    all = [
        (one(assets, (18, 192, 236, 506)), 1.62), (wave, 1.85), act[0], act[1],            # standing, waving, melon, drink
        act[2], act[3], act[4], act[5],                                                   # bath, football, a game, asleep
        act[6], act[7], (one(stickers, (815, 1002, 90, 338)), 1.42), (one(stickers, (552, 800, 38, 322)), 1.24),  # ball, sun, loved, hurray
        (one(assets, (672, 836, 250, 500)), 1.68), (one(stickers, (1036, 1226, 62, 338)), 1.30),  # thumbs up, wondering
        (one(assets, (16, 190, 524, 726)), 1.75), (one(stickers, (322, 542, 88, 332)), 1.42),      # hugging a heart, sitting
    ]
    # Celebrations and outfits, all of one size so she never grows with a hat.
    party = load("party")
    all += [(one(party, b), 1.18) for b in ((60, 360, 20, 355), (398, 692, 12, 335), (768, 1035, 18, 355), (1134, 1412, 2, 355),  # a trophy, a jump, a dance, a party
        (64, 320, 375, 716), (384, 702, 352, 716), (770, 1028, 368, 716), (1106, 1420, 367, 716))]                             # a medal, a crown, headphones, a wizard
    out = Image.new("RGBA", (CELL * 4, CELL * 6))
    for i, (cut, k) in enumerate(all):
        im = shrink(cut, min(k, (CELL - 6) / cut.shape[1], (FEET - 4) / cut.shape[0])); print("pose", i, im.size, round(k, 2))
        out.paste(im, (i % 4 * CELL + (CELL - im.width) // 2, i // 4 * CELL + FEET - im.height))
    return out

def dark(a, area):
    """From the pack, which has a ground: everything reached from the edge without crossing an outline."""
    x0, x1, y0, y1 = area
    part = a[y0:y1, x0:x1].copy(); rgb = part[..., :3].astype(int)
    ground = (rgb.max(2) > 26) & (rgb.max(2) < 82) & (rgb.max(2) - rgb.min(2) < 34)
    lab, n = nd.label(ground); edge = np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])); edge = edge[edge > 0]
    mine = ~np.isin(lab, edge); mine = nd.binary_opening(mine, iterations=2)
    lab, n = nd.label(mine); mine = nd.binary_fill_holes(lab == 1 + int(np.argmax(nd.sum(mine, lab, range(1, n + 1)))))
    part[..., 3] = (nd.gaussian_filter(mine.astype("f4"), .7) * 255).astype("u1")
    ys, xs = np.nonzero(mine)
    return part[ys.min():ys.max() + 1, xs.min():xs.max() + 1]

def drawn(what):
    n = 512; im = Image.new("RGBA", (n, n)); d = ImageDraw.Draw(im); ink = (22, 14, 12, 255)
    if what == "melon":
        for r, c in ((236, ink), (218, (58, 150, 62, 255)), (192, (214, 240, 178, 255)), (176, (240, 74, 72, 255))): d.pieslice((256 - r, 130 - r, 256 + r, 130 + r), 0, 180, fill=c)
        d.rectangle((20, 114, 492, 134), fill=ink)
        for x, y in ((150, 175), (256, 170), (362, 175), (200, 232), (312, 232), (256, 270)): d.ellipse((x - 10, y - 15, x + 10, y + 15), fill=ink)
    else:
        for x, y, r in ((200, 290, 150), (380, 180, 96), (390, 390, 66)):
            d.ellipse((x - r, y - r, x + r, y + r), fill=ink); r -= 15
            d.ellipse((x - r, y - r, x + r, y + r), fill=(150, 214, 250, 255)); d.ellipse((x - r * .62, y - r * .68, x - r * .08, y - r * .2), fill=(255, 255, 255, 255))
    a = np.array(im); ys, xs = np.nonzero(a[..., 3]); return a[ys.min():ys.max() + 1, xs.min():xs.max() + 1]

def items():
    pack, stickers, assets, alone = map(load, ("pack", "stickers", "assets", "activities"))
    kick = one(alone, ALONE[3][0], 5000); y, x = np.mgrid[0:kick.shape[0], 0:kick.shape[1]]
    kick[..., 3] = np.minimum(kick[..., 3], np.clip(74.5 - np.hypot(x - BALL[0], y - BALL[1]), 0, 1) * 255).astype("u1")
    ball = kick[BALL[1] - 75:BALL[1] + 75, max(0, BALL[0] - 75):BALL[0] + 75]
    all = [
        one(stickers, (530, 696, 760, 890)), one(stickers, (966, 1124, 766, 888)), drawn("soap"), dark(pack, (436, 518, 930, 998)),   # bowl, controller, soap, pillow
        one(stickers, (1286, 1354, 644, 712)), drawn("melon"), dark(pack, (488, 542, 842, 920)), dark(pack, (424, 484, 846, 920)),   # heart, melon, drink, popcorn
        dark(pack, (543, 617, 850, 916)), dark(pack, (524, 596, 928, 1000)), ball, one(assets, (1096, 1248, 764, 860)),  # burger, ball, football, red controller
        one(stickers, (1208, 1288, 636, 714)), one(stickers, (703, 830, 760, 888)), one(stickers, (1256, 1387, 748, 892)), one(stickers, (1352, 1426, 648, 718)),  # star, coin, gift, music
    ]
    out = Image.new("RGBA", (ITEM * 8, ITEM * 2))
    for i, cut in enumerate(all):
        im = shrink(cut, (ITEM - 8) / max(cut.shape[:2])); out.paste(im, (i % 8 * ITEM + (ITEM - im.width) // 2, i // 8 * ITEM + (ITEM - im.height) // 2))
    return out

def badges():
    party = load("party")
    for name, b in dict(gold=(78, 284, 756, 1066), silver=(440, 646, 756, 1066), bronze=(801, 1007, 756, 1066), paw=(1116, 1406, 768, 1062)).items():
        cut = one(party, b); im = shrink(cut, 168 / max(cut.shape[:2])); box = Image.new("RGBA", (176, 176))
        box.paste(im, ((176 - im.width) // 2, (176 - im.height) // 2)); box.save(ROOT / f"app/src/main/res/drawable-nodpi/badge_{name}.png")

if __name__ == "__main__":
    badges()
    poses().save(ROOT / "app/src/main/assets/pet.webp", quality=88, alpha_quality=95)
    items().save(ROOT / "app/src/main/assets/petitems.webp", quality=92, alpha_quality=100)
