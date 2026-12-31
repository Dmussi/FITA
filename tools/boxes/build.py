#!/usr/bin/env python3
"""Small lists of box pictures for FITA, from the LaunchBox Games Database.

    python3 tools/boxes/build.py Metadata.zip out/

LaunchBox puts its whole database out as one file. A handheld needs little of
it: for each of FITA's systems a list with a game on every line, its names and
the pictures of its box by region. FITA gets the pictures from LaunchBox itself.

    name|other name <tab> u:front e:front <tab> u:back <tab> u:spine
"""
import re
import sys
import zipfile
from pathlib import Path
from xml.etree.ElementTree import iterparse

SYSTEMS = {
    "gb": ["Nintendo Game Boy"], "gbc": ["Nintendo Game Boy Color"], "gba": ["Nintendo Game Boy Advance"],
    "nes": ["Nintendo Entertainment System", "Nintendo Famicom Disk System"], "snes": ["Super Nintendo Entertainment System"],
    "n64": ["Nintendo 64"], "nds": ["Nintendo DS"], "3ds": ["Nintendo 3DS"], "gc": ["Nintendo GameCube"], "wii": ["Nintendo Wii"],
    "switch": ["Nintendo Switch"], "mastersystem": ["Sega Master System"], "megadrive": ["Sega Genesis"], "gamegear": ["Sega Game Gear"],
    "dreamcast": ["Sega Dreamcast"], "psx": ["Sony Playstation"], "ps2": ["Sony Playstation 2"], "psp": ["Sony PSP"],
    "pcengine": ["NEC TurboGrafx-16", "NEC TurboGrafx-CD", "PC Engine SuperGrafx"], "atari2600": ["Atari 2600"], "lynx": ["Atari Lynx"],
    "ngp": ["SNK Neo Geo Pocket", "SNK Neo Geo Pocket Color"], "wonderswan": ["WonderSwan", "WonderSwan Color"],
}
OF = {p.lower(): s for s, all_ in SYSTEMS.items() for p in all_}
# What a picture is, and how much it's wanted: a scan before a redrawn one before a fan's.
SIDES = {f"{pre}Box - {side}{end}": (n, rank) for n, side in enumerate(("Front", "Back", "Spine"))
         for rank, (pre, end) in enumerate((("", ""), ("", " - Reconstructed"), ("Fanart - ", "")))}
EUROPE = {"europe", "united kingdom", "germany", "france", "spain", "italy", "the netherlands", "sweden", "norway", "finland", "denmark", "greece", "russia", "australia", "oceania", "new zealand", "poland", "portugal"}
ASIA = {"japan", "asia", "korea", "china", "hong kong", "taiwan"}
SAFE = re.compile(r"[A-Za-z0-9._-]+\.(?:png|jpe?g)", re.I)


def region(name):
    name = (name or "").strip().lower()
    return "e" if name in EUROPE else "j" if name in ASIA else "u"


def clean(name):
    return re.sub(r"[\s|]+", " ", name or "").strip()


def read(stream):
    """By system: each game's names and its pictures."""
    games, names, pictures = {}, {}, {}
    root = None
    for event, e in iterparse(stream, ("start", "end")):
        if event == "start":
            root = e if root is None else root
            continue
        if e.tag == "Game":
            system = OF.get((e.findtext("Platform") or "").strip().lower())
            if system and clean(e.findtext("Name")):
                games[e.findtext("DatabaseID")] = (system, clean(e.findtext("Name")))
        elif e.tag == "GameAlternateName":
            if clean(e.findtext("AlternateName")):
                names.setdefault(e.findtext("DatabaseID"), []).append(clean(e.findtext("AlternateName")))
        elif e.tag == "GameImage":
            side = SIDES.get(e.findtext("Type"))
            file = (e.findtext("FileName") or "").strip()
            if side and SAFE.fullmatch(file):
                n, rank = side
                there = pictures.setdefault(e.findtext("DatabaseID"), ({}, {}, {}))[n]
                r = region(e.findtext("Region"))
                if r not in there or rank < there[r][0]:
                    there[r] = (rank, file)
        else:
            continue
        root.clear()
    out = {s: [] for s in SYSTEMS}
    for key, (system, name) in games.items():
        if key in pictures:
            cells = [" ".join(f"{r}:{side[r][1]}" for r in "uej" if r in side) for side in pictures[key]]
            out[system].append("\t".join(["|".join(dict.fromkeys([name] + names.get(key, [])))] + cells))
    return {s: sorted(v) for s, v in out.items()}


def main(source, to):
    with zipfile.ZipFile(source) as z, z.open("Metadata.xml") as f:
        lists = read(f)
    bad = False
    for s, lines in lists.items():
        n = [sum(bool(l.split("\t")[c]) for l in lines) for c in (1, 2, 3)]
        print(f"{s}: {len(lines)} games, {n[0]} fronts, {n[1]} backs, {n[2]} spines")
        bad |= n[0] < 30
    # A renamed platform would empty a list: then the old ones stay.
    if bad:
        sys.exit("A system has hardly any games. Has the database changed?")
    Path(to).mkdir(parents=True, exist_ok=True)
    for s, lines in lists.items():
        Path(to, f"{s}.tsv").write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main(*sys.argv[1:3])
