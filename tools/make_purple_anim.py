"""Анимации фиолетового: склейка шаров двумя руками и выстрел.

Зарядка (4 деления по 0.5 с, 60 кадров в секунду):
  0–0.5 с поднимается рука синего шара (кости R-*), 0.5–1.0 с рука красного (L-*),
  1.0–1.5 с ладони сходятся к середине, 1.5–2.0 с шары сливаются в фиолетовый.
Выстрел: обе руки выпрямляются вперёд, ладони вместе.

Плечо: поворот вверх-вперёд вокруг X (pitch), затем внутрь вокруг Y (yaw); предплечье: только pitch.
Запуск: py -I tools/make_purple_anim.py <папка анимаций TriOrb>
"""
import json
import math
import sys
from pathlib import Path

out = Path(sys.argv[1])


def quat(pitch_deg, yaw_deg=0.0):
    a = math.radians(pitch_deg) / 2
    b = math.radians(yaw_deg) / 2
    sx, cx, sy, cy = math.sin(a), math.cos(a), math.sin(b), math.cos(b)
    # q = qy(yaw) * qx(pitch)
    return {"x": round(cy * sx, 6), "y": round(cx * sy, 6), "z": round(-sy * sx, 6), "w": round(cy * cx, 6)}


def track(keys):
    return [{"time": t, "delta": d, "interpolationType": "smooth"} for t, d in keys]


def node(orient, pos=None):
    return {"position": track(pos or []), "orientation": track(orient), "shapeStretch": [], "shapeVisible": [], "shapeUvOffset": []}


def write(name, duration, nodes):
    data = {"formatVersion": 1, "duration": duration, "holdLastKeyframe": True, "nodeAnimations": nodes}
    (out / f"{name}.blockyanim").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def arms(fps):
    """Ключи зарядки для руки синего (R, внутрь +yaw) и красного (L, внутрь -yaw)."""
    rest, up = (-20, -65) if fps else (0, -45)
    inward, merged = (25, 30) if fps else (30, 35)
    blue = [(0, quat(rest)), (24, quat(up)), (60, quat(up)), (90, quat(up, inward)), (120, quat(up, merged))]
    red = [(0, quat(rest)), (30, quat(rest)), (54, quat(up)), (60, quat(up)), (90, quat(up, -inward)), (120, quat(up, -merged))]
    blue_fore = [(0, quat(0)), (24, quat(-90))]
    red_fore = [(0, quat(0)), (30, quat(0)), (54, quat(-90))]
    return blue, red, blue_fore, red_fore


for fps in (False, True):
    suffix = "_FPS" if fps else ""
    blue, red, blue_fore, red_fore = arms(fps)
    pos_r = [(0, {"x": -46, "y": -33, "z": 64})] if fps else None
    pos_l = [(0, {"x": 46, "y": -33, "z": 64})] if fps else None
    write("TriOrb_Purple_Charge" + suffix, 120, {
        "R-Arm": node(blue, pos_r), "R-Forearm": node(blue_fore),
        "L-Arm": node(red, pos_l), "L-Forearm": node(red_fore),
    })

    up = -65 if fps else -45
    merged = 30 if fps else 35
    straight, yaw = (-110, 20) if fps else (-90, 18)
    write("TriOrb_Purple_Beam" + suffix, 8, {
        "R-Arm": node([(0, quat(up, merged)), (8, quat(straight, yaw))], pos_r),
        "R-Forearm": node([(0, quat(-90)), (8, quat(0))]),
        "L-Arm": node([(0, quat(up, -merged)), (8, quat(straight, -yaw))], pos_l),
        "L-Forearm": node([(0, quat(-90)), (8, quat(0))]),
    })
print("ok")
