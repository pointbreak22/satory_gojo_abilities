"""Рисует текстуры шаров TriOrb (Red, Purple, Blue) как можно ближе к образцам из аниме и лист превью.

Текстура SIZE x SIZE с прозрачностью; квадрат-билборд в модели того же размера, поэтому картинка
ложится на него целиком при любом способе развёртки. Свечение считается как сложение энергии
по каналам с мягким насыщением 1 - exp(-E): яркие места уходят в белый, как на кадрах.
"""
import math
import random
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SIZE = 128
SS = 4
BIG = SIZE * SS

_ys, _xs = np.mgrid[0:BIG, 0:BIG].astype(np.float64)
_c = (BIG - 1) / 2
X = (_xs - _c) / (BIG / 2)
Y = (_ys - _c) / (BIG / 2)
R = np.hypot(X, Y)
A = np.arctan2(Y, X)


def value_noise(seed, freq):
    """Гладкий шум на сетке freq x freq, растянутый на весь кадр."""
    rng = np.random.default_rng(seed)
    grid = rng.random((freq + 3, freq + 3))
    gx = (X + 1) / 2 * freq
    gy = (Y + 1) / 2 * freq
    x0 = np.floor(gx).astype(int)
    y0 = np.floor(gy).astype(int)
    fx = gx - x0
    fy = gy - y0
    fx = fx * fx * (3 - 2 * fx)
    fy = fy * fy * (3 - 2 * fy)
    a = grid[y0, x0]
    b = grid[y0, x0 + 1]
    c = grid[y0 + 1, x0]
    d = grid[y0 + 1, x0 + 1]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def fbm(seed, base=4, octaves=5):
    out = np.zeros_like(R)
    amp, total = 1.0, 0.0
    for o in range(octaves):
        out += value_noise(seed + o * 101, base * 2 ** o) * amp
        total += amp
        amp *= 0.5
    return out / total


def swirl_noise(seed, twist, base=4, octaves=5):
    """Шум в закрученных координатах: даёт вихрь вокруг центра."""
    global X, Y
    ox, oy = X, Y
    ang = A + twist * (1 - np.clip(R, 0, 1))
    X, Y = R * np.cos(ang), R * np.sin(ang)
    try:
        return fbm(seed, base, octaves)
    finally:
        X, Y = ox, oy


def smooth(e0, e1, v):
    t = np.clip((v - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def bolt(draw, rng, start, angle, length, width, jitter=0.5, branch=0.25, depth=2):
    x, y = start
    steps = 9
    seg = length / steps
    for i in range(steps):
        angle += rng.uniform(-jitter, jitter)
        nx, ny = x + math.cos(angle) * seg, y + math.sin(angle) * seg
        draw.line([(x, y), (nx, ny)], fill=255, width=max(1, int(round(width * (1 - 0.65 * i / steps)))))
        if depth and rng.random() < branch:
            bolt(draw, rng, (nx, ny), angle + rng.choice([-1, 1]) * rng.uniform(0.5, 1.1),
                 length * rng.uniform(0.3, 0.5), width * 0.6, jitter, branch * 0.6, depth - 1)
        x, y = nx, ny


def lines(draw_fn, glow_blur):
    """Маска линий (ядро) и её размытое свечение, обе 0..1."""
    m = Image.new("L", (BIG, BIG), 0)
    draw_fn(ImageDraw.Draw(m))
    core = np.asarray(m, dtype=np.float64) / 255
    glow = np.asarray(m.filter(ImageFilter.GaussianBlur(glow_blur)), dtype=np.float64) / 255
    return core, glow


def emit(E, color, amount):
    for k in range(3):
        E[..., k] += color[k] * amount


def to_image(E, alpha_gain=1.0):
    E = E * smooth(0.98, 0.7, R)[..., None]
    rgb = 1 - np.exp(-E)
    lum = rgb.max(axis=2)
    alpha = np.clip(lum * alpha_gain, 0, 1)
    # Цвет без затемнения от прозрачности: делим на альфу, чтобы края не серели при смешивании.
    safe = np.where(alpha > 1e-4, alpha, 1)[..., None]
    rgb = np.clip(rgb / safe, 0, 1)
    img = np.dstack([rgb, alpha[..., None]])
    out = Image.fromarray((img * 255).astype(np.uint8), "RGBA")
    return out.resize((SIZE, SIZE), Image.LANCZOS)


def sparkles(rng, count, r_min, r_max, size):
    """Маска мелких искр-точек вокруг шара (ядро и свечение)."""
    def draw(d):
        for _ in range(count):
            a = rng.uniform(0, math.tau)
            r = rng.uniform(r_min, r_max) * BIG / 2
            x, y = _c + math.cos(a) * r, _c + math.sin(a) * r
            s = size * rng.uniform(0.5, 1.3)
            d.ellipse([x - s, y - s, x + s, y + s], fill=255)
    return lines(draw, SS * 1.5)


def rays(rng, count, r0, r1, width):
    """Маска тонких прямых лучей-бликов от центра."""
    def draw(d):
        for _ in range(count):
            a = rng.uniform(0, math.tau)
            ra = rng.uniform(r0, r0 + 0.05) * BIG / 2
            rb = rng.uniform(r1 * 0.6, r1) * BIG / 2
            d.line([(_c + math.cos(a) * ra, _c + math.sin(a) * ra), (_c + math.cos(a) * rb, _c + math.sin(a) * rb)],
                   fill=255, width=max(1, int(width)))
    return lines(draw, SS * 1.2)


def red(seed=5):
    """Красный («Обратная техника: Красный», кадры аниме): небольшой плотный алый шар на кончике пальца,
    тёмно-багровый центр с ярким алым ободом, мягкое розово-белое сияние вокруг и тонкие блики-лучи."""
    rng = random.Random(seed)
    E = np.zeros((BIG, BIG, 3))
    n = fbm(seed, 6)
    # Тело шара: насыщенный алый, к центру темнеет до багрового.
    body = smooth(0.30, 0.26, R)
    shade = 0.35 + 0.65 * smooth(0.0, 0.26, R)
    emit(E, (3.4, 0.08, 0.18), body * shade * (0.9 + 0.2 * n))
    # Яркий обод по краю шара.
    emit(E, (4.0, 0.7, 0.9), np.exp(-((R - 0.255) / 0.025) ** 2) * 1.2)
    # Небольшой блик ближе к центру.
    emit(E, (1.6, 0.4, 0.5), np.exp(-((X + 0.05) ** 2 + (Y + 0.06) ** 2) / 0.004) * 0.8)
    # Сияние: розово-белое у края шара, дальше алое.
    out = np.clip(R - 0.26, 0, None)
    emit(E, (2.4, 1.0, 1.3), np.exp(-out / 0.05) * smooth(0.22, 0.27, R))
    emit(E, (1.5, 0.05, 0.25), np.exp(-out / 0.18) * smooth(0.22, 0.27, R) * (0.8 + 0.4 * n))
    # Блики-лучи и слабые кольца вспышки.
    core, glow = rays(rng, 14, 0.28, 0.75, SS * 0.6)
    emit(E, (1.8, 0.7, 0.9), core * 0.8)
    emit(E, (1.2, 0.05, 0.2), glow)
    for rr in (0.45, 0.62):
        emit(E, (0.9, 0.15, 0.35), np.exp(-((R - rr) / 0.012) ** 2) * 0.35)
    return to_image(E)


def purple(seed=11):
    """Фиолетовый («Мнимая техника: Пустота», кадры аниме): ослепительно-белое ядро с рваным
    искрящимся краем, переходящее в насыщенный фиолетово-пурпурный, с молниями наружу."""
    rng = random.Random(seed)
    E = np.zeros((BIG, BIG, 3))
    n = swirl_noise(seed, 2.5, 6)
    grain = fbm(seed + 3, 24, 3)
    edge = R + 0.10 * (n - 0.5) + 0.05 * (grain - 0.5)
    # Белое ядро с рваным краем.
    emit(E, (3.2, 3.0, 3.4), smooth(0.24, 0.16, edge) * 1.4)
    # Фиолетовая оболочка.
    emit(E, (2.2, 0.35, 3.4), smooth(0.42, 0.22, edge) * (0.7 + 0.6 * n))
    emit(E, (1.0, 0.1, 2.2), np.exp(-np.clip(R - 0.35, 0, None) / 0.14) * smooth(0.25, 0.38, R))
    # Искры по краю ядра.
    core, glow = sparkles(rng, 70, 0.18, 0.46, SS * 0.9)
    emit(E, (2.6, 2.0, 3.0), core)
    emit(E, (1.2, 0.2, 2.0), glow * 0.8)

    def bolts(d):
        for _ in range(7):
            a = rng.uniform(0, math.tau)
            r0 = 0.22 * BIG / 2
            bolt(d, rng, (_c + math.cos(a) * r0, _c + math.sin(a) * r0), a,
                 rng.uniform(0.38, 0.5) * BIG / 2, SS * 1.3, jitter=0.55, branch=0.4)

    core, glow = lines(bolts, SS * 2.5)
    emit(E, (2.8, 2.3, 3.0), core)
    emit(E, (1.8, 0.25, 2.8), glow * 1.8)
    return to_image(E)


def blue(seed=7):
    """Синий («Лазурь», кадры аниме): бело-голубое раскалённое ядро, вокруг электрически-синее
    сияние с вихрем, тонкими разрядами и россыпью искр; в центре маленькая тёмная точка."""
    rng = random.Random(seed)
    E = np.zeros((BIG, BIG, 3))
    n = swirl_noise(seed, 4.5, 4)
    n2 = swirl_noise(seed + 7, 6.0, 8, 4)
    cloud = smooth(0.55, 0.22, R + 0.2 * (n - 0.5))
    emit(E, (0.1, 1.1, 3.0), cloud * (0.6 + 0.8 * n2))
    hot = smooth(0.30, 0.06, R + 0.15 * (n2 - 0.5))
    emit(E, (2.4, 3.2, 3.4), hot * 1.5)
    emit(E, (0.05, 0.35, 2.0), np.exp(-np.clip(R - 0.38, 0, None) / 0.14) * smooth(0.28, 0.45, R) * (0.6 + 0.6 * n))
    core, glow = sparkles(rng, 60, 0.3, 0.62, SS * 0.8)
    emit(E, (1.6, 2.6, 3.2), core * 0.9)
    emit(E, (0.1, 0.6, 2.0), glow * 0.8)

    def crackles(d):
        for _ in range(6):
            a = rng.uniform(0, math.tau)
            r0 = 0.3 * BIG / 2
            bolt(d, rng, (_c + math.cos(a) * r0, _c + math.sin(a) * r0), a + rng.uniform(-0.8, 0.8),
                 rng.uniform(0.15, 0.28) * BIG / 2, SS * 0.8, jitter=0.7, branch=0.3, depth=1)

    core, glow = lines(crackles, SS * 1.8)
    emit(E, (1.8, 2.8, 3.2), core)
    emit(E, (0.1, 0.7, 2.4), glow * 1.2)
    # Тёмная точка в самом центре, как на кадре.
    dot = np.exp(-((X - 0.02) ** 2 + (Y + 0.03) ** 2) / 0.0008)
    E *= (1 - 0.85 * dot)[..., None]
    emit(E, (0.0, 0.15, 0.9), dot * 0.6)
    return to_image(E)

def main(out_dir, preview):
    orbs = {"Red": red(), "Purple": purple(), "Blue": blue()}
    for name, img in orbs.items():
        img.save(f"{out_dir}/TriOrb_{name}.png")
    # Превью на тёмном фоне: каждый шар крупно и в натуральную величину.
    sheet = Image.new("RGBA", (3 * 290 + 20, 420), (22, 20, 26, 255))
    for i, name in enumerate(["Red", "Purple", "Blue"]):
        sheet.alpha_composite(orbs[name].resize((270, 270), Image.LANCZOS), (20 + i * 290, 10))
        sheet.alpha_composite(orbs[name], (20 + i * 290 + 71, 285))
    sheet.save(preview)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
