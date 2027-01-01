  // One source for several small programs. The renderer puts names in front of it:
  // OUTSIDE the painted body, MIRRORED its reflection in the floor, INSIDE the body seen from within, CABIN, PARTS wheels and the rest.
  // SHUT leaves out opened and glowing doors, NO_LAMPS the front and rear details. Phones run a short program faster even where the rest would be skipped.
  precision highp float; precision highp int; precision mediump sampler2DArray;
  in vec3 o,w; in mediump vec3 n; in mediump float ao; out mediump vec4 C;
  uniform vec3 uEye; uniform mediump vec3 uPaint,uWarn,uAir,uLow,uHigh; uniform int uKind,uPart; uniform float uOpen[6],uFlip,uT,uGhost;
  uniform mediump float uHot[6],uHead,uTail,uTurn,uLight,uWheelHot,uCabin,uScreen,uDeep,uGlowK; uniform mediump vec3 uGlow; uniform sampler2DArray uStudio;
#if defined(OUTSIDE)||defined(MIRRORED)||defined(INSIDE)
#define BODY
#endif
  float sm(float a,float b,float x){return smoothstep(a,b,x);}
  float bx(vec2 p,vec2 c,vec2 s,float r){vec2 q=abs(p-c)-s+r;return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
  // Size of this pixel on the car, in metres. Edges are never softened wider than that: where a pixel's neighbour skipped a branch, fwidth is rubbish.
  float px;
  float ed(float d){float w=min(fwidth(d)*.75,px)+1e-4;return 1.-smoothstep(-w,w,d);}
  float ln(float d,float t){float w=min(fwidth(d)*.9,px)+1e-5;return (1.-smoothstep(t,t+w,abs(d)))*min(1.,2.4*t/w);}
  float smx(float a,float b,float k){float h=max(k-abs(a-b),0.)/k;return max(a,b)+h*h*k*.25;}
#ifdef BODY
  float roofY(float x){return x>.08?mix(1.695,1.605,clamp((x-.08)/.24,0.,1.))-max(0.,x-.32)*.629:x>-.27?mix(1.738,1.695,(x+.27)/.35):x>-.82?mix(1.750,1.738,(x+.82)/.55):1.750-(-.82-x)*.0457-max(0.,-1.52-x)*.094;}
  // Openings: 0 front left, 1 front right, 2 rear left, 3 rear right, 4 tailgate, 5 bonnet.
  float dF(vec3 p,float top){float fr=.82-max(0.,p.y-1.12)*1.36;return max(max(p.x-fr,-.262-p.x),max(.415-p.y,p.y-top));}
  float dR(vec3 p,float top){float arch=.605-length(p.xy-vec2(-1.30,.372));return max(max(p.x+.262,-1.115-p.x-max(0.,p.y-1.2)*.10),max(max(.415-p.y,p.y-top),arch));}
  float dT(vec3 p){return max(max(p.x+1.90+max(0.,1.55-p.y)*.12,.70-p.y),max(abs(p.z)-.735+max(0.,p.y-1.1)*.16,p.y-1.625));}
  float dB(vec3 p){float az=abs(p.z);return max(max(.98-p.x-az*az*.10,az-.785+max(0.,p.x-1.6)*.14),max(p.x-(2.045-az*az*.26),.93-p.y));}
#endif
  mediump vec3 env(vec3 r,float finish){
    vec2 q=r.xz/(abs(r.x)+abs(r.z)+max(r.y,0.));mediump vec3 t=texture(uStudio,vec3(vec2(q.x+q.y,q.x-q.y)*.5+.5,finish)).rgb;
    return mix(uLow,uHigh,sm(-.10,.85,r.y))+t*t*(2.*sm(-.05,0.,r.y));}
  void main(){
    vec3 fw=fwidth(o);px=fw.x+fw.y+fw.z;
#ifdef MIRRORED
    if(w.y>1.25)discard;
#endif
    mediump vec3 N=normalize(n),V=normalize(uEye*vec3(1.,uFlip,1.)-w);
    mediump vec3 base=uPaint,emit=vec3(0.);mediump float clear=1.,metal=0.,rough=0.,alpha=1.,F0=.045,flake=1.,occ=mix(.25,1.,ao);float az=abs(o.z);
#ifdef BODY
    vec2 s=o.xy;float arch=min(length(s-vec2(1.40,.372)),length(s-vec2(-1.30,.372)));
    if(arch<.434&&az>.50)discard;
    mediump vec3 nn=N;float side=abs(nn.z),ry=roofY(o.x);
    // How far this point is from the edge of the opening it could belong to; negative inside it.
#if !defined(SHUT)||defined(OUTSIDE)
    float f=9.,r=9.,t4=9.,b5=9.;int id=-1;
    if(az>.50){f=dF(o,ry-.052);r=dR(o,ry-.052);}
#ifndef NO_LAMPS
    if(o.x<-1.7)t4=dT(o);
#endif
    if(o.x>.9)b5=dB(o);
#endif
#ifndef SHUT
    if(az>.50&&o.y<1.70&&min(f,r)<0.)id=(f<0.?0:2)+(o.z>0.?1:0);else if(t4<0.)id=4;else if(b5<0.)id=5;
    if(uPart<0){if(id>=0&&uOpen[id]>.004)discard;}else if(id!=uPart)discard;
#endif
    // Side glass: one clean dark shape with rounded ends. Then windscreen, rear screen and glass roof.
    float black=0.,glass=0.,gl3=0.;
    if(o.y>1.05){
      float onSide=sm(.30,.42,side),onTop=sm(.72,.86,nn.y)*step(1.5,o.y);
      if(onSide>0.){
        float be=1.120+.014*(.9-o.x),band=smx(smx(be-o.y,o.y-ry+.080,.04),smx(o.x-(.92-(o.y-1.125)*1.42),-1.83+(o.y-1.13)*.42-o.x,.05),.07);
        float bp=abs(o.x+.262)-.034,cp=abs(o.x+1.13+(o.y-1.2)*.10)-.032,sail=o.x-(.70-(o.y-1.125)*1.25);
        black=ed(band)*onSide;glass=ed(max(band+.016,max(max(-bp,-cp),sail)))*onSide;
      }
      if(o.x>.18){float ws=smx(max(1.140-o.y,o.y-1.580),az-.745+(o.y-1.12)*.30,.05),isF=sm(.20,.28,nn.x);black=max(black,ed(ws)*isF);glass=max(glass,ed(ws+.024)*isF);}
      if(o.x<-1.85){float rs=smx(max(1.232-o.y,o.y-1.552),az-.690+(o.y-1.2)*.26,.07),isR=sm(.20,.34,-nn.x);black=max(black,ed(rs)*isR);glass=max(glass,ed(rs+.018)*isR);}
      // Type 1 / W8 XUV500 has a solid body-coloured steel roof (no sunroof glass panel).
    }
    if(glass>.01){F0=mix(F0,.06,glass);alpha=mix(1.,mix(gl3>.5?.95:.84,.20,uGhost),glass);}
    // See-through body
    if(uGhost>0.&&glass<.5&&uPart<0){float k=mix(sm(.50,.72,o.y),sm(.20,.34,o.y),uDeep);alpha=mix(1.,mix(mix(.40,.13,sm(1.0,1.14,o.y)),.17,uDeep),uGhost*k);}
#ifdef INSIDE
    if(dot(N,V)<0.)N=-N;base=vec3(.045,.043,.041);clear=.10;flake=0.;
#else
    base=mix(mix(base,vec3(.009,.010,.011),black),vec3(.011,.014,.016),glass);flake=1.-black;
    // Black lower edge and arch lips
    float low=.400+.020*sm(1.75,2.15,o.x)+.030*sm(-1.75,-2.1,o.x);
    float clad=max(ed(o.y-low),ed(arch-.458)*step(.60,az)*sm(.25,.5,side));
    base=mix(base,vec3(.020,.021,.022),clad);rough=clad*.8;flake*=1.-clad;
#ifndef MIRRORED
    // Panel gaps, and Type 1 XUV500 vertical paw-style door handles
    float g=1e3;if(az>.5&&o.y<ry-.03)g=min(abs(f),abs(r));if(side<.62)g=min(g,abs(t4));if(o.x>1.02&&nn.y>.12)g=min(g,abs(b5));
    float gap=ln(g,.0022);
    if(az>.50&&side>.6&&abs(o.y-.985)<.11){float hd=min(bx(s,vec2(-.125,.985),vec2(.024,.068),.020),bx(s,vec2(-.995,.995),vec2(.024,.068),.020));float p=ed(hd-.004)-ed(hd);float cBar=ed(hd+.005);base=mix(base,vec3(.018),p);occ*=1.-.3*p;base=mix(base,mix(base*1.12,vec3(.32,.34,.36),.35),cBar*.5);}
    if(clad<.5&&glass<.5){base*=1.-.86*gap;clear*=1.-.8*gap;}
#endif
#ifndef NO_LAMPS
    // ---- Front: Type 1 Mahindra XUV500 (7-slot tooth grille, swept-back dual projector lamps, cheetah whiskers)
    if(o.x>1.30&&o.y<1.06){
      float t=az+max(0.,2.12-o.x)*.78;vec2 q=vec2(t,o.y),k=vec2(az,o.y);float onF=step(1.42,o.x)*step(nn.y,.75);
      // Swept-back almond headlamp housing
      float hy=.865+.095*sm(.46,1.12,t);
      float hh=.046+.018*sm(.52,.88,t)-.015*sm(.95,1.18,t);
      float e=ed(smx(abs(o.y-hy)-hh,max(.455-t,t-1.185),.032))*onF;
      base=mix(base,vec3(.012,.015,.020),e);flake*=1.-e;clear=mix(clear,.92,e);
      // Dual-barrel projector lenses inside headlamp
      float l1=ed(length(vec2(t-.635,o.y-(hy-.004)))-.029)*onF;
      float l2=ed(length(vec2(t-.815,o.y-(hy+.002)))-.032)*onF;
      float proj=max(l1,l2)*e;
      base=mix(base,vec3(.24,.28,.34),proj);emit+=proj*vec3(.92,.96,1.)*(.08+uHead*2.2);
      // Sleek eyebrow LED DRL strip across top of headlamp
      float drl=ed(smx(abs(o.y-(hy+hh-.013))-.0055,max(.475-t,t-1.12),.008))*e;
      emit+=drl*vec3(.88,.95,1.)*(.20+uHead*1.6);
      emit+=ed(bx(q,vec2(1.00,hy-.006),vec2(.06,.016),.014))*e*vec3(1.,.42,.04)*uTurn*2.6;
      // 7-slot vertical tooth grille
      if(o.x>1.92){
        float gr=ed(bx(k,vec2(0.,.775),vec2(.415,.115),.036))*onF;
        base=mix(base,vec3(.010,.011,.013),gr);flake*=1.-gr;clear*=1.-.85*gr;occ*=1.-.35*gr;
        float slatX=mod(az+.058,.116)-.058;
        float slats=ed(abs(slatX)-.013)*step(az,.40)*ed(bx(k,vec2(0.,.775),vec2(.395,.096),.024))*onF;
        base=mix(base,vec3(.52,.55,.59),slats);metal=max(metal,slats*.88);clear=max(clear,slats*.9);
        // Grille chrome top bar
        float cbar=ed(bx(k,vec2(0.,.892),vec2(.410,.010),.008))*onF;
        base=mix(base,vec3(.58,.60,.64),cbar);metal=max(metal,cbar*.9);
        // Lower honeycomb air dam
        float dam=ed(bx(k,vec2(0.,.515),vec2(.455,.068),.034))*onF;
        base=mix(base,vec3(.009)+.014*step(.70,fract((o.y-.45)/.026)),dam);flake*=1.-dam;clear*=1.-.8*dam;occ*=1.-.28*dam;
        // Front silver skid plate
        float skid=ed(bx(k,vec2(0.,.412),vec2(.380,.028),.018))*onF;
        base=mix(base,vec3(.42,.44,.47),skid);metal=max(metal,skid*.55);
      }
      // Iconic Type 1 cheetah-whisker fog-lamp surrounds curving down from headlamps
      float wx=.520+.105*sm(.74,.47,o.y)+.018*sin((o.y-.50)*18.);
      float whisker=ed(abs(t-wx)-.024)*step(.455,o.y)*step(o.y,.795)*onF;
      base=mix(base,vec3(.018,.020,.022),whisker);rough=max(rough,whisker*.5);flake*=1.-whisker;
      float wChrome=ed(abs(t-(wx+.020))-.007)*step(.47,o.y)*step(o.y,.775)*onF;
      base=mix(base,vec3(.56,.59,.63),wChrome);metal=max(metal,wChrome*.85);
      // Round fog lamp seated inside the cheetah whisker
      float fog=ed(length(vec2(t-.635,o.y-.530))-.034)*onF;
      base=mix(base,vec3(.06,.07,.08),fog);
      float fogLens=ed(length(vec2(t-.635,o.y-.530))-.024)*onF;
      emit+=fogLens*vec3(.92,.96,1.)*(.04+uHead*1.2);
    }
    // ---- Rear: Type 1 Mahindra XUV500 vertical stacked pillar tail lamps + chrome strip
    if(o.x<-1.62){
      float t=az+max(0.,o.x+2.14)*.80;vec2 k=vec2(az,o.y);float onR=step(o.x,-1.78)*step(nn.y,.75);
      // Vertical ruby-red pillar tail lamp towers flanking the tailgate
      float tx=.785+.04*sm(.95,1.42,o.y);
      float tl=ed(bx(vec2(t,o.y),vec2(tx,1.185),vec2(.095,.255),.045))*onR;
      base=mix(base,vec3(.085,.006,.008),tl);flake*=1.-tl;clear=mix(clear,.92,tl);
      float tled=ed(bx(vec2(t,o.y),vec2(tx,1.185),vec2(.048,.205),.024))*tl;
      emit+=tl*vec3(1.,.03,.02)*(.02+uTail*.14)+tled*vec3(1.,.06,.04)*(.08+uTail*1.75);
      emit+=ed(bx(vec2(t,o.y),vec2(tx,1.02),vec2(.042,.042),.020))*tl*vec3(1.,.42,.04)*uTurn*2.4;
#ifndef MIRRORED
      if(o.x<-1.95){
        // Rear chrome tailgate trim bar above plate recess
        float rbar=ed(bx(k,vec2(0.,.905),vec2(.340,.018),.010))*step(o.x,-2.0);
        base=mix(base,vec3(.56,.59,.62),rbar);metal=max(metal,rbar*.88);
        float n2=ed(bx(k,vec2(0.,.790),vec2(.300,.076),.030))*step(o.x,-2.0);occ*=1.-.45*n2;base=mix(base,base*.55,n2);
        float pl=ed(bx(k,vec2(0.,.785),vec2(.245,.050),.008))*step(o.x,-2.0);base=mix(base,vec3(.060,.063,.066),pl);flake*=1.-pl;clear*=1.-.6*pl;
        float n1=ed(bx(k,vec2(0.,.480),vec2(.700,.050),.045));base=mix(base,vec3(.012),n1);flake*=1.-n1;clear*=1.-.7*n1;
        float rSkid=ed(bx(k,vec2(0.,.420),vec2(.390,.028),.018));base=mix(base,vec3(.42,.44,.47),rSkid);metal=max(metal,rSkid*.55);
        float rf=ed(bx(k,vec2(.590,.485),vec2(.070,.009),.009));base=mix(base,vec3(.10,.006,.008),rf);
        float hb=ed(bx(k,vec2(0.,1.607),vec2(.15,.0050),.005))*step(o.x,-2.06);base=mix(base,vec3(.08,.005,.007),hb);emit+=hb*vec3(1.,.04,.03)*uTail*.6;
      }
#endif
    }
#endif
#endif
#ifndef SHUT
    if(id>=0&&uHot[id]>0.){float p=.5+.5*sin(uT*2.6);float dd=id<2?f:id<4?r:id==4?t4:b5;float edge=ln(dd+.012,.007)+.55*(1.-sm(0.,.085,-dd));emit+=uWarn*uHot[id]*(edge*(.62+.38*p)+.020);alpha=max(alpha,clamp(edge,0.,1.)*uHot[id]);}
#endif
#endif
#ifdef CABIN
    base=mix(vec3(.120,.110,.098),vec3(.40,.37,.33),uLight*.5);clear=.06;rough=1.;flake=0.;
    if(o.x>.56||o.y<.40||(az<.14&&o.x<.80&&o.x>-.2)){base=vec3(.026,.027,.029);clear=.18;}
    if(o.x>.60&&n.x<-.3&&ed(bx(o.zy,vec2(0.,1.080),vec2(.145,.050),.010))>.5){base=vec3(.01);emit+=uScreen*mix(vec3(.10,.20,.26),vec3(.75,.85,.90),ln(bx(o.zy,vec2(-.07,1.08),vec2(.05,.03),.006),.0015)+ed(bx(o.zy,vec2(.06,1.095),vec2(.045,.0035),.003))+.5*ed(bx(o.zy,vec2(.045,1.075),vec2(.030,.0025),.002)));}
    if(o.x<.56)emit+=uAir*uCabin*.020*sm(.4,1.1,o.y)*(1.-uDeep);alpha=mix(1.,.13,uDeep);
#endif
#ifdef PARTS
    if(uKind==1){base=vec3(.0125,.013,.0135);rough=1.;clear=.12;flake=0.;float r=length(o.xy),a=atan(o.y,o.x);
      base*=1.-.45*step(.34,r)*step(.62,fract(a*34./3.14159+sign(o.z)*.25));base*=1.+.7*ln(r-.305,.0012)+.5*ln(r-.262,.002);
      emit+=uWarn*uWheelHot*(.55+.35*sin(uT*2.6))*ln(r-.318,.006)+uWarn*uWheelHot*.05;
    }else if(uKind==2){flake=0.;float r=length(o.xy)*.905,k=.62832,m=mod(atan(o.y,o.x)+k*.5,k)-k*.5,off=abs(m)*r-(.0105+.030*max(0.,r-.05)*(1.+.5*sm(.15,.23,r)));
      float hub=r-.052,ring=.228-r,sp=smx(min(off,hub),-ring-.0,.012);float on=max(ed(sp),step(.228,r));
      base=mix(vec3(.004),vec3(.30,.31,.32),on);metal=on*.75;clear=on*.8;occ=mix(.35,1.,on)*mix(.72,1.,sm(.05,.20,r));
      if(r<.030){base=vec3(.10);metal=.4;}
      // The brake disc, seen between the spokes.
      emit+=uGlow*uGlowK*(1.-on)*sm(.05,.075,r)*(1.-sm(.205,.225,r))*(.55+.25*ln(fract(r*22.)-.5,.12));
    }else if(uKind==4){base=vec3(.020);clear=.5;rough=.3;flake=0.;
    }else if(uKind==5){base=vec3(.004);clear=0.;rough=1.;flake=0.;alpha=1.-uGhost;
    }else if(uKind==8){float rv=1.-max(dot(N,V),0.);base=vec3(.10,.105,.11);metal=.35;clear=.7;flake=0.;emit+=uGlow*uGlowK*(.040+.075*N.y*step(0.,N.y)+.95*pow(rv,2.6)); // under the body
    }else if(uKind==7){float low=ed(o.y-1.148);base=mix(uPaint,vec3(.014),low);flake=1.-low;float g2=step(.55,-N.x);base=mix(base,vec3(.02,.022,.024),g2);flake*=1.-g2;if(uGhost>0.)alpha=mix(1.,.45,uGhost);
      emit+=vec3(1.,.42,.04)*uTurn*ed(abs(o.y-1.178)-.008)*step(1.02,az)*1.8;}
#endif
    // ---- Light
    mediump float nv=max(dot(N,V),0.),q=1.-nv,q2=q*q;vec3 R=reflect(-V,N);
    mediump float df=max(dot(N,vec3(.25423,.84743,.46608)),0.)*.40+max(dot(N,vec3(-.58484,.43863,-.68232)),0.)*.22+max(dot(N,vec3(.94216,.26171,.20937)),0.)*.16;
#if defined(MIRRORED)||defined(INSIDE)
    mediump vec3 amb=mix(uLow,uHigh,sm(-.10,.85,N.y))*.46+.030+uLight*.13; // too faint to need the lamps
#else
    mediump vec3 amb=env(N,2.)*.40+.022+uLight*.13;
#endif
    mediump float ground=mix(.45,1.,sm(.10,.95,w.y+N.y*.35));
    mediump float fz=(F0+(1.-F0)*q2*q2*q)*clear*(1.-rough*.85);
    mediump vec3 col=base*(df*(1.+uLight*.35)*mix(.55,1.,occ)+amb*occ)*(1.-metal*.8)*ground;
    // Metallic paint: broad sheen under a clear coat.
    if(flake>0.)col+=base*flake*env(R,1.)*(1.05-.35*nv)*occ*ground*(1.-metal);
#ifndef INSIDE
    col+=env(R,0.)*mix(vec3(fz),base*.95,metal)*mix(.30,1.,occ)*mix(.7,1.,ground);
    if(rough>.1)col+=base*env(R,2.)*.35*occ;
#endif
    col+=emit;
    col=(col*(2.51*col+.03))/(col*(2.43*col+.59)+.14);col=pow(clamp(col,0.,1.),vec3(1./2.2));
#ifdef CABIN
    alpha=clamp(alpha+fz*mix(.75,.1,uDeep),0.,1.);
#else
    alpha=clamp(alpha+fz*mix(.75,1.3,uDeep),0.,1.);
#endif
    if(uFlip<0.)alpha*=mix(.17,.10,uLight)*exp(-w.y*2.6);
    C=vec4(col*alpha,alpha);}
