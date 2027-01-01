#version 300 es
  // The lights of a dark photo studio: long ceiling light, two side strips, warm glow behind. Painted once for each
  // of three finishes, so that a pixel of the car looks its reflection up instead of working it out.
  precision highp float;in vec2 p;out vec4 C;uniform float uBlur;
  float sm(float a,float b,float x){return smoothstep(a,b,x);}
  void main(){
    vec2 q=vec2(p.x+p.y,p.x-p.y)*.5;vec3 r=normalize(vec3(q.x,max(0.,1.-abs(q.x)-abs(q.y)),q.y));float b=uBlur;
    float top=sm(.62-b,.74+b,r.y)*(1.-sm(.40-b,.56+b,abs(r.z)));
    vec3 c=vec3(1.,.99,.97)*top*1.25;
    float az=abs(atan(r.z,r.x));
    float strip=sm(.13-b*.5,.19+b*.5,r.y)*(1.-sm(.32-b*.5,.40+b*.5,r.y))*sm(.45-b,.75+b,az)*(1.-sm(1.95-b,2.35+b,az));
    c+=vec3(.86,.93,1.)*strip*.95*(r.z>0.?1.:.8);
    c+=vec3(1.,.95,.90)*sm(-.02,.10,r.y)*(1.-sm(.26,.42,r.y))*sm(2.45,2.8,az)*.34;
    c+=vec3(.9,.95,1.)*sm(.02,.08,r.y)*(1.-sm(.16,.26,r.y))*(1.-sm(.25,.55,az))*.35;
    C=vec4(sqrt(min(c*.5,1.)),1.);}
