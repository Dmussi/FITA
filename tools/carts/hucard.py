"""Draws FITA's own HuCard, art/carts/pcengine.png: contacts on top, its label below."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter
import random
K = 2; W, H = 624 * K, 990 * K
im = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
def box(x0, y0, x1, y1, r, fill): d.rounded_rectangle((x0 * W, y0 * H, x1 * W, y1 * H), r * W, fill=fill)
box(0, 0, .9995, .9995, .035, (206, 204, 196, 255)); box(.004, .002, .994, .996, .033, (240, 238, 231, 255))
box(.040, .022, .960, .308, .022, (208, 206, 199, 255)); box(.044, .025, .956, .305, .020, (17, 17, 19, 255))
n = 38
for i in range(n):
    x = .062 + (.876) * i / (n - 1); long = .075 if i in (0, 1, n - 2, n - 1) else .062
    d.rounded_rectangle(((x - .0075) * W, .031 * H, (x + .0075) * W, long * H), .007 * W, fill=(190, 152, 76, 255)); d.line((x * W, .034 * H, x * W, (long - .006) * H), fill=(236, 204, 128, 255), width=3)
box(.0425, .3365, .9575, .9135, .012, (214, 212, 205, 255)); box(.046, .339, .954, .911, .010, (231, 229, 221, 255))
for i in range(5): d.line(((.40 + .012 * i) * W, (.938 + .008 * i) * H, (.60 - .012 * i) * W, (.938 + .008 * i) * H), fill=(204, 202, 194, 255), width=4)
im.resize((624, 990), Image.LANCZOS).save(Path(__file__).resolve().parents[2] / "art/carts/pcengine.png")
