#version 300 es
  layout(location=0) in vec3 P; layout(location=1) in vec2 E; layout(location=2) in float A; uniform mat4 uVP,uM; uniform float uFlip; out vec3 o,w; out mediump vec3 n; out mediump float ao;
  void main(){vec3 N=vec3(E,1.-abs(E.x)-abs(E.y));if(N.z<0.)N.xy=(1.-abs(N.yx))*vec2(N.x<0.?-1.:1.,N.y<0.?-1.:1.);N=normalize(N);o=P*3.;ao=A;w=(uM*vec4(o,1.)).xyz;n=mat3(uM)*N;vec3 q=w;q.y*=uFlip;gl_Position=uVP*vec4(q,1.);}
