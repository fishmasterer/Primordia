"""Textured offline render of sample vehicles, the same way VehicleRenderer draws them: vanilla block textures
tiled once per block, tinted by the design's paint. Run: python3 render2.py OUT_DIR pieces.txt TEXTURE_DIR"""
import numpy as np, sys
from PIL import Image, ImageDraw
out, pieces, texdir = sys.argv[1], sys.argv[2], sys.argv[3]
TEX = {'PAINT':'birch_planks','ACCENT':'birch_planks','CLOTH':'white_wool','BANNER':'white_wool','CREST':'white_wool','WOOD':'oak_planks',
       'DARK_WOOD':'dark_oak_planks','IRON':'iron_block','DIAMOND':'diamond_block','COPPER':'copper_block','REDSTONE':'redstone_block','GLOW':'glowstone'}
cache={}
def tex(name, tint=None):
    k=(name,tint)
    if k not in cache:
        a=np.array(Image.open(f'{texdir}/{name}.png').convert('RGB'))[:16].astype(float)
        if tint is not None: a=a*np.array([(tint>>16)&255,(tint>>8)&255,tint&255])/255
        cache[k]=a
    return cache[k]
def load(path):
    vs={};cur=None
    for ln in open(path):
        if ln.startswith('#'):
            _,n,p,a,dom=ln.split();cur=vs[n]={'paint':int(p,16),'accent':int(a,16),'sea':dom=='SEA','pieces':[]}
        else:
            v=ln.split();cur['pieces'].append(([float(x) for x in v[:6]],v[6],float(v[7])))
    return vs
def tint(v,role):
    if role in ('PAINT','BANNER'): return v['paint']
    if role in ('ACCENT','CLOTH'): return v['accent']
    if role=='CREST': return 0xFFFFFF^v['paint']
    return None
def render(v,yaw=215,pitch=-26,S=2,W=640,H=480,scale=88):
    W*=S;H*=S;scale*=S
    ya,pa=np.radians(yaw),np.radians(pitch)
    R=np.array([[1,0,0],[0,np.cos(pa),-np.sin(pa)],[0,np.sin(pa),np.cos(pa)]])@np.array([[np.cos(ya),0,np.sin(ya)],[0,1,0],[-np.sin(ya),0,np.cos(ya)]])
    light=np.array([0.4,0.9,-0.5]);light/=np.linalg.norm(light)
    img=np.zeros((H,W,3));img[:]=[0.62,0.78,0.98]
    zb=np.full((H,W),-1e9);cx,cy=W/2,H*0.62
    def quad(P,UV,T,n,full=False,cull=True):
        Q=(R@P.T).T
        if cull and (R@n)[2]>0: return
        pts=np.stack([cx+Q[:,0]*scale,cy-Q[:,1]*scale],1)
        x0,x1=int(max(0,pts[:,0].min())),int(min(W-1,pts[:,0].max()+1));y0,y1=int(max(0,pts[:,1].min())),int(min(H-1,pts[:,1].max()+1))
        if x0>=x1 or y0>=y1: return
        X,Y=np.meshgrid(np.arange(x0,x1)+0.5,np.arange(y0,y1)+0.5)
        k=1.0 if full else 0.5+0.5*max(0,float(np.dot(n,light)))
        for tri in ((0,1,2),(0,2,3)):
            t=list(tri);a,b,c=pts[t];z3=-Q[t,2];uv=UV[t]
            d=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(d)<1e-9: continue
            l1=((b[1]-c[1])*(X-c[0])+(c[0]-b[0])*(Y-c[1]))/d;l2=((c[1]-a[1])*(X-c[0])+(a[0]-c[0])*(Y-c[1]))/d;l3=1-l1-l2
            m=(l1>=-1e-6)&(l2>=-1e-6)&(l3>=-1e-6)
            z=l1*z3[0]+l2*z3[1]+l3*z3[2]
            sub=zb[y0:y1,x0:x1];upd=m&(z>sub)
            if not upd.any(): continue
            sub[upd]=z[upd]
            u=(l1*uv[0,0]+l2*uv[1,0]+l3*uv[2,0])[upd];w=(l1*uv[0,1]+l2*uv[1,1]+l3*uv[2,1])[upd]
            px=(np.floor((u%1)*16).astype(int))%16;py=(np.floor((w%1)*16).astype(int))%16
            img[y0:y1,x0:x1][upd]=np.clip(T[py,px]/255*k,0,1)
    g=6.0
    if v['sea']:
        quad(np.array([[-g,0.25,-g],[g,0.25,-g],[g,0.25,g],[-g,0.25,g]]),np.array([[0,0],[12,0],[12,12],[0,12]],float),tex('water_still',0x3F76E4),np.array([0,1,0.]),cull=False)
    else:
        quad(np.array([[-g,0,-g],[g,0,-g],[g,0,g],[-g,0,g]]),np.array([[0,0],[12,0],[12,12],[0,12]],float),tex('grass_block_top',0x91BD59),np.array([0,1,0.]),cull=False)
        quad(np.array([[-1.5,0.01,-g],[1.5,0.01,-g],[1.5,0.01,g],[-1.5,0.01,g]]),np.array([[0,0],[3,0],[3,12],[0,12]],float),tex('dirt_path_top'),np.array([0,1,0.]),cull=False)
    for (x,y,z,hx,hy,hz),role,turn in v['pieces']:
        c_,s_=np.cos(turn),np.sin(turn)
        ax=[np.array([1,0,0.])*hx,np.array([0,c_,s_])*hy,np.array([0,-s_,c_])*hz];size=[2*hx,2*hy,2*hz]
        T=tex(TEX[role],tint(v,role));C=np.array([x,y,z])
        for axis in range(3):
            for sign in (-1,1):
                u,w=(axis+1)%3,(axis+2)%3
                if sign<0: u,w=w,u
                du,dw=ax[u],ax[w];c=C+sign*ax[axis]
                P=np.array([c-du-dw,c+du-dw,c+du+dw,c-du+dw])
                us,ws=max(size[u],1/16),max(size[w],1/16)
                n=ax[axis]*sign/np.linalg.norm(ax[axis])
                quad(P,np.array([[0,ws],[us,ws],[us,0],[0,0]]),T,n,full=role=='GLOW')
    return Image.fromarray((img*255).astype(np.uint8)).resize((W//S,H//S),Image.LANCZOS)
names={'cargo-wagon':'Cargo wagon: wheels, 2 crates, spring engine, awning','war-wagon-ram':'War wagon: ram, iron plating, engine, lantern',
 'catapult':'Catapult cart','skiff':'Skiff: sail with crest, crate, figurehead','legged-walker':'Walker: legs, banner mast, diamond plating','barge':'Barge: sail, oars, crate, banner mast'}
tiles=[]
for k,v in load(pieces).items():
    im=render(v);im.save(f'{out}/{k}.png')
    d=ImageDraw.Draw(im);d.rectangle([0,0,640,26],fill=(30,22,14));d.text((10,7),names[k],fill=(240,230,210));tiles.append(im)
sheet=Image.new('RGB',(1920,960))
for i,t in enumerate(tiles): sheet.paste(t,((i%3)*640,(i//3)*480))
sheet.save(f'{out}/00-all-vehicles.png')
