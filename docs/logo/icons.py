import sys,re,numpy as np
from PIL import Image,ImageDraw
from contourpy import contour_generator
D,R=sys.argv[1:3]; face=Image.open(D+'/face.png')
# Coloured layer: 108 dp canvas, of which the phone shows the middle 72.
n=648; k=round(n*72/108*.94); f=Image.new('RGBA',(n,n)); h=face.resize((k,k),Image.LANCZOS); f.alpha_composite(h,((n-k)//2,round((n-k)/2+n*.02)))
f.save(R+'/drawable-nodpi/ic_launcher_face.webp',quality=88,method=6)
# One-colour layer: the same head as a flat shape with its eyes, tear lines and nose cut out.
src=open(D+'/paint.py',encoding='utf8').read().split('# --- height map')[0]; g={'__name__':'x'}; exec(src,g)
X,Y,U,N=g['X'],g['Y'],g['U'],g['N']; half,line,bez=g['half'],g['line'],g['bez']
def poly(pts):
    m=Image.new('L',(N,N)); d=ImageDraw.Draw(m)
    for s in (1,-1): d.polygon([(500+s*x,y) for x,y in pts],fill=255)
    return np.asarray(m)/255.
smooth=lambda p:[tuple(v) for v in bez(p)]
eye=poly(smooth([(92,462),(122,412),(165,394),(208,402),(238,424)])+smooth([(238,424),(200,456),(165,468),(128,464),(92,462)]))
nose=poly(smooth([(0,620),(44,612),(88,622),(96,648),(60,682),(0,712)])+[(0,712)])
tear=line(half([(100,450),(94,500),(106,552),(140,606),(168,660),(168,712),(138,764)]),[24,20,19,19,19,18,14])
m=np.maximum(g['head'],g['ear']).astype(float)-np.maximum.reduce([eye,nose,tear])
for x,y,rx,ry in [(0,250,15,40),(62,240,14,34),(122,262,14,30)]:
    for s in (1,-1): m-=np.clip((1-np.hypot((X-500-s*x)/rx,(Y-y)/ry))*8,0,1)
m=np.clip(m,0,1); m[:2]=m[-2:]=0
def simplify(p,e):
    if len(p)<3: return p
    a,b=p[0],p[-1]; L=np.hypot(*(b-a)); d=np.hypot(*(p-a).T) if L<1e-6 else np.abs((b-a)[0]*(p-a)[:,1]-(b-a)[1]*(p-a)[:,0])/L
    i=int(d.argmax()); return np.vstack([simplify(p[:i+1],e)[:-1],simplify(p[i:],e)]) if d[i]>e else np.array([a,b])
out=[]; s=.066; ox=54-500*s; oy=54-505*s
from numpy import pad
import numpy as np
g2=g['blur'](m,4)
for c in contour_generator(z=g2).lines(.5):
    if len(c)<20: continue
    c=simplify(c,.7); out.append('M'+'L'.join(f'{x*s+ox:.1f},{y*s+oy:.1f}' for x,y in c[:-1])+'Z')
p=''.join(out); print(len(out),'shapes',len(p),'chars')
open(R+'/drawable/ic_launcher_monochrome.xml','w',encoding='utf8',newline='\n').write('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n    <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="%s" />\n</vector>\n'%p)
open(D+'/mono.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72"><path fill-rule="evenodd" d="{p}"/></svg>')
