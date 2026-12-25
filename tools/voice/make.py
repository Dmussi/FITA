"""Cappy's voice, made here from nothing: no recording, no other program's speech.

    python3 tools/voice/make.py      (needs ffmpeg)

A small throat and mouth: a buzz at a toddler's pitch, shaped by where the
tongue is (three resonances for each vowel), and noise for sh, f and the rest.
A line is syllables, "consonant+vowel+end:seconds:pitch>pitch".
Her words mean nothing in any language.
"""
from pathlib import Path
import subprocess, sys, wave
import numpy as np
from scipy.ndimage import gaussian_filter1d
from scipy.signal import butter, sosfilt

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/raw"; R = 44100
rng = np.random.default_rng(7)

VOWELS = dict(a=(1010, 1620, 3300), e=(680, 2550, 3550), i=(400, 3150, 3900), o=(610, 1080, 3200), u=(430, 1130, 3000))
# seconds, resonances (None: the vowel's own), buzz, noise: (low, high, how loud), breath
SOUNDS = {
    "zh": (.085, (330, 2100, 3100), .40, (2300, 6200, .20), 0), "sh": (.12, (400, 2100, 3100), 0, (2200, 6800, .34), 0), "ch": (.075, (400, 2200, 3200), 0, (2300, 7000, .42), 0),
    "f": (.10, (420, 1200, 2900), 0, (3000, 10000, .13), 0), "v": (.065, (330, 1200, 2700), .40, (3000, 9000, .05), 0), "h": (.075, None, .05, None, .5),
    "m": (.075, (300, 1150, 2500), .42, None, 0), "n": (.065, (300, 1700, 2900), .42, None, 0), "ny": (.085, (310, 2700, 3500), .42, None, 0),
    "l": (.06, (420, 1350, 3300), .55, None, 0), "w": (.065, (390, 800, 2700), .50, None, 0), "y": (.06, (370, 3000, 3800), .55, None, 0),
    "b": (.05, (300, 900, 2500), .13, None, 0), "d": (.045, (300, 2100, 3300), .13, None, 0), "g": (.05, (300, 2300, 2900), .13, None, 0),
    "p": (.055, (400, 900, 2500), 0, None, 0), "t": (.055, (400, 2200, 3500), 0, None, 0), "k": (.06, (400, 2400, 3000), 0, None, 0),
}
POP = dict(b=(500, 2200, .22, 0), d=(2600, 6500, .20, 0), g=(1500, 3600, .22, 0), p=(500, 2400, .26, .035), t=(3000, 8000, .24, .035), k=(1500, 4000, .26, .04), ch=(2600, 7000, .3, 0))

def noise(n, lo, hi):
    x = sosfilt(butter(2, (lo, min(hi, 20000)), "band", fs=R, output="sos"), rng.standard_normal(n + 400))[400:]
    return x / (np.std(x) + 1e-9) * .35

def parts(syllable):
    """zhoosh -> [zh], u, [sh]"""
    s = syllable; on = []; off = []
    names = sorted(SOUNDS, key=len, reverse=True)
    while s and s[0] not in VOWELS or s[:1] == "":
        n = next(n for n in names if s.startswith(n)); on.append(n); s = s[len(n):]
    v = s[0]; s = s[1:]; to = v
    if s and s[0] in VOWELS: to = s[0]; s = s[1:]     # a glide: "ai"
    while s: n = next(n for n in names if s.startswith(n)); off.append(n); s = s[len(n):]
    return on, v, to, off

def say(line, breath=.05, wobble=1.):
    """The line, as sound."""
    F, A, P, H, bits, at = [], [], [], [], [], 0
    def put(sec, form, amp, pitch, h=0.):
        nonlocal at
        n = int(sec * R); F.append(np.linspace(form[0], form[1], n)); A.append(np.full(n, amp)); P.append(np.linspace(*pitch, n)); H.append(np.full(n, h)); at += n
    last = 380.
    for word in line.split():
        if word[0] == "_": put(float(word[1:]), (np.array(VOWELS["u"], float),) * 2, 0, (last, last)); continue
        what, sec, pitch = word.split(":"); p0, p1 = (float(x) for x in (pitch.split(">") * 2)[:2]); on, v, to, off = parts(what)
        a, b = np.array(VOWELS[v], float), np.array(VOWELS[to], float)
        def cons(c, near, p):
            sec, form, amp, hiss, h = SOUNDS[c]; form = near if form is None else np.array(form, float)
            i = at; put(sec, (form, form), amp, (p, p), h)
            if hiss: bits.append((i, sec + .015, hiss))
            if c in POP:
                lo, hi, g, puff = POP[c]; bits.append((at - (0 if c != "ch" else int(sec * R)), .014, (lo, hi, g)))
                if puff: put(puff, (near, near), .05, (p, p), .45)
        for c in on: cons(c, a, (last + p0) / 2)
        n = float(sec); put(n * .22, (a, a), .92, (p0, p0 + (p1 - p0) * .1), breath); put(n * .78, (a, b), 1., (p0 + (p1 - p0) * .1, p1), breath)
        for c in off: cons(c, b, p1)
        last = p1
    put(.05, (np.array(VOWELS["u"], float),) * 2, 0, (last, last))
    F = gaussian_filter1d(np.concatenate(F), R * .011, axis=0); A = gaussian_filter1d(np.concatenate(A), R * .006); H = gaussian_filter1d(np.concatenate(H), R * .008); P = gaussian_filter1d(np.concatenate(P), R * .016)
    n = len(A); t = np.arange(n) / R
    # A small voice is never quite steady.
    drift = gaussian_filter1d(rng.standard_normal(n), R * .02); drift /= np.abs(drift).max()
    P = P * (1 + wobble * (.012 * np.sin(2 * np.pi * 6.1 * t) + .016 * drift)); turn = 2 * np.pi * np.cumsum(P) / R
    def mouth(f):
        return sum(g / np.sqrt((1 - (f / c) ** 2) ** 2 + (f * w / c ** 2) ** 2) * w / c for c, w, g in ((F[:, 0], 130 + F[:, 0] * .10, 1.), (F[:, 1], 170 + F[:, 1] * .06, .75), (F[:, 2], 260 + F[:, 2] * .05, .40), (4900., 520., .16)))
    x = np.zeros(n)
    for k in range(1, 34):
        f = P * k
        if f.min() > 11500: break
        x += np.sin(k * turn + k * k * .35) * mouth(f) * k ** -.62 * np.clip((12000 - f) / 2500, 0, 1)
    x *= A * (1 + .05 * wobble * drift[::-1])
    # Breath goes through the same mouth.
    air = np.zeros(n)
    for i, g in ((0, .5), (1, .8), (2, .5)): m = float(np.average(F[:, i], weights=H + 1e-6)); air += noise(n, m * .78, m * 1.25) * g
    x = x / (np.abs(x).max() + 1e-9) + air * H * .55
    for i, sec, (lo, hi, g) in bits:
        m = int(sec * R); e = np.sin(np.pi * np.linspace(0, 1, m) ** (.45 if sec < .03 else .7)) ** .8; j = min(n, i + m)
        if j > i: x[i:j] += (noise(m, lo, hi) * e * g * 1.9)[: j - i]
    return x

LINES = {
    # hello
    "cappy_hi1": (.62, "zhu:.13:400>430 bi:.17:520>470 _.05 zhu:.12:430>470 bi:.30:590>430"),
    "cappy_hi2": (.62, "ka:.11:430 pi:.13:520>500 wa:.13:450>470 pi:.28:600>440"),
    "cappy_hi3": (.62, "wi:.24:380>600 _.05 zhu:.12:480 bi:.26:600>450"),
    # a giggle
    "cappy_giggle1": (.55, "hi:.09:560>540 hi:.085:600>570 hi:.085:570>540 hi:.085:530>500 hi:.15:500>420"),
    "cappy_giggle2": (.55, "he:.10:470>500 hi:.09:620>590 hi:.085:590>560 hi:.16:560>440"),
    "cappy_giggle3": (.55, "nyi:.12:520>610 hi:.09:640>600 hi:.085:600>560 he:.15:520>430"),
    # eating, the bath, a ball, a game
    "cappy_eat1": (.60, "nyam:.12:400>380 _.04 nyam:.12:430>400 _.04 nya:.12:430>460 mush:.24:520>390"),
    "cappy_eat2": (.60, "nya:.13:430>450 mi:.11:520 nya:.13:460>480 mi:.27:590>430"),
    "cappy_bath": (.60, "shu:.12:420 bla:.12:470>440 wu:.10:440 bla:.12:500>470 wu:.10:470 bla:.24:560>410"),
    "cappy_ball": (.62, "to:.09:430 ka:.09:460 to:.09:460 ka:.10:500 _.03 bush:.30:600>400"),
    "cappy_ooh": (.58, "u:.55:400>620"),
    # cheering, tired, awake
    "cappy_yay1": (.66, "yai:.62:480>640"),
    "cappy_yay2": (.66, "vu:.11:460 pla:.18:560>600 _.04 yai:.42:560>650"),
    "cappy_yawn": (.50, "a:.70:470>300 u:.30:300>270 _.06 zhi:.14:330 flo:.16:330>310 wa:.34:300>250"),
    "cappy_awake": (.56, "nye:.24:330>470 _.08 zhu:.12:430 bi:.24:560>450"),
    # done, and the cartridge
    "cappy_done": (.62, "ta:.10:440>470 lush:.34:620>420"),
    "cappy_choof": (.64, "chuf:.26:620>400"),
}
if __name__ == "__main__":
    for name, (loud, line) in LINES.items():
        x = say(line, .16 if "yawn" in name else .05)
        n = int(R * .02); x[:200] *= np.linspace(0, 1, 200); x[-n:] *= np.linspace(1, 0, n)
        x = np.tanh(x / np.abs(x).max() * 1.35); x = x / np.abs(x).max() * loud
        w = f"/tmp/{name}.wav"
        with wave.open(w, "wb") as f: f.setnchannels(1); f.setsampwidth(2); f.setframerate(R); f.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", w, "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"{name}.ogg")], check=True)
        print(f"{name:14} {len(x)/R:.2f}s rms {np.sqrt((x**2).mean()):.3f}")
