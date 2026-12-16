import sys,math,random; sys.path.insert(0,__import__('os').path.dirname(__file__))
from kit import RAMP
from PIL import Image
out=sys.argv[1]; random.seed(7)
def img(): return Image.new('RGBA',(16,16),(0,0,0,0))
def put(im,x,y,mat,t): im.putpixel((x,y),RAMP[mat][t]+(255,))
# stump top: rings
im=img()
for y in range(16):
  for x in range(16):
    r=math.hypot(x-7.5,y-7.5)
    if r>7.0: put(im,x,y,'dark',2 if (x+y)%3 else 3)           # bark rim
    elif r>6.2: put(im,x,y,'wood',3)
    else:
      ring=int(r*1.1+0.3*math.sin(math.atan2(y-7.5,x-7.5)*3))%2
      put(im,x,y,'wood',1 if ring==0 else 2)
put(im,7,7,'wood',3); put(im,8,8,'wood',3)
for x,y in [(10,5),(11,6),(12,7)]: put(im,x,y,'wood',3)  # crack
im.save(out+'/barter_stump_top.png')
# stump side: bark
im=img()
for y in range(16):
  for x in range(16):
    groove = (x%4==0) or (x%4==1 and (y+x)%5==0)
    t = 3 if groove else (1 if (x%4==2 and y%6<3) else 2)
    put(im,x,y,'dark',t)
for x in range(16): put(im,x,15,'dark',3)
for (x,y) in [(5,6),(6,7),(13,3),(14,4),(9,11)]: put(im,x,y,'green',1)   # moss
im.save(out+'/barter_stump_side.png')
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'dark',3 if (x*7+y*3)%5==0 else 2)
im.save(out+'/barter_stump_bottom.png')
# feast cake top
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'bone',1 if (x+y*3)%7 else 0)
for x in range(16): put(im,x,0,'bone',2); put(im,x,15,'bone',2)
for y in range(16): put(im,0,y,'bone',2); put(im,15,y,'bone',2)
for (x,y) in [(3,3),(8,2),(12,4),(5,7),(10,8),(3,11),(8,12),(12,11),(7,5),(12,13)]:
  put(im,x,y,'red',1); put(im,x+1,y,'red',2); put(im,x,y+1,'red',2); put(im,x+1,y+1,'red',3)
  put(im,x,y,'red',0) if (x+y)%2 else None
for (x,y) in [(5,3),(10,5),(6,10),(11,10),(2,8)]: put(im,x,y,'green',1)
im.save(out+'/feast_cake_top.png')
# side: content in rows 8..15
im=img()
for y in range(8,16):
  for x in range(16):
    if y==8: put(im,x,y,'bone',1)
    elif y==9: put(im,x,y,'red',1 if x%3 else 2) if x%4!=3 else put(im,x,y,'bone',1)
    elif y==12: put(im,x,y,'red',2 if x%2 else 1)
    elif y==15: put(im,x,y,'wood',3)
    else: put(im,x,y,'wood',0 if (x+y)%4 else 1)
im.save(out+'/feast_cake_side.png')
im=img()
for y in range(8,16):
  for x in range(16):
    if y==8: put(im,x,y,'bone',1)
    elif y==12: put(im,x,y,'red',1)
    elif y==15: put(im,x,y,'wood',3)
    else: put(im,x,y,'gold',0 if (x*3+y)%5 else 1)
im.save(out+'/feast_cake_inside.png')
im=img()
for y in range(16):
  for x in range(16): put(im,x,y,'wood',3 if (x+y)%5==0 else 2)
im.save(out+'/feast_cake_bottom.png')
