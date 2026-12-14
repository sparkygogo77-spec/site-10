#version 330
#extension GL_ARB_separate_shader_objects : require

// Stars in layers. The far layer is painted on the sky and never moves; the near ones fill a box that wraps round the
// camera, so they slide past at their own rate for ever and there is no last one.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // turns the star field to the view
    mat4 TextureMat;     // [0] how far the box has slid, 0 = the painted layer  [1] which way they stream, how long the streak
                         // [2] x: size  y: how wide space is stretched
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 corner;
layout(location = 1) out vec4 shade;

void main() {
    vec3 p = Position;
    float near = TextureMat[0].w, fade = 1.0;
    if (near > 0.5) {
        p = fract((p - TextureMat[0].xyz) * 0.5 + 0.5) * 2.0 - 1.0;
        float r = length(p);
        fade = smoothstep(1.0, 0.72, r) * smoothstep(0.02, 0.12, r);
    } else {
        p = normalize(p);
    }
    vec4 mid = ModelViewMat * vec4(p * 100.0, 1.0);
    // Beside or behind him: nothing to see, and the streak maths has no answer there.
    fade *= smoothstep(-2.0, -14.0, mid.z);
    float size = TextureMat[2].x * length(mid.xyz) * (0.45 + 0.55 * Color.a);
    vec2 c = UV0 * 2.0 - 1.0;
    vec3 stream = mat3(ModelViewMat) * TextureMat[1].xyz;
    // The streak as it looks from here: across the view, not toward it.
    vec2 across = stream.xy - mid.xy / min(mid.z, -0.001) * stream.z;
    float l = min(length(across), 1.5);
    vec2 along = l > 1e-4 ? normalize(across) : vec2(1.0, 0.0);
    vec2 wide = vec2(-along.y, along.x);
    float tail = size + TextureMat[1].w * l * length(mid.xyz);
    mid.xy += along * c.x * tail + wide * c.y * size;
    gl_Position = ProjMat * mid;
    corner = c;
    shade = vec4(Color.rgb, Color.a * fade * size / tail) * ColorModulator;
    if (TextureMat[1].w > 0.0) shade.a = Color.a * fade * ColorModulator.a;
}
