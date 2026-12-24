"""Packs a console's 3D model (.glb) small for FITA: python3 pack.py model.glb out.deck
Everything that stays put is baked together, by material. What moves keeps its
name and the point it turns around. Places are 16 bit, normals 8 bit."""
import json, re, struct, sys
import numpy as np

raw = open(sys.argv[1], "rb").read(); n = struct.unpack("<I", raw[12:16])[0]
J = json.loads(raw[20:20 + n]); B = raw[28 + n:]
T = {5120: "i1", 5121: "u1", 5122: "<i2", 5123: "<u2", 5125: "<u4", 5126: "<f4"}; K = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}
def read(i):
    a = J["accessors"][i]; v = J["bufferViews"][a["bufferView"]]; t = np.dtype(T[a["componentType"]]); k = K[a["type"]]
    o = v.get("byteOffset", 0) + a.get("byteOffset", 0); s = v.get("byteStride", t.itemsize * k)
    return np.lib.stride_tricks.as_strided(np.frombuffer(B, t, offset=o, count=(s * (a["count"] - 1)) // t.itemsize + k), (a["count"], k), (s, t.itemsize)).copy()
def local(x):
    if "matrix" in x: return np.array(x["matrix"], float).reshape(4, 4).T
    m = np.eye(4); a, b, c, w = x.get("rotation", [0, 0, 0, 1]); s = x.get("scale", [1, 1, 1])
    m[:3, :3] = np.array([[1-2*(b*b+c*c), 2*(a*b-c*w), 2*(a*c+b*w)], [2*(a*b+c*w), 1-2*(a*a+c*c), 2*(b*c-a*w)], [2*(a*c-b*w), 2*(b*c+a*w), 1-2*(a*a+b*b)]]) * s
    m[:3, 3] = x.get("translation", [0, 0, 0]); return m
MOVES = (("top", r"screen - top"), ("screen", r"screen"), ("door", r"(cartridge door|disc lid|lid)\b"), ("power", r"power button"), ("reset", r"reset button"), ("open", r"open button"), ("tray", r"disc tray"), ("light", r"(power|disc slot) indicator"))
def joint(name): return next((k.upper() for k, r in MOVES if re.match(r, name.lower())), None)
parts = {}
def walk(i, m, own, pivot):
    x = J["nodes"][i]; m = m @ local(x); j = joint(x.get("name", "")) if own is None else "TOP" if joint(x.get("name", "")) == "TOP" else own
    if j and not own: pivot = m[:3, 3].copy()
    if "mesh" in x:
        for p in J["meshes"][x["mesh"]]["primitives"]:
            v = read(p["attributes"]["POSITION"]) @ m[:3, :3].T + m[:3, 3] - (pivot if j else 0)
            q = read(p["attributes"]["NORMAL"]) @ np.linalg.inv(m[:3, :3]); q /= np.maximum(np.linalg.norm(q, axis=1, keepdims=True), 1e-9)
            f = read(p["indices"]).reshape(-1, 3).astype(int); g = parts.setdefault((j or "BODY", p.get("material", 0), tuple(np.round(pivot, 4)) if j else 0), [tuple(pivot) if j else (0, 0, 0), []]); g[1].append((v, q, f))
    for c in x.get("children", []): walk(c, m, j, pivot)
for r in J["scenes"][J.get("scene", 0)]["nodes"]: walk(r, np.eye(4), None, np.zeros(3))
srgb = lambda c: round(255 * (12.92 * c if c <= .0031308 else 1.055 * c ** (1 / 2.4) - .055))
# How much of the room each point sees: corners and insides are darker. The door
# counts as open, so it shades nothing.
import trimesh
from trimesh.ray.ray_pyembree import RayMeshIntersector
solid = [(b[0] + np.array(pivot), b[2]) for (j, *_), (pivot, bits) in parts.items() if j not in ("DOOR", "TRAY", "TOP") for b in bits]
at = np.cumsum([0] + [len(v) for v, _ in solid]); everything = RayMeshIntersector(trimesh.Trimesh(np.concatenate([v for v, _ in solid]), np.concatenate([f + o for (_, f), o in zip(solid, at)]), process=False))
R = np.random.default_rng(5).normal(size=(96, 3)); R /= np.linalg.norm(R, axis=1, keepdims=True)
def sky(v, q):
    seen = np.zeros(len(v)); near = .22
    for r in R:
        d = q + r * .98; d /= np.linalg.norm(d, axis=1, keepdims=True)
        o = v + q * 4e-4 + d * 2e-4; hit, ray, _ = everything.intersects_location(o, d, multiple_hits=False)
        far = np.full(len(v), 9.); far[ray] = np.linalg.norm(hit - o[ray], axis=1); seen += np.clip(far / near, 0, 1)
    return seen / len(R)
out = []; total = 0
for (j, k, _), (pivot, bits) in parts.items():
    v = np.concatenate([b[0] for b in bits]); q = np.concatenate([b[1] for b in bits]); at = np.cumsum([0] + [len(b[0]) for b in bits]); f = np.concatenate([b[2] + o for b, o in zip(bits, at)])
    low = v.min(0); size = max(float((v.max(0) - low).max()), 1e-6)
    a = np.round((v - low) / size * 65535).astype("<u2"); b = np.round(q * 127).astype("i1")
    s = np.round(np.clip(sky(v + np.array(pivot), q) if j not in ("DOOR", "TOP", "SCREEN") else np.ones(len(v)), 0, 1) * 255).astype("i4")[:, None]
    whole = np.concatenate([a.astype("i4"), b.astype("i4"), s], 1); same, back = np.unique(whole, axis=0, return_inverse=True); f = back.reshape(-1)[f]
    f = f[(f[:, 0] != f[:, 1]) & (f[:, 1] != f[:, 2]) & (f[:, 0] != f[:, 2])]; assert len(same) < 65536
    m = J["materials"][k]; pbr = m.get("pbrMetallicRoughness", {}); c = pbr.get("baseColorFactor", [1, 1, 1, 1]); rgb = srgb(c[0]) << 16 | srgb(c[1]) << 8 | srgb(c[2])
    name = j.encode(); total += len(f)
    out.append(struct.pack("<B", len(name)) + name + struct.pack("<7fiBii", *pivot, *low, size, rgb, 1 if pbr.get("roughnessFactor", 1) < .3 or pbr.get("metallicFactor", 0) > .5 else 0, len(same), len(f)) + same[:, :3].astype("<u2").tobytes() + same[:, 3:6].astype("i1").tobytes() + same[:, 6].astype("u1").tobytes() + f.astype("<u2").tobytes())
    print(j, m["name"], hex(rgb), len(f), "pivot", np.round(pivot, 3), "from", np.round(low + (pivot if j != "BODY" else 0), 3))
open(sys.argv[2], "wb").write(b"FDK1" + struct.pack("<i", len(out)) + b"".join(out)); print(total, "triangles")
