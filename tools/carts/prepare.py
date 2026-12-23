"""Turns art/carts into the app's cartridges.

    python3 tools/carts/prepare.py

Writes app/src/main/assets/carts/<system>.webp and core's Skins.kt, with the
outline and the label's place traced from each picture.
"""
from pathlib import Path
import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/carts"
# The plastic for a grey picture; None keeps the picture's own colours.
TINT = {"nds": 0x3A3C42, "3ds": 0xDCDEE3, "n64": 0x8B8E94, "switch": 0x303238, "psp": 0xDADDE2}
DISCS = {"psx", "dreamcast", "gc", "ps2", "wii"}

def outline(mask, eps):
    found, _ = cv2.findContours(mask.astype("u1"), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    c = cv2.approxPolyDP(max(found, key=cv2.contourArea), eps, True)[:, 0, :].astype("f8")
    h, w = mask.shape
    pts = np.stack([(c[:, 0] + .5) / w - .5, .5 - (c[:, 1] + .5) / h], 1)
    area = np.sum(pts[:, 0] * np.roll(pts[:, 1], -1) - np.roll(pts[:, 0], -1) * pts[:, 1])
    return pts if area > 0 else pts[::-1]   # anticlockwise, y up

def numbers(pts): return ", ".join(f"{v:.4f}f" for v in pts.reshape(-1))

OUT.mkdir(parents=True, exist_ok=True)
for old in OUT.glob("*.webp"): old.unlink()
rows = []
for path in sorted((ROOT / "art/carts").glob("*.png")):
    name = path.stem
    a = np.array(Image.open(path).convert("RGBA"))
    ys, xs = np.where(a[..., 3] > 128); a = a[ys.min():ys.max() + 1, xs.min():xs.max() + 1]
    h, w = a.shape[:2]
    if name in TINT:
        g = a[..., :3].mean(-1, keepdims=True) / 128.0
        c = np.array([TINT[name] >> 16 & 255, TINT[name] >> 8 & 255, TINT[name] & 255], "f4")
        lit = np.where(g <= 1, c * g, c + (255 - c) * (g - 1) * .75)
        a = np.dstack([lit.clip(0, 255), a[..., 3]]).astype("u1")
    if name in DISCS:
        # Where the printed face begins, out from the hub.
        ring = a[h // 2, w // 2:, 0].astype(int); solid = np.where(a[h // 2, w // 2:, 3] > 128)[0]
        flat = np.where(np.abs(ring - 128) <= 2)[0]; run = next(i for i in flat if np.all(np.abs(ring[i:i + 40] - 128) <= 2))
        rows.append(f'        "{name}" to Skin({w / h:.4f}f, hub = {run / (w / 2):.4f}f, hole = {solid[0] / (w / 2):.4f}f),')
    else:
        src = np.array(Image.open(path).convert("L"))[ys.min():ys.max() + 1, xs.min():xs.max() + 1]
        if name == "psp":
            t = np.linspace(0, 2 * np.pi, 48, endpoint=False); r = .447 * w
            well = np.stack([np.cos(t) * r / w, .5 - (.503 * h) / h + np.sin(t) * r / h], 1)
        else:
            fill = np.zeros((h + 2, w + 2), "u1")
            cv2.floodFill(src.copy(), fill, (w // 2, h // 2), 0, 3, 3, 4 | cv2.FLOODFILL_FIXED_RANGE | cv2.FLOODFILL_MASK_ONLY | (1 << 8))
            m = cv2.morphologyEx(fill[1:-1, 1:-1], cv2.MORPH_CLOSE, np.ones((9, 9), "u1"))
            well = outline(m, 1.6)
        rows.append(f'        "{name}" to Skin({w / h:.4f}f,\n            floatArrayOf({numbers(outline(a[..., 3] > 128, 1.5))}),\n            floatArrayOf({numbers(well)})),')
        print(name, "outline", rows[-1].count("f,"), "label", well.min(0).round(3), well.max(0).round(3))
    im = Image.fromarray(a); im.thumbnail((720, 720), Image.LANCZOS); im.save(OUT / f"{name}.webp", quality=90)
(ROOT / "core/src/main/kotlin/app/mussi/fita/core/Skins.kt").write_text('''package app.mussi.fita.core

/**
 * The shape of each cartridge that has a picture (assets/carts), traced by
 * tools/carts/prepare.py: run it again instead of changing this file.
 * Points run x, y from the middle, one being the whole width or height.
 */
class Skin(val aspect: Float, val outline: FloatArray = floatArrayOf(), val label: FloatArray = floatArrayOf(),
           /** A disc's: where its print and its hole end, of its radius. */
           val hub: Float = 0f, val hole: Float = 0f)

object Skins {
    private val all = mapOf(
''' + "\n".join(rows) + '''
    )
    operator fun get(system: String): Skin? = all[system]
}
''')
