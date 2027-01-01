# Paints an original cheetah face: a colour map, a lit height map, then hair by hair. No photo is used.
import numpy as np, math, sys
from PIL import Image, ImageDraw, ImageFilter
N=1000; S=3; rng=np.random.default_rng(7)
Y,X=np.mgrid[0:N,0:N].astype(float); U=np.abs(X-500)   # everything is drawn for one side and mirrored
g=lambda cx,cy,sx,sy,rot=0:(lambda dx,dy:np.exp(-((dx*math.cos(rot)+dy*math.sin(rot))/sx)**2-((-dx*math.sin(rot)+dy*math.cos(rot))/sy)**2))(U-cx,Y-cy)
def bez(pts,n=60):
    p=np.array(pts,float); out=[]
    q=np.vstack([2*p[0]-p[1],p,2*p[-1]-p[-2]])
    for i in range(1,len(q)-2):
        for t in np.linspace(0,1,n,endpoint=False):
            a,b,c,d=q[i-1],q[i],q[i+1],q[i+2]
            out.append(.5*((2*b)+(-a+c)*t+(2*a-5*b+4*c-d)*t*t+(-a+3*b-3*c+d)*t**3))
    out.append(p[-1]); return np.array(out)
def line(pts,ws):   # soft mask of a stroke whose width changes
    c=bez(pts,16); w=np.interp(np.linspace(0,1,len(c)),np.linspace(0,1,len(ws)),ws); m=np.zeros((N,N))
    for (x,y),r in zip(c,w):
        x0,x1,y0,y1=[int(np.clip(v,0,N)) for v in (x-40,x+40,y-40,y+40)]
        d=np.hypot(X[y0:y1,x0:x1]-x,Y[y0:y1,x0:x1]-y); m[y0:y1,x0:x1]=np.maximum(m[y0:y1,x0:x1],np.clip((r-d)/2.5+.5,0,1))
    return np.maximum(m,m[:,::-1])
def blur(A,r):
    k=np.exp(-(np.arange(-3*r,3*r+1)/r)**2/2); k/=k.sum()
    for ax in (0,1): A=np.apply_along_axis(lambda v:np.convolve(np.pad(v,3*r,mode='edge'),k,'valid'),ax,A)
    return A
half=lambda pts:[(500+x,y) for x,y in pts]
# --- outline of the head: half-width at each height
ys=[118,135,165,210,270,340,420,500,580,650,720,780,830,870,892]
ws=[0,122,208,272,312,334,345,346,338,322,292,250,196,122,0]
W=np.interp(Y[:,0],ys,ws)[:,None]; head=(U<W)
earc=(302,205); ea=.62
dx,dy=U-earc[0],Y-earc[1]; ex=dx*math.cos(ea)+dy*math.sin(ea); ey=-dx*math.sin(ea)+dy*math.cos(ea)
neckw=np.interp(Y[:,0],[560,660,760,880,1000],[250,318,372,432,500])[:,None]; neck=(U<neckw)&(Y>560)
ear=((ex/84)**2+(ey/98)**2<1); earin=((ex/56)**2+((ey+4)/70)**2<1)
# --- colour
C=np.zeros((N,N,3)); mix=lambda col,m:C.__setitem__(slice(None),C*(1-np.clip(m,0,1)[...,None])+np.array(col,float)*np.clip(m,0,1)[...,None])
C[:]=(208,154,92)
mix((190,124,66),.75*g(0,340,120,150)); mix((222,170,104),.8*g(0,520,75,140))
mix((226,178,116),.8*g(270,330,110,120))
cream=(250,234,206); white=(252,246,236)
mix(cream,1.0*g(165,362,82,26,-.12)); mix(cream,1.0*g(205,505,72,50,.25)); mix(cream,.75*g(255,640,80,95))
mix(white,1.15*g(95,705,95,68)); mix(white,1.2*g(0,815,190,72)); mix((226,180,122),.55*g(0,620,62,40))
mix(cream,.6*g(300,560,40,120))
dark=(24,17,14)
spot=np.zeros((N,N))
def blob(x,y,rx,ry,rot,k=1.):
    for s in (1,-1):
        jx,jy=(rng.normal(0,3,2) if s<0 else (0,0)); cx=500+s*x+jx; cy=y+jy; r=rot*s
        dx,dy=X-cx,Y-cy; a=dx*math.cos(r)+dy*math.sin(r); b=-dx*math.sin(r)+dy*math.cos(r)
        np.maximum(spot,k*np.clip((1-np.sqrt((a/rx)**2+(b/ry)**2))*2.6+.25,0,1)*(np.sqrt((a/rx)**2+(b/ry)**2)<1.1),out=spot)
# brow marks and rows running up the forehead, small near the eyes and larger to the crown
for x,y,rx,ry in [(92,345,11,24),(100,292,12,21),(108,240,13,20),(118,188,13,18),(128,150,12,13),(52,322,6,12),(58,276,8,15),(62,228,10,17),(68,180,11,16),(74,142,11,12),(18,300,6,13),(20,252,8,16),(22,204,9,17),(24,160,10,14),(148,300,8,12),(158,256,11,15),(168,208,12,15),(180,168,11,11),(204,292,9,12),(214,248,12,14),(222,205,12,12),(252,316,11,13),(258,268,12,13),(30,350,4,8),(66,366,4,8),(286,355,11,14),(196,326,6,8)]:
    blob(x,y,rx,ry,math.atan2(x,(620-y))*.9)
for x,y,rx,ry in [(318,430,10,15),(322,490,13,17),(262,560,8,10),(292,560,13,15),(302,622,14,15),(262,640,10,11),(228,598,6,7),(272,694,15,14),(232,690,8,8),(236,744,15,12),(196,780,12,10),(222,640,6,7),(316,372,9,13)]:
    blob(x,y,rx,ry,-.35)
for r,y0 in ((0,668),(1,692),(2,716)):   # whisker roots
    for i in range(5): blob(62+i*17,y0+i*3,3.2,2.6,0,.7)
mix(dark,spot)
mix((58,36,24),.8*ear*(1-earin)*np.clip((ey+100)/90,0,1)*np.clip((ex+20)/60,0,1)); mix((238,212,176),.95*earin*np.clip((earin*1.)*1.2,0,1)); mix((96,64,44),.75*np.exp(-((ex+14)/26)**2-((ey-34)/42)**2)*earin)
nk=neck&~head&~ear; mix((205,146,82),nk*1.); mix((240,226,200),nk*np.exp(-(U/150)**2)*.9)
ns=spot.copy(); spot[:]=0
for row,y in enumerate(range(700,1010,52)):
    for k in range(-1,9): blob(34+k*66+(33 if row%2 else 0)+rng.normal(0,7),y+k*-9+rng.normal(0,7),17+rng.uniform(-3,4),20+rng.uniform(-4,4),.5)
mix(dark,spot*nk); spot[:]=ns
tear=line(half([(106,446),(98,490),(108,545),(142,602),(170,655),(170,705),(146,748),(120,776)]),[15,13,12,12,12,11,9,5])
outer=line(half([(214,424),(248,432),(272,458),(284,500),(292,540)]),[7,6,7,6,2]); rim=line(half([(104,444),(128,408),(165,394),(202,404),(220,426)]),[10,11,12,11,7])
rim=np.maximum(rim,line(half([(104,444),(130,456),(165,460),(198,448),(220,426)]),[10,8,8,8,7])); mouth=line(half([(0,742),(28,758),(66,768),(104,764),(128,748)]),[6,6,5,5,3]); phil=line(half([(0,690),(0,716),(0,744)]),[5,4,5])
for m in (tear,outer,rim): mix(dark,m)
mix((60,36,30),.95*np.maximum(mouth,phil))
# --- height map and light
H=250*np.sqrt(np.clip(1-(U/372)**2-((Y-500)/430)**2,0,1))+62*g(0,540,70,170)+66*g(70,705,92,66)+40*g(0,815,90,46)+44*g(150,352,85,34)-36*g(155,428,66,30)+26*g(215,540,70,60)-20*g(60,470,26,90)-14*g(0,300,30,120)
gy,gx=np.gradient(blur(H,5))
n=np.dstack([-gx,-gy,np.ones_like(gx)*1.05]); n/=np.linalg.norm(n,axis=2,keepdims=True); L=np.array([-.38,-.62,.69])
lit=np.clip((n*L).sum(2),0,1); shade=.40+.78*lit; shade*=1-.42*g(150,412,86,16)-.38*g(0,896,150,34); shade=np.where(ear&~head,.80,shade)
shade=np.where(nk,(.74-.42*np.clip((Y-640)/360,0,1))*(1-.55*np.exp(-np.maximum(U-W,0)/26)*(Y<892))*(1-.6*np.clip((U-250)/240,0,1)),shade)
C=np.clip(C*shade[...,None],0,255); C[...,2]*=np.clip(.94+.1*lit,0,1)
# --- hair, painted from the edge towards the nose so each layer lies over the next
im=Image.new('RGBA',(N*S,N*S)); d=ImageDraw.Draw(im)
skin=Image.fromarray(np.uint8(np.dstack([C*.72,255*(head|ear|nk)]))).resize(im.size,Image.BICUBIC); im.paste(skin,(0,0),skin)
inside=np.argwhere(head|ear|nk); K=290000; p=inside[rng.integers(0,len(inside),K)]+rng.random((K,2)); py,px=p[:,0],p[:,1]
isear=(ear&~head)[p[:,0].astype(int),p[:,1].astype(int)]
sx=np.where(px>500,1,-1); r=np.hypot(px-500,py-610); isnk=nk[p[:,0].astype(int),p[:,1].astype(int)]; order=np.argsort(-(r+rng.normal(0,14,K)+isear*4000+isnk*9000-isnk*2*r))
for i in order:
    x,y=px[i],py[i]; iy,ix=int(y),int(x); u=abs(x-500)
    a=math.atan2(y-610,(x-500)*1.0+1e-6)
    if y>690 and u<170: a=math.atan2(1.0,(x-500)/150)         # muzzle and chin hang down
    ln=9+26*min(1,r[i]/430)**1.4+(10 if y>800 else 0)
    if isnk[i]: a=math.atan2(1.0,(x-500)/420); ln=30
    if isear[i]:
        a=math.atan2(iy-300,(x-500)-sx[i]*215); ln=26
        if earin[iy,ix]: a=math.atan2(-1,sx[i]*(-.25+.9*rng.random())); ln=38
    a+=rng.normal(0,.17); ln*=rng.uniform(.65,1.3); b=a+rng.normal(0,.22)
    c=C[iy,ix]*(1+rng.normal(.04,.13)); c=tuple(int(v) for v in np.clip(c+rng.normal(0,4),0,255))
    w=rng.uniform(.55,1.15)*S; ca,sa=math.cos(a),math.sin(a)
    mx,my=x*S+ca*ln*S*.55,y*S+sa*ln*S*.55; tx,ty=mx+math.cos(b)*ln*S*.45,my+math.sin(b)*ln*S*.45
    d.polygon([(x*S-sa*w,y*S+ca*w),(mx-sa*w*.8,my+ca*w*.8),(tx,ty),(mx+sa*w*.8,my-ca*w*.8),(x*S+sa*w,y*S-ca*w)],fill=c+(255,))
# --- eyes
def soft(draw,blur): 
    l=Image.new('RGBA',im.size); draw(ImageDraw.Draw(l)); return l.filter(ImageFilter.GaussianBlur(blur*S)) if blur else l
def over(l): im.alpha_composite(l)
P=lambda pts,s:[((500+s*x)*S,y*S) for x,y in pts]
for s in (1,-1):
    up=[tuple(v) for v in bez([(106,449),(130,424),(165,410),(200,413),(219,424)])]; lo=[tuple(v) for v in bez([(217,427),(197,444),(165,455),(132,452),(108,443)])]
    lid=Image.new('L',im.size); ImageDraw.Draw(lid).polygon(P(up+lo,s),fill=255); lid=lid.filter(ImageFilter.GaussianBlur(.7*S))
    e=np.zeros((N,N,4)); cx,cy=500+s*164,430; R=np.hypot(X-cx,Y-cy); ang=np.arctan2(Y-cy,X-cx)
    ray=np.interp((ang+math.pi)/(2*math.pi)*220,np.arange(221),rng.random(221)); t=np.clip(R/33,0,1)
    iris=np.array([222,164,62])*(1-t[...,None])+np.array([176,112,36])*t[...,None]; iris*=(.78+.42*ray)[...,None]; iris+=np.array([70,58,20])*np.exp(-((Y-cy-15)/12)**2-((X-cx)/22)**2)[...,None]
    iris*=(1-.75*np.clip((R-26)/8,0,1))[...,None]*(1-.62*np.exp(-((Y-405)/11)**2))[...,None]
    e[...,:3]=np.where((R<34)[...,None],iris,np.array([30,20,16])); pu=np.clip((13.5-R)/1.5+.5,0,1)[...,None]; e[...,:3]=e[...,:3]*(1-pu)+np.array([8,6,6])*pu; e[...,3]=255
    E=Image.fromarray(np.uint8(np.clip(e,0,255))).resize(im.size,Image.BICUBIC); im.paste(E,(0,0),lid)
    over(soft(lambda q:q.line(P(up,s),fill=(14,9,8,255),width=int(9*S),joint='curve'),.8)); over(soft(lambda q:q.line(P(lo,s),fill=(14,9,8,255),width=int(6*S),joint='curve'),.8))
    over(soft(lambda q:q.polygon(P([(100,446),(118,430),(126,446),(112,458)],s),fill=(14,9,8,255)),1.5))
    over(soft(lambda q:q.ellipse([(cx-13)*S,417*S,(cx-4)*S,425*S],fill=(255,252,244,245)),.8)); over(soft(lambda q:q.ellipse([(cx+6)*S,436*S,(cx+13)*S,440*S],fill=(255,240,210,120)),1.2))
    q=ImageDraw.Draw(im)     # brow hairs that fall over the lid
    for _ in range(420):
        x=rng.uniform(112,222); y=np.interp(x,[108,130,165,200,222],[438,413,399,401,413])-rng.uniform(-2,16); l=rng.uniform(9,17); a=math.atan2(-.5,.9)+rng.normal(0,.2)
        c=C[int(min(y-10,N-1)),int(500+s*x)]*rng.uniform(.9,1.2); q.line(P([(x,y),(x+math.cos(a)*l,y+math.sin(a)*l)],s),fill=tuple(int(v) for v in np.clip(c,0,255))+(255,),width=int(1.3*S))
# --- nose
no=[(0,626),(38,619),(74,623),(91,641),(82,661),(53,680),(26,697),(0,707)]; nl=[tuple(v) for v in bez(no)]; full=nl+[(-x,y) for x,y in nl[::-1]]
m=Image.new('L',im.size); ImageDraw.Draw(m).polygon(P(full,1),fill=255); m=m.filter(ImageFilter.GaussianBlur(1.6*S))
tx=np.asarray(Image.fromarray(np.uint8(rng.random((N,N))*255)).filter(ImageFilter.GaussianBlur(1.6))).astype(float)-127
b=np.zeros((N,N,3))+np.array([46,33,31]); b+=np.array([112,96,92])*(.85*np.exp(-((Y-640)/9)**2-((X-486)/52)**2))[...,None]; b-=26*np.clip((Y-664)/30,0,1)[...,None]; b+=tx[...,None]*.42
b*=(1-.92*np.clip(1.35*g(46,664,20,9,-.35),0,1))[...,None]; b*=(1-.6*np.exp(-(U/3.2)**2)*(Y>656))[...,None]
im.paste(Image.fromarray(np.uint8(np.clip(b,0,255))).resize(im.size,Image.BICUBIC),(0,0),m)
# --- whiskers
wl=Image.new('RGBA',im.size); q=ImageDraw.Draw(wl)
for s in (1,-1):
    for k in range(13):
        x0=70+rng.uniform(0,66); y0=672+k*4.2+rng.uniform(-4,4); ang=math.radians(-14+k*5.2+rng.normal(0,3)); l=rng.uniform(170,255)
        c=bez([(x0,y0),(x0+math.cos(ang)*l*.5,y0+math.sin(ang)*l*.5-8),(x0+math.cos(ang)*l,y0+math.sin(ang)*l+22)],24)
        for j in range(len(c)-1): q.line(P([tuple(c[j]),tuple(c[j+1])],s),fill=(255,250,240,int(250*(1-j/len(c)*.7))),width=max(1,int(S*2.3*(1-j/len(c)*.65))))
over(wl.filter(ImageFilter.GaussianBlur(.35*S)))
a=np.asarray(im).astype('f'); a[...,:3]*=a[...,3:]/255
ch=[np.asarray(Image.fromarray(a[...,k]).resize((N,N),Image.LANCZOS)) for k in range(4)]; al=np.clip(ch[3],0,255)*np.clip((985-Y)/70,0,1)
rgb=np.dstack(ch[:3])/np.maximum(ch[3],1)[...,None]*255
rgb=255*np.clip((rgb/255-.5)*1.07+.5,0,1); Image.fromarray(np.uint8(np.clip(np.dstack([rgb,al]),0,255))).save(sys.argv[1])
