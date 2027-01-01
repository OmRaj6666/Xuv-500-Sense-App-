#version 300 es
  precision highp float;in vec2 s;out vec4 C;uniform vec3 uAir;uniform float uFan,uT;
  void main(){float k=fract(s.x*1.3-uT*(.18+.42*uFan));float a=smoothstep(0.,.25,k)*(1.-smoothstep(.55,1.,k));a*=smoothstep(0.,.06,s.x)*(1.-smoothstep(.6,1.,s.x))*(1.-s.y*s.y);
  C=vec4(uAir*a*(.35+.65*uFan)*.85,a*.10);}
