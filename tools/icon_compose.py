import sys
from PIL import Image, ImageDraw
env = Image.open(sys.argv[1]); out = sys.argv[2]
def fit(w): return env.resize((w, round(env.height * w / env.width)), Image.LANCZOS)
# Adaptive foreground: 108dp at 4x = 432 px, envelope inside the visible circle.
fg = Image.new('RGBA', (432, 432), (0,0,0,0)); e = fit(216)
fg.alpha_composite(e, ((432 - e.width)//2, (432 - e.height)//2 + 2)); fg.save(out + '/ic_launcher_fg.png', optimize=True)
# Gradient like the icon tile: #359FFA top-left -> #1B58D6 -> #173DB1 bottom-right.
def grad(n):
    import numpy as np
    y, x = np.mgrid[0:n, 0:n] / (n - 1)
    t = (x + y) / 2
    c0, c1, c2 = np.array([0x35,0x9F,0xFA]), np.array([0x1B,0x58,0xD6]), np.array([0x17,0x3D,0xB1])
    t3 = t[..., None]
    rgb = np.where(t3 < 0.5, c0 + (c1 - c0) * (t3 / 0.5), c1 + (c2 - c1) * ((t3 - 0.5) / 0.5))
    a = np.dstack([rgb, np.full((n, n, 1), 255)]).astype('uint8')
    return Image.fromarray(a, 'RGBA')
play = grad(512); e = fit(374)
play.alpha_composite(e, ((512 - e.width)//2, (512 - e.height)//2 + 4)); play.convert('RGB').save(out + '/SMS-Master-Play-icon-512.png', optimize=True)
# Previews of the launcher icon under a circle and a rounded-square mask.
for name, shape in (('circle', 'c'), ('squircle', 's')):
    base = grad(432); base.alpha_composite(fg)
    m = Image.new('L', (432, 432), 0); d = ImageDraw.Draw(m)
    inset = 36  # 108dp canvas, 72dp visible
    if shape == 'c': d.ellipse([inset, inset, 432-inset, 432-inset], fill=255)
    else: d.rounded_rectangle([inset, inset, 432-inset, 432-inset], radius=90, fill=255)
    pv = Image.new('RGBA', (432, 432), (255,255,255,255)); pv.paste(base, (0,0), m); pv.save(out + f'/launcher-preview-{name}.png')
