import sys,math; sys.path.insert(0,__import__('os').path.dirname(__file__))
from kit import C
out=sys.argv[1]
# ---- Call Horn: curled ram horn, bell at top right, teal-wrapped mouthpiece at bottom left, leather strap
c=C(); cx,cy,R=7.3,8.4,4.7
for y in range(16):
  for x in range(16):
    px,py=x+.5,y+.5; dx,dy=px-cx,cy-py; r=math.hypot(dx,dy); a=math.degrees(math.atan2(dy,dx))
    # angle runs from 235 (tip, lower left) counterclockwise? go clockwise: tip at 235 -> top 90 -> bell at -35
    a2=a if a>-90 else a+360
    if not (-10<=a2<=215): continue
    t=(215-a2)/225  # 0 tip .. 1 bell
    w=1.2+2.2*t**1.4+(2.6*(t-0.8)/0.2 if t>0.8 else 0)
    d=r-R
    if abs(d)<=w/2:
      tone=1 if d>w*0.15 else (2 if d>-w*0.2 else 3)
      if int(t*11)%2==1 and tone<3: tone+=1   # ridges
      mat='bone'
      if t<0.16: mat='teal'; tone=1 if d>0 else 2
      c.set(x,y,mat,tone)
# bell opening
bell=[p for p in c.m if math.degrees(math.atan2(cy-p[1]-.5,p[0]+.5-cx))<-4 and c.m[p][0]=='bone']
for p in bell: c.set(*p,'dark',3 if abs(math.hypot(p[0]+.5-cx,cy-p[1]-.5)-R)<1.0 else 4)

# strap
for x,y in [(3,12),(4,13),(5,14),(6,14),(7,14),(8,14),(9,14),(10,13),(11,12)]: c.set(x,y,'wood',3)
c.outline(); c.img().save(out+'/call_horn.png')

# ---- Feeding Trough
c=C()
c.grid([
"................",
"................",
"....g.G.r.......",
"..gGgGgGRgGg.g..",
".GgGgRgGgGgGgG..",
"WWWWWWWWWWWWWWW.",
"WAAAAAAAAAAAAAW.",
"wbbbbbbbbbbbbbw.",
"wBBBBBBBBBBBBBw.",
"wbbbbbbbbbbbbbw.",
"wcccccccccccccw.",
".l..........l...",
".l..........l...",
".L..........L...",
"................",
"................"],{
 'W':('wood',1),'A':('wood',0),'b':('wood',2),'B':('wood',3),'c':('wood',3),'w':('wood',3),
 'g':('green',0),'G':('green',1),'r':('red',1),'R':('red',2),'l':('dark',1),'L':('dark',2)})
for x in (3,7,11): 
  for y in (7,8,9): c.set(x,y,'dark',2)
c.set(3,6,'gold',1);c.set(7,6,'gold',1);c.set(11,6,'gold',1)
c.outline(); c.img().save(out+'/feeding_trough.png')

# ---- Scent Post: clawed stake, fur tuft and teal scent
c=C()
c.grid([
"................",
".....FFFF.......",
".....FkFkF......",
"......SSS.......",
"......ssS.......",
"......sxS....a..",
"......SsS...a...",
"......sxS.......",
"......ssS..a....",
"......sxS.......",
"......SsS.......",
"......ssS.......",
"....g.sSS.g.....",
"...gGgsSSgGg....",
"..GgGgGgGgGgG...",
"................"],{
 'S':('wood',2),'s':('wood',1),'x':('dark',3),'F':('bone',1),'k':('dark',4),
 'g':('green',0),'G':('green',1),'a':('teal',1)})

c.set(2,7,'teal',0);c.set(12,4,'teal',0);c.set(3,10,'teal',2);c.set(13,9,'teal',2)
c.outline(skip=('teal',)); c.img().save(out+'/scent_post.png')

# ---- Barter Stump: rings on top, bark, two goods
c=C()
c.grid([
"................",
"................",
"...rR......aA...",
"...RRr....aAA...",
"..TTTTTTTTTTTT..",
".TtTTTtttTTTtTT.",
".TTttTTTTTttTTT.",
".TTTttttttttTTT.",
".bBbbBbbBbbBbbb.",
".bbBbbBbbBbbBbb.",
".bBbbBbbBbbBbbb.",
".bbBbbBbbBbbBbb.",
"bbBbbBbbBbbBbbbb",
"rr.............r",
"................",
"................"],{
 'T':('wood',0),'t':('wood',2),'b':('wood',3),'B':('dark',2),'r':('red',1),'R':('red',2),'a':('teal',1),'A':('teal',2)})
c.m.pop((0,13));c.m.pop((1,13));c.m.pop((15,13))
c.set(0,12,'dark',2);c.set(15,12,'dark',2)
c.outline(); c.img().save(out+'/barter_stump.png')

# ---- Hide Drum with stick
c=C()
c.grid([
"................",
"................",
"...hhhhhhhhh....",
"..hHHHHHHHHHh...",
"..hHHHhhHHHHh...",
"..WWWWWWWWWWW...",
"..wLwwwLwwwLw...",
"..ttttttttttt...",
"..wwLwLwLwLww...",
"..wLwwwLwwwLw...",
"..wwwwwwwwwww...",
"..WWWWWWWWWWW...",
"................",
"................",
"................",
"................"],{
 'h':('hide',1),'H':('hide',0),'W':('wood',3),'w':('wood',1),'L':('hide',3),'t':('teal',1)})
for y in (6,7,8,9): c.set(1,y,'bone',1); c.set(13,y,'bone',2)
c.outline(); c.img().save(out+'/hide_drum.png')

# ---- Species Banner: pole, crossbar, cloth with eye and zigzag, fringe
c=C()
c.grid([
".PPPPPPPPPPPPP..",
"..tTTTTTTTTTt...",
"..tTTTTTTTTTt...",
"..tTTTbbbTTTt...",
"..tTTbbkbbTTt...",
"..tTTTbbbTTTt...",
"..tTTTTTTTTTt...",
"..tRTRTRTRTRt...",
"..tTRTRTRTRTt...",
"..tTTTTTTTTTt...",
"..tTTTTTTTTTt...",
"..t.t.t.t.t.t...",
"................",
"................",
"................",
"................"],{
 'P':('wood',1),'t':('teal',2),'T':('teal',1),'b':('bone',1),'k':('dark',4),'R':('red',1)})
for y in range(1,16): c.set(14,y,'dark',1)
c.outline(); c.img().save(out+'/species_banner.png')

# ---- Reed Flute: a cut reed on the diagonal, finger holes, teal binding, a feather tied near the mouthpiece
c=C()
c.grid([
"................",
"............RR..",
"...........RrR..",
"..........RrR...",
".........RoR....",
"........RrR.....",
".......RoR......",
"..f...RrR.......",
"..ff.RoR........",
"...fTTR.........",
"...TTR..........",
"..RrT...........",
".RrR............",
".RR.............",
"................",
"................"],{
 'R':('green',1),'r':('green',0),'o':('dark',3),'T':('teal',1),'f':('bone',1)})
c.outline(); c.img().save(out+'/reed_flute.png')

# ---- Tusk Horn: a curved tusk, wide bell up right, hide grip and a strap
c=C()
c.grid([
"................",
"..........BBBd..",
".........BbbDd..",
"........BbbBd...",
".......BbbB.....",
"......BbbB......",
".....BbbB.......",
"....hhbB........",
"...BhhB.........",
"..BbBh..........",
"..BB..w.........",
".BB....w........",
".B......ww......",
"..........w.....",
"................",
"................"],{
 'B':('bone',2),'b':('bone',0),'D':('dark',3),'d':('dark',2),'h':('hide',1),'w':('wood',3)})
c.outline(); c.img().save(out+'/tusk_horn.png')
