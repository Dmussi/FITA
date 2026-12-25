"""Cappy's voice: words that mean nothing in any language, in the voices of Kokoro.

    pip install kokoro-onnx soundfile scipy      (and ffmpeg)
    python3 tools/voice/make.py kokoro-v1.0.onnx voices-v1.0.bin [ff_siwis]

Kokoro (https://github.com/hexgrad/kokoro) is an open speech model under the
Apache License 2.0; the two files come from the releases of
https://github.com/thewh1teagle/kokoro-onnx. What is said is written in sounds
(IPA), not in words. ff_siwis learned from the SIWIS recordings (CC BY).
"""
from pathlib import Path
import subprocess, sys
import numpy as np, soundfile
from scipy.signal import resample_poly
from kokoro_onnx import Kokoro

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/raw"
LINES = {
    "cappy_hi1": "ʒˈubi, ʒˈubi!",
    "cappy_hi2": "kˈapi wˈapi!",
    "cappy_hi3": "wˈi? ʒubˈi!",
    "cappy_giggle1": "hˈi hi hi hˈi!",
    "cappy_giggle2": "hˈe hi hi!",
    "cappy_giggle3": "ɲˈi hi hi!",
    "cappy_eat1": "ɲˈam, ɲˈam, ɲamˈuʃ!",
    "cappy_eat2": "ɲˈami ɲˈami!",
    "cappy_bath": "ʃˈubla wˈubla wˈubla!",
    "cappy_ball": "tˈoka tˈoka bˈuʃ!",
    "cappy_ooh": "ˈuːː!",
    "cappy_yay1": "jˈeɪː!",
    "cappy_yay2": "vuplˈa! jˈeɪ!",
    "cappy_yawn": "ˈaːː… ʒˈimi flˈoa.",
    "cappy_awake": "ɲˈe? ʒˈubi!",
    "cappy_done": "talˈuʃ!",
    "cappy_choof": "ʧˈuf!",
}
UP, DOWN, SPEED = 8, 9, .88     # a little smaller than a grown-up, and in no hurry

def trim(x, floor=.012):
    e = np.convolve(np.abs(x), np.ones(240) / 240, "same"); i = np.where(e > floor)[0]
    return x[max(0, i[0] - 480): i[-1] + 1200]

if __name__ == "__main__":
    voice = sys.argv[3] if len(sys.argv) > 3 else "ff_siwis"; model = Kokoro(sys.argv[1], sys.argv[2])
    for name, sounds in LINES.items():
        x, rate = model.create(sounds, voice=voice, speed=SPEED * UP / DOWN, lang="en-us", is_phonemes=True)
        y = resample_poly(trim(np.asarray(x, float)), UP, DOWN); y = y / np.sqrt((y ** 2).mean()) * .085; y *= min(1, .6 / np.abs(y).max())
        y[:60] *= np.linspace(0, 1, 60); m = min(900, len(y) // 3); y[-m:] *= np.linspace(1, 0, m)
        soundfile.write(f"/tmp/{name}.wav", y, rate)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", f"/tmp/{name}.wav", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{name}.ogg")], check=True)
        print(f"{name:14} {len(y) / rate:.2f}s peak {np.abs(y).max():.2f} rms {np.sqrt((y ** 2).mean()):.3f}")
