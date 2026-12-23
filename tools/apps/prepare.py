"""Makes assets/apps.json, the list Get Apps opens with before it has been online.

    python3 tools/apps/prepare.py <a clone of RJNY/Obtainium-Emulation-Pack>

The pack is in the public domain. FITA reads its newest release by itself.
"""
import json, sys
from pathlib import Path
apps = []
for f in sorted(Path(sys.argv[1], "src/apps").glob("*.json")):
    a = json.loads(f.read_text()); meta = a.pop("meta", None) or {}
    if meta.get("excludeFromExport"): continue
    apps.append(a)
out = Path(__file__).resolve().parents[2] / "app/src/main/assets/apps.json"
out.write_text(json.dumps({"apps": apps}, separators=(",", ":"), ensure_ascii=False)); print(len(apps), out.stat().st_size)
