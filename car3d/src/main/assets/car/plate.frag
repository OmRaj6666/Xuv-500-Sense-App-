#version 300 es
precision mediump float;
in vec2 vUV;
uniform sampler2D uTex;
uniform float uLight, uGhost;
out vec4 C;
void main() {
  vec4 t = texture(uTex, vUV);
  float lit = mix(0.76, 1.0, uLight);
  float a = t.a * (1.0 - uGhost * 0.72);
  C = vec4(t.rgb * lit * a, a);
}
