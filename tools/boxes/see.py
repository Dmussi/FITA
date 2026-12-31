#!/usr/bin/env python3
"""Asks for a few of the pictures, of each kind of name, as FITA would. Stops the job when none can be had."""
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

FROM = "https://images.launchbox-app.com/"
files = re.findall(r"[uej]:(\S+)", Path(sys.argv[1], "snes.tsv").read_text(encoding="utf-8"))
lost = 0
for says, some in (("r2", [f for f in files if f.startswith("r2_")]), ("plain", [f for f in files if not f.startswith("r2_")])):
    good = 0
    for f in some[:: max(1, len(some) // 4)][:4]:
        try:
            with urllib.request.urlopen(urllib.request.Request(FROM + f, headers={"User-Agent": "FITA (github.com/Dmussi/FITA)"}), timeout=30) as r:
                b = r.read()
                good += b[:3] == b"\xff\xd8\xff" or b[:4] == b"\x89PNG"
                print(says, f, r.status, r.headers.get("Content-Type"), len(b), r.url)
        except (urllib.error.URLError, OSError) as e:
            print(says, f, e)
    print(says, len(some), "names,", good, "of 4 pictures")
    lost += some != [] and good == 0
sys.exit("Those pictures can't be had." if lost else 0)
