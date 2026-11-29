"""Собирает один файл мода для CurseForge: плагин и ассеты в одном .jar.

Берёт ассеты из pack/HytaleMod_TriOrb (без служебных комментариев "$Comment" и без неиспользуемых
файлов прошлых версий), классы плагина из plugin/classes и пишет dist/TriOrb-<версия>.jar
с manifest.json, у которого IncludesAssetPack = true.

Запуск: py -I tools/package_curseforge.py <корень проекта> <версия>
"""
import json
import re
import sys
import zipfile
from pathlib import Path

root = Path(sys.argv[1])
version = sys.argv[2]
pack = root / "pack" / "HytaleMod_TriOrb"
classes = root / "plugin" / "classes"
dist = root / "dist"
dist.mkdir(exist_ok=True)
out = dist / f"TriOrb-{version}.jar"

# Файлы прошлых версий, на которые больше ничто не ссылается.
SKIP = [
    re.compile(r"Particles/TriOrb/(Spawners/)?TriOrb_(Blue|Red)_(Fly_T\d|Hand(_\d)?)\.particle"),
    re.compile(r"TriOrb_Toggle\.json$"),
    re.compile(r"^README\.md$"),
    re.compile(r"^manifest\.json$"),
]

manifest = {
    "Group": "com.pointbreak22",
    "Name": "TriOrb",
    "Version": version,
    "Description": "Gojo-inspired abilities: Blue (pull), Red (push), Purple beam, Unlimited Void domain, Infinity and blink.",
    "Main": "com.pointbreak22.triorb.TriOrbPhysicsPlugin",
    "ServerVersion": ">=0.7.7 || >=0.8.0-pre.7",
    "IncludesAssetPack": True,
}


def clean_json(text: str) -> str:
    data = json.loads(text)

    def strip(o):
        if isinstance(o, dict):
            return {k: strip(v) for k, v in o.items() if not k.startswith("$Comment")}
        if isinstance(o, list):
            return [strip(v) for v in o]
        return o

    return json.dumps(strip(data), ensure_ascii=False, indent=2) + "\n"


count = 0
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("manifest.json", json.dumps(manifest, indent=2) + "\n")
    for f in sorted(classes.rglob("*.class")):
        z.write(f, f.relative_to(classes).as_posix())
        count += 1
    for f in sorted(pack.rglob("*")):
        if not f.is_file():
            continue
        rel = f.relative_to(pack).as_posix()
        if any(p.search(rel) for p in SKIP):
            continue
        if f.suffix in (".json", ".particlespawner", ".particlesystem", ".blockymodel", ".blockyanim"):
            z.writestr(rel, clean_json(f.read_text(encoding="utf-8-sig")))
        else:
            z.write(f, rel)
        count += 1
print(f"{out} ({count} files, {out.stat().st_size} bytes)")
