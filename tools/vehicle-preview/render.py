# Offline preview of sample vehicles. Run: java -cp build/classes/java/main:build/classes/java/test dev.primordia.core.VehicleMeshExport > pieces.txt; python3 render.py OUT_DIR pieces.txt
import numpy as np, sys
from PIL import Image, ImageDraw, ImageFont
FIX = {'WOOD':0xA0784A,'DARK_WOOD':0x5C3E22,'IRON':0xB8BCC2,'DIAMOND':0x5FE3D6,'COPPER':0xC9744A,'REDSTONE':0xB0201A,'GLOW':0xFFD27A}
def rgb(h): return np.array([(h>>16)&255,(h>>8)&255,h&255],float)
def load(path):
    out={}; cur=None
    for ln in open(path):
        if ln.startswith('#'):
            _,name,p,a,dom=ln.split(); cur=out[name]={'paint':int(p,16),'accent':int(a,16),'sea':dom=='SEA','pieces':[]}
        else:
            v=ln.split(); cur['pieces'].append(([float(x) for x in v[:6]],v[6],float(v[7])))
    return out
def boxes(v):
    for (x,y,z,hx,hy,hz),role,turn in v['pieces']:
        c,s=np.cos(turn),np.sin(turn)
        ax,ay,az=np.array([1,0,0.]),np.array([0,c,s]),np.array([0,-s,c])
        col = rgb(v['paint']) if role=='PAINT' else rgb(v['accent']) if role=='ACCENT' else rgb(0xFFFFFF^v['paint']) if role=='CREST' else rgb(FIX[role])
        yield np.array([x,y,z]),ax*hx,ay*hy,az*hz,col,role=='GLOW'
def render(v,yaw=215,pitch=-26,S=2,W=640,H=480,scale=88):
    W*=S;H*=S;scale*=S
    ya,pa=np.radians(yaw),np.radians(pitch)
    Ry=np.array([[np.cos(ya),0,np.sin(ya)],[0,1,0],[-np.sin(ya),0,np.cos(ya)]])
    Rx=np.array([[1,0,0],[0,np.cos(pa),-np.sin(pa)],[0,np.sin(pa),np.cos(pa)]])
    R=Rx@Ry
    light=np.array([0.4,0.9,-0.5]);light/=np.linalg.norm(light)
    img=np.zeros((H,W,3));img[:]=[0.80,0.88,0.95]
    zb=np.full((H,W),-1e9)
    cx,cy=W/2,H*0.62
    def quad(P,col,n,glow=False,shade=True):
        Q=(R@P.T).T
        nn=R@n
        if nn[2]>0 and shade: return
        pts=np.stack([cx+Q[:,0]*scale, cy-Q[:,1]*scale],1)
        x0,x1=int(max(0,pts[:,0].min())),int(min(W-1,pts[:,0].max()+1)); y0,y1=int(max(0,pts[:,1].min())),int(min(H-1,pts[:,1].max()+1))
        if x0>=x1 or y0>=y1: return
        X,Y=np.meshgrid(np.arange(x0,x1)+0.5,np.arange(y0,y1)+0.5)
        for tri in ((0,1,2),(0,2,3)):
            a,b,c=pts[list(tri)];za,zb_,zc=-Q[list(tri),2]
            d=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(d)<1e-9: continue
            l1=((b[1]-c[1])*(X-c[0])+(c[0]-b[0])*(Y-c[1]))/d; l2=((c[1]-a[1])*(X-c[0])+(a[0]-c[0])*(Y-c[1]))/d; l3=1-l1-l2
            m=(l1>=-1e-6)&(l2>=-1e-6)&(l3>=-1e-6)
            z=l1*za+l2*zb_+l3*zc
            sub=zb[y0:y1,x0:x1]; upd=m&(z>sub)
            sub[upd]=z[upd]
            k=1.0 if glow else 0.55+0.45*max(0,float(np.dot(n,light)))
            img[y0:y1,x0:x1][upd]=np.clip(col/255*k,0,1)
    # ground
    g=6.0; gy=0.25 if v['sea'] else 0.0
    gcol=rgb(0x3F76B5) if v['sea'] else rgb(0x6FA04A)
    quad(np.array([[-g,gy,-g],[g,gy,-g],[g,gy,g],[-g,gy,g]]),gcol,np.array([0,1,0.]),shade=False)
    if not v['sea']:
        quad(np.array([[-1.6,0.01,-g],[1.6,0.01,-g],[1.6,0.01,g],[-1.6,0.01,g]]),rgb(0x9C8A5E),np.array([0,1,0.]),shade=False)
    for c,a,b,d,col,glow in boxes(v):
        corners=lambda sx,sy,sz: c+sx*a+sy*b+sz*d
        for axis,vec,others in ((0,a,(b,d)),(1,b,(a,d)),(2,d,(a,b))):
            for sgn in (-1,1):
                n=vec/np.linalg.norm(vec)*sgn
                o1,o2=others
                cen=c+sgn*vec
                P=np.array([cen-o1-o2,cen+o1-o2,cen+o1+o2,cen-o1+o2])
                quad(P,col,n,glow)
    im=Image.fromarray((img*255).astype(np.uint8)).resize((W//S,H//S),Image.LANCZOS)
    return im
vs=load(sys.argv[2] if len(sys.argv) > 2 else 'pieces.txt')
out=sys.argv[1]
names={'cargo-wagon':'Cargo wagon: wheels, 2 crates, spring engine','war-wagon-ram':'War wagon: ram, iron plating, engine, lantern',
 'catapult':'Catapult cart','skiff':'Skiff: sail with crest, crate, figurehead','legged-walker':'Walker: legs, banner mast, diamond plating','barge':'Barge: sail, oars, crate, banner mast'}
tiles=[]
for k,v in vs.items():
    im=render(v); im.save(f'{out}/{k}.png'); 
    d=ImageDraw.Draw(im); d.rectangle([0,0,640,26],fill=(30,22,14)); d.text((10,7),names[k],fill=(240,230,210)); tiles.append(im)
sheet=Image.new('RGB',(640*3,480*2))
for i,t in enumerate(tiles): sheet.paste(t,((i%3)*640,(i//3)*480))
sheet.save(f'{out}/00-all-vehicles.png')
