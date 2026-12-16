import sys; sys.path.insert(0,__import__('os').path.dirname(__file__))
from kit import RAMP
from PIL import Image
out=sys.argv[1]
def img(): return Image.new('RGBA',(16,16),(0,0,0,0))
def put(im,x,y,mat,t): im.putpixel((x,y),RAMP[mat][t]+(255,))
# trough top: rim + hay/greens
im=img()
for y in range(16):
  for x in range(16):
    if x in(1,14) or y in(2,13): put(im,x,y,'wood',1)
    elif x in(0,15) or y in(0,1,14,15): put(im,x,y,'wood',3)
    else: put(im,x,y,'green',[0,1,2,1][(x*3+y*5)%4])
for (x,y) in [(4,5),(9,7),(6,10),(11,4),(12,10)]: put(im,x,y,'red',1); put(im,x+1,y,'red',2)
for (x,y) in [(3,8),(8,4),(10,11)]: put(im,x,y,'gold',1); put(im,x,y+1,'gold',2)
im.save(out+'/feeding_trough_top.png')
im=img()
for y in range(16):
  for x in range(16):
    t=1 if y%4 else 3
    if y%4==1: t=0
    if (x+ (y//4)*5)%8==0 and y%4: t=3
    put(im,x,y,'wood',t)
im.save(out+'/feeding_trough_side.png')
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'wood',2 if (x+y)%6 else 3)
im.save(out+'/feeding_trough_bottom.png')
# scent post side: wood with claw gashes
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'wood',[1,2,1,2,2,1][x%6] if (y+x)%7 else 3)
for gx in (2,4,6):
  for i in range(5): put(im,gx+i//2,4+i,'dark',3)
for (x,y) in [(9,12),(10,2)]: put(im,x,y,'teal',1)
im.save(out+'/scent_post_side.png')
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'wood',1 if (x-7.5)**2+(y-7.5)**2<20 else 2)
im.save(out+'/scent_post_top.png')
# skull: bone with eye sockets, use 6x6 area mapped on faces anyway full 16
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'bone',1 if (x+y)%5 else 2)
for (x,y) in [(3,6),(4,6),(3,7),(4,7),(11,6),(12,6),(11,7),(12,7)]: put(im,x,y,'dark',4)
for x in range(5,11,2): put(im,x,12,'bone',3)
for x in range(16): put(im,x,15,'bone',3)
im.save(out+'/scent_post_skull.png')
