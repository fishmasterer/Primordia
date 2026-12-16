import sys; sys.path.insert(0,__import__('os').path.dirname(__file__))
from kit import RAMP
from PIL import Image
out=sys.argv[1]
def img(): return Image.new('RGBA',(16,16),(0,0,0,0))
def put(im,x,y,c): im.putpixel((x,y),c+(255,))
g=lambda v:(v,v,v)
# cloth base (greyscale for tint): x 2..13, y 0..15 with fringe bottom
im=img()
for y in range(16):
  for x in range(16):
    if y==15 and x%2: continue
    v=235 if (x+y)%7 else 215
    if x in (0,15): v=170
    if y==14: v=190
    put(im,x,y,g(v))
im.save(out+'/species_banner_cloth.png')
# accent overlay: zigzag band + eye ring
im=img()
for x in range(16):
  y=9+(x%4 if x%4<2 else 4-x%4)
  put(im,x,y,g(230)); put(im,x,y+1,g(200))
for (x,y) in [(6,2),(7,2),(8,2),(9,2),(5,3),(10,3),(5,4),(10,4),(5,5),(10,5),(6,6),(7,6),(8,6),(9,6)]: put(im,x,y,g(230))
im.save(out+'/species_banner_accent.png')
# detail: eye (untinted bone + pupil)
im=img()
for (x,y) in [(6,3),(7,3),(8,3),(9,3),(6,4),(9,4),(6,5),(7,5),(8,5),(9,5)]: put(im,x,y,RAMP['bone'][1])
for (x,y) in [(7,4),(8,4)]: put(im,x,y,RAMP['dark'][4])
im.save(out+'/species_banner_eye.png')
