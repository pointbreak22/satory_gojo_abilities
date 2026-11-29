import sys
from collections import deque
import numpy as np
from PIL import Image, ImageFilter
root = sys.argv[1]
im = Image.open(root + '/dist/curseforge/src/gojo_skin.png').convert('RGB')
src = np.asarray(im).astype(int)
H, W = src.shape[:2]
r, g, b = src[..., 0], src[..., 1], src[..., 2]
fg = ~((b - r > 22) & (b > 150))

def fill(mask, seeds):
    seen = np.zeros_like(mask, bool)
    q = deque(s for s in seeds if mask[s])
    for s in q: seen[s] = True
    while q:
        y, x = q.popleft()
        for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            ny, nx = y + dy, x + dx
            if 0 <= ny < H and 0 <= nx < W and mask[ny, nx] and not seen[ny, nx]:
                seen[ny, nx] = True; q.append((ny, nx))
    return seen

fig = fill(fg, [(300, 280), (120, 270), (200, 260)])
border = [(0, x) for x in range(W)] + [(H - 1, x) for x in range(W)] + [(y, 0) for y in range(H)] + [(y, W - 1) for y in range(H)]
outside = fill(~fig, border)
keep = ~outside
alpha = Image.fromarray((keep * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.7))
out = im.convert('RGBA'); out.putalpha(alpha)
bbox = Image.fromarray((keep * 255).astype(np.uint8)).getbbox()
out = out.crop(bbox); out.save(root + '/dist/curseforge/src/gojo_cut.png'); print(bbox, out.size, fig.mean())