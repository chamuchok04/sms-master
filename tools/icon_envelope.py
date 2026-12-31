import sys
from PIL import Image, ImageDraw, ImageFilter
src, out = sys.argv[1], sys.argv[2]
im = Image.open(src).convert('RGBA')
S = 4  # supersample the mask for smooth edges
m = Image.new('L', (im.width*S, im.height*S), 0)
d = ImageDraw.Draw(m)
def rr(box, r): d.rounded_rectangle([v*S for v in box], radius=r*S, fill=255)
rr((195, 486, 1043, 1052), 92)   # envelope body and back panel
rr((305, 257, 938, 780), 52)     # the letter
m = m.resize(im.size, Image.LANCZOS)
fg = im.copy(); fg.putalpha(m)
fg = fg.crop((180, 240, 1058, 1068))
fg.save(out + '/envelope.png'); print(fg.size)
chk = Image.new('RGBA', fg.size, (200,30,30,255)); chk.alpha_composite(fg); chk.save(out + '/check.png')
