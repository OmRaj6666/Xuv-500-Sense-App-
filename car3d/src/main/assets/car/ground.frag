#version 300 es
  precision highp float;in vec2 p;out vec4 C;uniform float uLight,uHead,uTail,uMove,uT;
  void main(){vec2 q=abs(p)-vec2(1.95,.66);float d=length(max(q,0.))+min(max(q.x,q.y),0.);
  float s=.88*exp(-max(d+.12,0.)*3.0)*(1.-smoothstep(1.2,2.4,d));
  float a=s*mix(.95,.40,uLight);vec3 c=vec3(0.);
  float x=p.x-2.2;float beam=uHead*smoothstep(0.,.6,x)*exp(-x*.70)*(exp(-pow((abs(p.y)-.62-x*.05)/(.26+x*.22),2.)));
  float glow=uTail*smoothstep(0.,.35,-p.x-2.2)*exp((p.x+2.2)*1.6)*exp(-pow((abs(p.y)-.62)/.42,2.));
  float dash=uMove*(1.-smoothstep(.006,.024,abs(abs(p.y)-1.42)))*smoothstep(.35,.5,abs(fract(p.x*.45+uT*1.6)-.5))*(1.-smoothstep(1.4,3.4,abs(p.x)))*.45;
  vec3 g=vec3(1.,.95,.86)*beam*.42+vec3(1.,.06,.04)*glow*.22+mix(vec3(.75),vec3(.25),uLight)*dash;
  C=vec4(c*a+g,a+dash*.5*uLight);}
