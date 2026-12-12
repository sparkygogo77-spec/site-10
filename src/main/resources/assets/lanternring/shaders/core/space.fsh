#version 330
#extension GL_ARB_separate_shader_objects : require

// The dark itself, the milky way and a sun too bright to look at.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // [0] sun direction, sun strength  [1] milky way axis, star strength
    vec4 ColorModulator; // colour of the dark, how much of the sky it covers
    vec3 ModelOffset;
};

layout(location = 0) in vec3 look;

layout(location = 0) out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.71, 0.113, 0.419));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

void main() {
    vec3 d = normalize(look);
    vec3 col = ColorModulator.rgb;
    float cover = ColorModulator.a;

    // The milky way: a band of dim cloud with dark lanes, so the black has a depth of its own.
    float off = dot(d, TextureMat[1].xyz);
    float band = exp(-off * off * 14.0);
    if (band > 0.02 && TextureMat[1].w > 0.0) {
        float cloud = noise(d * 5.0) * 0.5 + noise(d * 11.0) * 0.3 + noise(d * 26.0) * 0.2;
        float lane = smoothstep(0.42, 0.62, noise(d * 7.0 + 4.0) * 0.6 + noise(d * 17.0) * 0.4);
        vec3 tint = mix(vec3(0.34, 0.38, 0.56), vec3(0.55, 0.45, 0.42), noise(d * 3.0 + 9.0));
        col += tint * band * cloud * cloud * (0.35 + 0.65 * lane) * 0.42 * TextureMat[1].w;
    }

    float sun = TextureMat[0].w;
    float a = acos(clamp(dot(d, TextureMat[0].xyz), -1.0, 1.0));
    float disc = 1.0 - smoothstep(0.030, 0.034, a);
    float glare = 0.020 / (0.012 + a * a * 6.0) * 0.42 + exp(-a * 5.0) * 0.22;
    vec3 light = (vec3(1.0, 0.97, 0.90) * disc * 3.0 + vec3(1.0, 0.93, 0.82) * glare) * sun;
    float bright = clamp(max(light.r, light.b), 0.0, 1.0);
    fragColor = vec4(clamp(col * cover + light, 0.0, 1.0), max(cover, bright));
    // Straight alpha: undo the cover where only the sun shows.
    if (fragColor.a > 0.0) fragColor.rgb /= fragColor.a;
}
