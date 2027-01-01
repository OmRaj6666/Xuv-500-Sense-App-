#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=1) in vec2 aUV;
uniform mat4 uVP, uM;
out vec2 vUV;
void main() {
  vUV = aUV;
  gl_Position = uVP * (uM * vec4(aPos, 1.0));
}
