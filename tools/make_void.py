import sys, math
import numpy as np
from PIL import Image
out = sys.argv[1]
N = 128
ys, xs = np.mgrid[0:N, 0:N].astype(float)
X = (xs - (N - 1) / 2) / (N / 2); Y = (ys - (N - 1) / 2) / (N / 2)
R = np.hypot(X, Y); A = np.arctan2(Y, X)
def save(rgb, a, name):
    a = np.clip(a * np.clip((1 - R) / 0.25, 0, 1), 0, 1)
    img = np.dstack([np.clip(rgb, 0, 1), a])
    Image.fromarray((img * 255).astype(np.uint8), 'RGBA').resize((64, 64), Image.LANCZOS).save(out + '/' + name)
# Звезда: яркая точка, мягкое свечение и четыре луча.
core = np.exp(-(R / 0.06) ** 2)
glow = np.exp(-(R / 0.3) ** 2) * 0.5
spikes = (np.exp(-(np.abs(X) / 0.02) ** 2) + np.exp(-(np.abs(Y) / 0.02) ** 2)) * np.exp(-R / 0.35) * 0.9
a = np.clip(core + glow + spikes, 0, 1)
rgb = np.dstack([np.ones_like(R) * 0.92, np.ones_like(R) * 0.95, np.ones_like(R)])
save(rgb, a, 'TriOrb_Void_Star.png')
# Вихрь: закрученная бело-голубая дымка с тёмной серединой.
rng = np.random.default_rng(3)
g = rng.random((9, 9))
from PIL import ImageFilter
n = np.asarray(Image.fromarray((g * 255).astype(np.uint8)).resize((N, N), Image.BICUBIC).filter(ImageFilter.GaussianBlur(4)), float) / 255
swirl = 0.5 + 0.5 * np.sin(A * 3 + R * 9 + n * 4)
ring = np.exp(-((R - 0.55) / 0.22) ** 2)
a = np.clip(swirl * ring * (0.6 + 0.5 * n), 0, 1) * 0.85
rgb = np.dstack([0.78 + 0.2 * swirl, 0.86 + 0.12 * swirl, np.ones_like(R)])
save(rgb, a, 'TriOrb_Void_Wisp.png')