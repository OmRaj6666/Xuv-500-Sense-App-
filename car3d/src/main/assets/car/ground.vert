#version 300 es
  layout(location=0) in vec3 P;uniform mat4 uVP;out vec2 p;void main(){p=P.xz;gl_Position=uVP*vec4(P,1.);}
