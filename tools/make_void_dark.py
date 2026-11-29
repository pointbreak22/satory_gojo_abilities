import sys
import numpy as np
from PIL import Image
out = sys.argv[1]
W, H = 960, 540
ys, xs = np.mgrid[0:H, 0:W].astype(float)
X = (xs - W / 2) / (W / 2); Y = (ys - H / 2) / (H / 2)
R = np.hypot(X, Y * 0.9)
a = np.clip(0.5 + 0.45 * R ** 1.6, 0, 0.96)
img = np.dstack([np.full_like(R, 2), np.full_like(R, 3), np.full_like(R, 10), a * 255]).astype(np.uint8)
Image.fromarray(img, 'RGBA').save(out + '/Common/ScreenEffects/TriOrb_Void.png')