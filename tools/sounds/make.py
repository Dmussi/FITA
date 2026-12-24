"""FITA's sounds, made here from tones and noise: nothing is sampled.

    python3 tools/sounds/make.py      (needs ffmpeg)
"""
from pathlib import Path
import subprocess, wave
import numpy as np
from scipy.signal import butter, sosfilt

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/raw"; R = 44100
rng = np.random.default_rng(3)
def t(s): return np.arange(int(R * s)) / R
def band(x, lo, hi): return sosfilt(butter(2, (lo, hi), "band", fs=R, output="sos"), x)
def noise(s, lo, hi): x = band(rng.standard_normal(int(R * s)), lo, hi); return x / np.abs(x).max()
def fall(s, k): return np.exp(-t(s) * k)
def tone(f, s, k, more=(1, .25, .08)): return sum(a * np.sin(2 * np.pi * f * (i + 1) * t(s)) * np.exp(-t(s) * k * (1 + i * .6)) for i, a in enumerate(more))
def glide(a, b, s, k): f = a + (b - a) * (1 - np.exp(-t(s) * 14)); return np.sin(2 * np.pi * np.cumsum(f) / R) * np.exp(-t(s) * k)
def mix(length, *parts):
    out = np.zeros(int(R * length))
    for at, x, g in parts: i = int(R * at); n = min(len(x), len(out) - i); x = x[:n].copy(); e = min(n // 2, 400); x[:40] *= np.linspace(0, 1, 40); x[-e:] *= np.cos(np.linspace(0, np.pi / 2, e)) ** 2; out[i:i + n] += x * g
    return out
def thunk(f, s=.12): return glide(f * 1.7, f, s, 34)
wood = lambda f: tone(f, .09, 60, (1, .4, .2)) + noise(.09, 900, 4000) * fall(.09, 160) * .35
bell = lambda f, s=.5: tone(f, s, 8, (1, .0, .22, .0, .06))
def swell(s, up): x = t(s) / s; return np.sin(np.pi * x ** up) ** 2
SOUNDS = {
    "tick": (.35, mix(.07, (0, wood(620), 1))),
    "enter": (.55, mix(.30, (0, wood(420), .8), (.05, glide(300, 620, .22, 12), .45))),
    "leave": (.50, mix(.28, (0, glide(560, 290, .22, 14), .45), (.06, wood(360), .7))),
    # Card flaps: a rustle, then they fall open.
    "open": (.60, mix(.42, (0, noise(.26, 700, 5200) * swell(.26, .7), .5), (.20, thunk(150), .8), (.21, noise(.08, 500, 3000) * fall(.08, 60), .4))),
    "shut": (.55, mix(.34, (0, noise(.18, 600, 4200) * swell(.18, 1.2), .4), (.15, thunk(130), .9))),
    # Plastic slides, then both sides of the slot click home.
    "slot": (.75, mix(.55, (0, noise(.22, 1200, 6500) * swell(.22, 1.6), .32), (.20, thunk(110, .2), 1.), (.20, noise(.03, 1800, 7000) * fall(.03, 180), .8), (.265, noise(.03, 2400, 8000) * fall(.03, 200), .55), (.265, tone(240, .1, 50), .4))),
    # A console: its plastic door, its button, and an old television coming on.
    "door": (.50, mix(.22, (0, noise(.09, 1400, 6000) * swell(.09, 1.4), .22), (.075, thunk(210, .1), .7), (.078, noise(.03, 1600, 6000) * fall(.03, 170), .5))),
    "power": (.60, mix(.16, (0, noise(.012, 1800, 7500) * fall(.012, 300), .8), (.004, tone(330, .06, 70), .6), (.055, noise(.01, 2400, 8000) * fall(.01, 350), .35))),
    "tv": (.42, mix(1.0, (0, thunk(62, .3), 1.), (.02, noise(.34, 1500, 9000) * swell(.34, .45), .30), (.05, tone(120, .9, 3.2, (.5, 1, .3, .4)), .16), (0, glide(5200, 7800, .5, 7), .035))),
    "love": (.45, mix(.75, (0, bell(784), .6), (.11, bell(1175, .6), .6))),
    "coin": (.45, mix(.60, (0, bell(1319, .3), .5), (.07, bell(1760), .6))),
    "level": (.55, mix(1.2, *[(i * .10, bell(f, .8), .5) for i, f in enumerate((523, 659, 784, 1047))])),
    "munch": (.55, mix(.62, *[(i * .19, noise(.11, 500, 3600) * fall(.11, 30) * (.6 + .4 * np.sign(np.sin(2 * np.pi * 46 * t(.11)))), .8) for i in range(3)])),
    "splash": (.50, mix(.95, (0, noise(.6, 400, 3800) * swell(.6, .35), .45), *[(.12 + i * .13, glide(420 + 120 * (i % 3), 900 + 160 * (i % 2), .09, 34), .4) for i in range(5)])),
    "squeak": (.40, mix(.34, (0, glide(620, 980, .15, 16), .6), (.13, glide(760, 1180, .18, 16), .6))),
}
if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (loud, x) in SOUNDS.items():
        n = int(R * .004); x = x.copy(); x[:n // 4] *= np.linspace(0, 1, n // 4); x[-n:] *= np.linspace(1, 0, n)
        x = np.tanh(x / np.abs(x).max() * 1.1); x = x / np.abs(x).max() * loud
        w = f"/tmp/{name}.wav"
        with wave.open(w, "wb") as f: f.setnchannels(1); f.setsampwidth(2); f.setframerate(R); f.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", w, "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"{name}.ogg")], check=True)
        print(f"{name:7} {len(x)/R:.2f}s peak {np.abs(x).max():.2f} rms {np.sqrt((x**2).mean()):.3f}")
