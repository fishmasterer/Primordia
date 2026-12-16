from PIL import Image
import math
H=lambda s:tuple(int(s[i:i+2],16) for i in (0,2,4))
RAMP={
 'bone':['fbf6e6','ede3c8','d2c09a','a8916a','5e4b33'],
 'wood':['e2b866','c99a5e','b07a4a','8a5a34','4a3010'],
 'dark':['8a5a34','7a5030','5a2e10','4a2e18','2a170c'],
 'teal':['b4f5ec','5ce1cf','36b3a4','1b7f73','0e3e3a'],
 'green':['86c25a','5e9a3a','3e6e2a','2e5420','1e3a14'],
 'red':['ff9aa0','e2505e','b8452e','8e3b4a','4a0e1a'],
 'gold':['f4dc9c','e9c46a','b8913f','7a5a22','4a3420'],
 'hide':['f0d8b0','d8b088','b48a62','8a6238','4a2e18'],
}
RAMP={k:[H(c) for c in v] for k,v in RAMP.items()}
class C:
  def __init__(s): s.m={}
  def set(s,x,y,mat,t):
    if 0<=x<16 and 0<=y<16: s.m[(x,y)]=(mat,max(0,min(4,t)))
  def grid(s,rows,key):
    for y,r in enumerate(rows):
      for x,ch in enumerate(r):
        if ch in key: s.set(x,y,*key[ch])
  def outline(s,skip=()):
    add={}
    for (x,y),(mat,t) in s.m.items():
      if mat in skip: continue
      for dx,dy in((1,0),(-1,0),(0,1),(0,-1)):
        q=(x+dx,y+dy)
        if q not in s.m and 0<=q[0]<16 and 0<=q[1]<16: add[q]=(mat,4)
    s.m.update(add)
  def img(s):
    im=Image.new('RGBA',(16,16),(0,0,0,0))
    for (x,y),(mat,t) in s.m.items(): im.putpixel((x,y),RAMP[mat][t]+(255,))
    return im
