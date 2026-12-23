"""Is any of FITA's code someone else's?

    python3 tools/origin/check.py path/to/d-slot

Reads who wrote each line of D-Slot from git, keeps the lines that aren't
ours, and lists every line of FITA that is the same as one of them, spaces
aside. A few hits are normal (Android's own method names, one-line layout
settings). A run of them in one place is copied code: write it again.
It finds copies, not close rewordings: those are up to whoever writes it.
"""
import re, subprocess, sys
from pathlib import Path

OURS = {"Diego Mussi", "Dmussi", "Claude"}
dslot, fita = Path(sys.argv[1]), Path(__file__).resolve().parents[2]
git = lambda *a: subprocess.run(["git", "-C", str(dslot), *a], capture_output=True, text=True, errors="replace").stdout
bare = lambda line: re.sub(r"\s+", "", line)
counts = lambda b: len(b) >= 25 and not b.startswith(("import", "package", "//", "*", "/*"))

theirs = {}
for name in git("ls-files").splitlines():
    if not name.endswith((".kt", ".rs", ".vert", ".frag", ".glsl")): continue
    who = ""
    for line in git("blame", "-w", "--line-porcelain", "HEAD", "--", name).splitlines():
        if line.startswith("author "): who = line[7:]
        elif line.startswith("\t") and who not in OURS and counts(bare(line)): theirs.setdefault(bare(line), (who, name.rsplit("/", 1)[-1]))

seen = same = 0
for path in sorted(fita.rglob("*.kt")):
    for number, line in enumerate(path.read_text().splitlines(), 1):
        b = bare(line)
        if not counts(b): continue
        seen += 1
        if b in theirs:
            same += 1
            who, name = theirs[b]
            print(f"{path.relative_to(fita)}:{number}  {line.strip()[:90]}   [{who}, {name}]")
print(f"{same} of {seen} lines are the same as someone else's")
