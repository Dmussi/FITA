"""The picture on top of the README, out of Diego's own art.   python3 tools/readme/banner.py"""
from pathlib import Path
import subprocess
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageEnhance
ROOT = Path(__file__).resolve().parents[2]; W, H = 1600, 640
def font(name, size): return ImageFont.truetype(subprocess.run(["fc-match", "-f", "%{file}", name], capture_output=True, text=True).stdout, size)
room = Image.open(ROOT / "app/src/main/assets/bedroom.webp").convert("RGB"); room = room.resize((W, W * room.height // room.width), Image.LANCZOS).crop((0, 60, W, 60 + H)).filter(ImageFilter.GaussianBlur(5))
im = ImageEnhance.Brightness(room).enhance(.62).convert("RGBA")
fade = Image.new("L", (W, 1)); fade.putdata([max(0, min(215, int(215 * (1 - (x - 500) / 620)))) for x in range(W)]); dark = Image.new("RGBA", (W, H), (10, 11, 24, 255)); dark.putalpha(fade.resize((W, H))); im.alpha_composite(dark)
capy = Image.open(ROOT / "art/capy/mascot.png").convert("RGBA"); capy = capy.crop(capy.getbbox()); k = 610 / capy.height; capy = capy.resize((int(capy.width * k), 610), Image.LANCZOS)
glow = Image.new("RGBA", (W, H)); x = W - capy.width - 70; glow.paste((255, 180, 90, 255), (x, 25), capy.getchannel("A")); glow = glow.filter(ImageFilter.GaussianBlur(38)); glow.putalpha(glow.getchannel("A").point(lambda v: v // 3)); im.alpha_composite(glow); im.alpha_composite(capy, (x, 25))
d = ImageDraw.Draw(im); big = font("Fira Sans:style=Black Italic", 268); small = font("Fira Sans:style=Bold", 48); tiny = font("Fira Sans:style=Medium", 33)
y = 66; sh = Image.new("RGBA", (W, H)); ImageDraw.Draw(sh).text((84, y + 12), "FITA", font=big, fill=(0, 0, 0, 190)); im.alpha_composite(sh.filter(ImageFilter.GaussianBlur(10))); d = ImageDraw.Draw(im)
d.text((80, y), "FITA", font=big, fill="white", stroke_width=10, stroke_fill=(20, 18, 26))
w = d.textlength("FITA", font=big)
for i, c in enumerate(((22, 160, 74), (255, 214, 40), (24, 92, 200))): d.rounded_rectangle((84, 366 + i * 15, 84 + w - 8, 376 + i * 15), 5, fill=c)
d.text((84, 432), "Open a box. Pick a game. Play.", font=small, fill="white"); d.text((84, 500), "A cozy 3D shelf for your retro games on Android", font=tiny, fill=(214, 216, 232))
im.convert("RGB").save(ROOT / "docs/pictures/banner.jpg", quality=90)
