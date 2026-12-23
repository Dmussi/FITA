"""Makes the app's console pictures out of art/consoles.

    python3 tools/consoles/prepare.py

Put a picture there named after its system (snes.png, ps2.png, wii.webp). A
see-through or a plain white background both work. Each one is cut out,
trimmed, and given the shadow it casts where it touches the shelf, following
its own lower edge, so it sits instead of floating.
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/consoles"
EDGE = 720

def cut_out(im):
    a = np.array(im.convert("RGBA")).astype("f4")
    if a[..., 3].min() > 250:
        # White paper, reached from the border: white parts inside stay.
        pale = a[..., :3].min(-1) > 238
        lab, _ = nd.label(pale)
        edge = np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))
        out = np.isin(lab, edge[edge > 0])
        a[..., 3] = nd.gaussian_filter((~nd.binary_dilation(out, iterations=1)).astype("f4"), .8) * 255
    # The console itself: crumbs around it go.
    lab, n = nd.label(a[..., 3] > 40)
    size = nd.sum(np.ones_like(lab), lab, range(1, n + 1))
    keep = nd.binary_dilation(np.isin(lab, [i + 1 for i in range(n) if size[i] > size.max() * .02]), iterations=2)
    a[~keep] = 0
    im = Image.fromarray(a.astype("u1"))
    return im.crop(im.split()[3].point(lambda v: 255 if v > 24 else 0).getbbox())

def seated(im):
    k = EDGE / max(im.size)
    im = im.resize((round(im.width * k), round(im.height * k)), Image.LANCZOS)
    side, below = round(EDGE * .06), round(EDGE * .05)
    w, h = im.width + 2 * side, im.height + below
    canvas = np.zeros((h, w, 4), "f4")
    canvas[:im.height, side:side + im.width] = np.array(im)
    solid = canvas[..., 3] / 255
    # The lower edge, column by column, carried on past both ends.
    has = (solid > .5).any(0)
    low = np.where(has, h - 1 - np.argmax((solid > .5)[::-1], 0), 0).astype("f4")
    xs = np.arange(w)
    low = nd.gaussian_filter1d(np.interp(xs, xs[has], low[has]), EDGE * .006)
    y = np.arange(h)[:, None]
    near = np.clip((y - (low - EDGE * .055)) / (EDGE * .045), 0, 1)
    def cast(down, blur): return nd.gaussian_filter(nd.shift(solid, (down * EDGE, 0), order=1), blur * EDGE)
    dark = np.maximum(cast(.008, .006) * .95, cast(.026, .020) * .80) * near
    dark *= np.clip((h - y) / (EDGE * .02), 0, 1)
    alpha = solid + dark * (1 - solid)
    rgb = canvas[..., :3] * (solid / np.maximum(alpha, 1e-4))[..., None]
    return Image.fromarray(np.dstack([rgb, alpha * 255]).clip(0, 255).astype("u1"))

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.webp"): old.unlink()
    for path in sorted(p for p in (ROOT / "art/consoles").iterdir() if p.suffix != ".md"):
        im = seated(cut_out(Image.open(path)))
        im.save(OUT / f"{path.stem}.webp", quality=90)
        print(path.name, im.size)
