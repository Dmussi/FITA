import os
"""Draws Preview.kt's frames with FITA's own shaders. Covers are made up here."""
import json, sys, math, colorsys, random
from pathlib import Path
import moderngl, numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

src = Path(sys.argv[1]); names = sys.argv[2:]; H = 720
ctx = moderngl.create_standalone_context(backend="egl", require=430)
prog = lambda n: ctx.program(vertex_shader=(src/f"{n}.vert").read_text(), fragment_shader=(src/f"{n}.frag").read_text())
solid, room, shade = prog("solid"), prog("room"), prog("shade")
def put(p, k, v):
    if k in p: p[k].value = v
def mat(p, k, m): p[k].write(np.array(m, "f4").tobytes())

def buffers(meshes, p):
    out = []
    for m in meshes:
        v = ctx.buffer(np.array(m["v"], "f4").tobytes()); i = ctx.buffer(np.array(m["i"], "u2").tobytes())
        out.append(ctx.vertex_array(p, [(v, "3f 3f 2f", "aPlace", "aNormal", "aUv")], i, index_element_size=2))
    return out
meshes = buffers(json.loads((src/"meshes.json").read_text()), solid)
quad = ctx.buffer(np.array([-1,-1,1,-1,-1,1,1,1], "f4").tobytes())
room_va = ctx.vertex_array(room, [(quad, "2f", "aPlace")]); shade_va = ctx.vertex_array(shade, [(quad, "2f", "aPlace")])
font = lambda s: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", s)
TITLES = ["MOON PATROL","CAPY QUEST","NEON RIVER","LAST LANTERN","ORBIT","TIN HEROES","SALT ROAD","DUSK RALLY","PAPER KINGS","OWL CITY","DEEP BELL","COMET CAFE"]
def cover(i, w, h):
    r = random.Random(i * 7 + 3); hue = (i * .137 + .55) % 1
    c = lambda s, v, d=0: tuple(int(x * 255) for x in colorsys.hsv_to_rgb((hue + d) % 1, s, v))
    im = Image.new("RGB", (w, h)); d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h; a, b = c(.75, .30, .08), c(.65, .95)
        d.line([(0, y), (w, y)], fill=tuple(int(a[k] * (1 - t) + b[k] * t) for k in range(3)))
    d.ellipse([w*.28, h*.24, w*.28 + w*.46, h*.24 + w*.46], fill=c(.35, 1, .5))
    for _ in range(3):
        x = r.random() * w; pts = [(x - w*.5, h), (x, h * (.45 + r.random() * .3)), (x + w*.5, h)]; d.polygon(pts, fill=c(.8, .18 + r.random() * .25, .05))
    t = TITLES[i % len(TITLES)]; s = 10
    while d.textlength(t, font(s)) < w * .84: s += 1
    d.text((w/2, h*.12), t, font=font(s), fill="white", anchor="mm", stroke_width=max(2, s//14), stroke_fill=c(.9, .15)); return im
def pictures(i, box, media):
    f = cover(i, int(box[0] * 400), int(box[1] * 400)); avg = f.resize((1, 1), Image.BOX).getpixel((0, 0))
    dark = tuple(int(x * .55) for x in avg)
    n = int(box[1] * 400); sp = f.crop((0, 0, f.width // 14, f.height)).resize((3, 40)).resize((64, n), Image.BILINEAR).transpose(Image.FLIP_LEFT_RIGHT).point(lambda v: int(v * .54)).rotate(90, expand=True)
    d = ImageDraw.Draw(sp); d.rectangle([n * .7, 0, n, 64], fill=tuple(int(x * .5) for x in sp.getpixel((n - 5, 32)))); d.text((n * .85, 32), "NINTENDO 64", font=font(15), fill=(225, 225, 225), anchor="mm"); d.text((20, 32), TITLES[i % len(TITLES)], font=font(28), fill="white", anchor="lm"); sp = sp.rotate(-90, expand=True)
    tp = Image.new("RGB", (512, 90), dark); ImageDraw.Draw(tp).text((30, 45), TITLES[i % len(TITLES)], font=font(38), fill="white", anchor="lm")
    inside = Image.new("RGB", (360, 480), (236, 232, 222)); d = ImageDraw.Draw(inside); inside.paste(cover(i, 300, 190), (30, 34))
    for k in range(8): d.rounded_rectangle([30, 256 + k*24, 330 - (k * 53) % 90, 264 + k*24], 4, fill=(170, 164, 150))
    return {"FRONT": f, "SPINE": sp, "BACK": f.filter(ImageFilter.GaussianBlur(12)), "INSIDE": inside, "TOP": tp, "LABEL": cover(i, media[0], media[1])}
def tex(im):
    t = ctx.texture(im.size, 3, im.transpose(Image.FLIP_TOP_BOTTOM).transpose(Image.FLIP_TOP_BOTTOM).tobytes(), alignment=1); t.build_mipmaps(); t.anisotropy = 8; t.filter = (moderngl.LINEAR_MIPMAP_LINEAR, moderngl.LINEAR); return t
cache = {}
def title(i, low=False):
    """A made-up game's title screen, in its own few pixels."""
    im = Image.new("RGB", (256, 224), (18, 16, 52)); d = ImageDraw.Draw(im); r = __import__("random").Random(i + 7 * low)
    for _ in range(70): d.point((r.randrange(256), r.randrange(140)), (200, 210, 255))
    d.ellipse((150, 26, 206, 82), fill=(250, 226, 150))
    for k in range(6): d.polygon([(k * 50 - 30, 200), (k * 50 + 10, 120 + r.randrange(30)), (k * 50 + 50, 200)], fill=(50 + 9 * k, 34, 92))
    d.rectangle((0, 196, 256, 224), fill=(40, 130, 80)); d.rectangle((0, 196, 256, 199), fill=(120, 210, 120))
    if low: d.rectangle((40, 60, 216, 150), fill=(30, 40, 90), outline=(240, 240, 250)); d.text((86, 100), "TOUCH TO START", fill=(255, 255, 255))
    else:
        t = Image.new("L", (64, 12)); ImageDraw.Draw(t).text((2, 0), "CAPY QUEST", fill=255); t = t.resize((224, 42), 0)
        im.paste((190, 40, 60), (19, 63), t); im.paste((255, 214, 90), (16, 60), t); d.text((84, 160), "PRESS START", fill=(255, 255, 255))
    return im.resize((768, 672), 0)
def game(i, sysname):
    if (i, sysname) not in cache:
        box = {"snes": (1.78, 1.27), "n64": (1.84, 1.3), "psx": (1.42, 1.25), "switch": (1.05, 1.7), "gc": (1.35, 1.9), "nds": (1.36, 1.23), "psp": (1.04, 1.77), "nes": (1.27, 1.78), "megadrive": (1.33, 1.83)}.get(sysname, (1.26, 1.26))
        media = {"psx": (480, 480), "gc": (480, 480), "psp": (480, 480), "switch": (330, 400), "nes": (360, 480), "snes": (480, 300), "n64": (480, 300), "gba": (480, 224), "megadrive": (480, 270)}.get(sysname, (440, 380))
        cache[i, sysname] = {k: tex(v) for k, v in (pictures(i, box, media) | {"PLAY": title(i), "PLAY_LOW": title(i, True)}).items()}, tex(cover(i, 64, 64).resize((24, 24)).filter(ImageFilter.GaussianBlur(4)))
    return cache[i, sysname]

ART = Path(__file__).resolve().parents[2] / "app/src/main/assets"
def picture(path):
    im = Image.open(path).convert("RGBA"); a = np.array(im, "f4"); a[..., :3] *= a[..., 3:] / 255
    t = ctx.texture(im.size, 4, a.astype("u1").tobytes(), alignment=1); t.build_mipmaps(); t.filter = (moderngl.LINEAR_MIPMAP_LINEAR, moderngl.LINEAR); t.repeat_x = t.repeat_y = False; return t
ROOM = os.environ.get("ROOM", "sunset"); WOOD = int(os.environ.get("WOOD", "8A5631"), 16)
AIR = dict(morning=(1.35, 1.22, 1.05), day=(1.5, 1.5, 1.5), night=(.72, .80, 1.10), rain=(.86, .95, 1.05)).get(ROOM, (1., 1., 1.))
FILE = "bedroom" if ROOM == "sunset" else f"rooms/{ROOM}"
bedroom = picture(ART / f"{FILE}.webp"); soft = picture(ART / f"{FILE}_soft.webp"); capy = picture(ART / "capy.webp"); consoles = {}
SHAPES = {"snes": 1.78 / 1.27, "psx": 1.42 / 1.25, "gba": 1.0}
def console(n):
    if n not in consoles: consoles[n] = picture(ART / f"consoles/{n}.webp")
    return consoles[n]
def cart(n):
    if "cart:" + n not in consoles: consoles["cart:" + n] = picture(ART / f"carts/{n}.webp")
    return consoles["cart:" + n]
for name in names:
    f = json.loads((src/f"{name}.json").read_text()); W = int(H * f["aspect"])
    ms = ctx.framebuffer(ctx.renderbuffer((W, H), samples=4), ctx.depth_renderbuffer((W, H), samples=4)); fb = ctx.simple_framebuffer((W, H))
    ms.use(); ms.clear(); ctx.enable(moderngl.DEPTH_TEST | moderngl.BLEND); ctx.blend_func = moderngl.ONE, moderngl.ONE_MINUS_SRC_ALPHA
    ctx.disable(moderngl.DEPTH_TEST)
    game(f["front"], f["games"][f["front"]])[0]["PLAY"].use(4)
    glow = game(f["front"], f["games"][f["front"]])[1]; glow.use(0); bedroom.use(1); soft.use(2)
    v = f["view"]; floor = (v[9]*-1.2 + v[13]) / (v[11]*-1.2 + v[15])
    for k, x in dict(uRoom=1, uSoft=2, uBlur=float(f["blur"]) * (1 - min(1, f["near"] * 5) if f["near"] else 1), uOld=0, uNew=0, uMix=1.0, uFloor=floor, uDim=1 - f["dark"], uAspect=f["aspect"], uTime=3.0 + float(f["near"]) * 2 + float(f["on"]), uPainted=1.0, uScreen=(1211.7 / 1672, 398 / 941, 141 / 1672, 107 / 941), uLamp=(.909, .385), uFire=(0, 0, 0), uPaneA=(.4285, .259, .042, .236), uPaneB=(.536, .259, .0565, .236), uRain=float(ROOM == "rain"), uGame=4, uNear=float(f["near"]), uOn=float(f["on"]), uShape=141 / 107).items(): put(room, k, x)
    room_va.render(moderngl.TRIANGLE_STRIP)
    ctx.enable(moderngl.DEPTH_TEST)
    avg = np.frombuffer(glow.read(), "u1").reshape(-1, 3).mean(0) / 255
    def draw(d, mirror):
        mat(solid, "uView", f["view"]); mat(solid, "uAt", d["at"]); c = d["colour"]
        if d["surface"] == 5: c = WOOD
        for k, x in dict(uAir=AIR, uEye=tuple(f["eye"]), uColour=((c >> 16 & 255) / 255, (c >> 8 & 255) / 255, (c & 255) / 255), uGlow=tuple(avg), uAlpha=d["alpha"],
                         uLight=d["light"] * (1 - f["dark"]), uMirror=mirror, uEdge=f["edge"], uSurface=d["surface"], uHasPicture=d["picture"] != "NONE", uPicture=0).items(): put(solid, k, x)
        if d["game"] == -2: capy.use(0)
        elif d["picture"] == "CONSOLE": console(f["games"][d["game"]]).use(0)
        elif d["surface"] == 7: console(f["games"][d["game"]]).use(0)
        elif d["picture"] == "SHELL": cart(f["games"][d["game"]]).use(0)
        elif d["picture"] != "NONE": game(d["game"], f["games"][d["game"]])[0][d["picture"]].use(0)
        meshes[d["mesh"]].render()
    # The reflection: its depth first, so nothing shows through a shut box.
    ms.color_mask = (False,) * 4; ms.use()
    mirrored = [d for d in f["draws"] if d["surface"] != 7 or d["game"] == -2 and d["alpha"] == 1 and d["at"][5] != 0]
    for d in mirrored: draw(d, -1.0)
    ms.color_mask = (True,) * 4; ms.use(); ctx.depth_func = "<="
    for d in mirrored: draw(d, -1.0)
    ctx.depth_func = "<"; ms.color_mask = (False,) * 4; ms.use(); ms.clear(depth=1.0); ms.color_mask = (True,) * 4; ms.use()
    draw(f["board"], 1.0)
    mat(shade, "uView", f["view"]); ctx.disable(moderngl.DEPTH_TEST)
    for x, z, w, dd, turn, s in f["shades"]:
        a = math.radians(turn); shade["uBox"].value = (x, z, w, dd); shade["uTurn"].value = (math.cos(a), math.sin(a), s); shade_va.render(moderngl.TRIANGLE_STRIP)
    ctx.enable(moderngl.DEPTH_TEST)
    for d in f["draws"]:
        (ctx.disable if d["surface"] == 7 and d["game"] != -2 else ctx.enable)(moderngl.DEPTH_TEST); draw(d, 1.0)
    ctx.enable(moderngl.DEPTH_TEST)
    for d in f["slot"]: draw(d, 1.0)
    for l in f["stage"]:
        ctx.depth_func = "<"; ms.color_mask = (False,) * 4; ms.use(); ms.clear(depth=1.0); ms.color_mask = (True,) * 4; ms.use()
        (ctx.enable if l["deep"] else ctx.disable)(moderngl.DEPTH_TEST)
        for d in l["draws"]: draw(d, 1.0)
    ctx.enable(moderngl.DEPTH_TEST)
    ctx.copy_framebuffer(fb, ms)
    Image.frombytes("RGB", (W, H), fb.read(components=3)).transpose(Image.FLIP_TOP_BOTTOM).save(src/f"{name}.png")
