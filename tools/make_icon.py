import sys
import numpy as np
from PIL import Image
root = sys.argv[1]
tex = root + '/pack/HytaleMod_TriOrb/Common/Items/Projectiles/'
S = 512
ys, xs = np.mgrid[0:S, 0:S].astype(float)
r = np.hypot(xs - S / 2, ys - S * 0.45) / (S / 2)
bg = np.dstack([10 + 28 * np.exp(-r * 2), 8 + 16 * np.exp(-r * 2), 24 + 55 * np.exp(-r * 2), np.full_like(r, 255)]).astype(np.uint8)
img = Image.fromarray(bg, 'RGBA')
def orb(name, size, cx, cy):
    o = Image.open(tex + name).convert('RGBA').resize((size, size), Image.LANCZOS)
    img.alpha_composite(o, (int(cx - size / 2), int(cy - size / 2)))
# Персонаж по центру, фиолетовый в свободном верхнем правом углу, синий и красный у рук.
gojo = Image.open(root + '/dist/curseforge/src/gojo_cut.png').convert('RGBA')
h = 400; w = int(gojo.width * h / gojo.height)
gojo = gojo.resize((w, h), Image.LANCZOS)
img.alpha_composite(gojo, ((S - w) // 2, S - h + 10 if S - h + 10 + h <= S else S - h))
orb('TriOrb_Blue.png', 210, 105, 395)
orb('TriOrb_Red.png', 210, 410, 395)
orb('TriOrb_Purple_Laser.png', 250, 405, 115)
img.save(root + '/dist/curseforge/icon.png')
img.resize((400, 400), Image.LANCZOS).save(root + '/dist/curseforge/icon_400.png')