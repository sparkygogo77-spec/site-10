#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 corner;
layout(location = 1) in vec4 shade;

layout(location = 0) out vec4 fragColor;

void main() {
    // Square like the game's own stars, bright in the middle.
    float core = 1.0 - max(abs(corner.x), abs(corner.y));
    float a = shade.a * smoothstep(0.0, 0.5, core);
    if (a < 0.004) discard;
    fragColor = vec4(shade.rgb, a);
}
