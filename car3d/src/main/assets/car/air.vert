#version 300 es
  layout(location=0) in vec3 P;layout(location=1) in vec3 T;layout(location=2) in vec2 S;uniform mat4 uVP;uniform vec3 uEye;out vec2 s;
  void main(){vec3 b=normalize(cross(T,uEye-P));s=S;gl_Position=uVP*vec4(P+b*S.y*(.018+.045*S.x),1.);}
