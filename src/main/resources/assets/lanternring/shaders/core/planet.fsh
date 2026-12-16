#version 330
#extension GL_ARB_separate_shader_objects : require

// The earth or the moon as a true ball, met by a ray per pixel, so its edge is exact from a step above the ground to
// the far side of space. Its face is nine square maps, each 2.2 times wider than the last, round the point under you.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // [0] way to its middle, height above it in radii  [1] way to the sun, haze
                         // [2] its map's +x as seen here, 1 = moon  [3] haze colour, light on the dark side
    vec4 ColorModulator; // a: how solid it is
    vec3 ModelOffset;    // xy: where you are on the map, in radii  z: cloud time
};

uniform sampler2D Sampler0;

layout(location = 0) in vec3 look;

layout(location = 0) out vec4 fragColor;

const float CELLS = 256.0;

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

vec3 ring(int k, vec2 at, float reach) {
    vec2 cell = clamp(floor((at / reach * 0.5 + 0.5) * CELLS), 0.0, CELLS - 1.0);
    return texelFetch(Sampler0, ivec2(cell) + ivec2(k % 3, k / 3) * int(CELLS), 0).rgb;
}

void main() {
    vec3 d = normalize(look), c = TextureMat[0].xyz;
    float h = TextureMat[0].w;
    bool moon = TextureMat[2].w > 0.5;
    float radius = moon ? 20000.0 : 60000.0;
    float D = 1.0 + h, b = dot(d, c);
    float q = h * (2.0 + h);
    float disc = D * D * b * b - q;

    vec3 sun = TextureMat[1].xyz;
    if (disc <= 0.0 || b <= 0.0) {
        // Past the edge: the thin blue line of the air, only round the earth.
        if (moon || b <= 0.0) discard;
        float miss = D * sqrt(max(0.0, 1.0 - b * b)) - 1.0;
        float thick = 0.012 + 0.02 * smoothstep(0.0, 2.0, h);
        float air = exp(-miss / thick);
        vec3 edge = normalize(d - c * b);
        float day = smoothstep(-0.35, 0.3, dot(edge, sun));
        float a = air * (0.12 + 0.88 * day) * 0.85 * smoothstep(0.004, 0.06, h) * ColorModulator.a;
        if (a < 0.004) discard;
        fragColor = vec4(mix(vec3(0.25, 0.5, 1.0), vec3(0.75, 0.9, 1.0), air * 0.6), a);
        return;
    }

    float t = q / (D * b + sqrt(disc));
    vec3 side = t * (d - c * b);              // along the ground from the point under you
    float len = length(side);
    float arc = atan(len, D - t * b);         // how far round the ball
    vec3 n = normalize(d * t - c * D);        // straight up there
    vec3 east = TextureMat[2].xyz, south = cross(east, -c);
    vec2 way = len > 1e-9 ? vec2(dot(side, east), dot(side, south)) / len : vec2(0.0);
    vec2 at = (way * arc + ModelOffset.xy) * radius;

    float far = max(abs(at.x), abs(at.y));
    // From far off a pixel covers many cells: read a wider map instead of picking one at random.
    float cover1 = max(length(dFdx(at)), length(dFdy(at)));
    float reach = 400.0;
    int k = 0;
    while (k < 8 && (far > reach * 0.96 || cover1 > reach * 2.0 / CELLS * 1.6)) {
        reach *= 2.2;
        k++;
    }
    vec3 col = ring(k, at, reach);
    float seam = smoothstep(0.74, 0.96, far / reach);
    if (k < 8 && seam > 0.0) col = mix(col, ring(k + 1, at, reach * 2.2), seam);

    float facing = dot(n, -d), sunUp = dot(n, sun);
    float lit;
    if (moon) {
        lit = mix(TextureMat[3].w, 1.0, smoothstep(-0.06, 0.22, sunUp));
        col *= lit;
    } else {
        lit = mix(TextureMat[3].w, 1.0, smoothstep(-0.14, 0.3, sunUp));
        // Clouds in cells, like the ones he flew through; they only show once he is well above them.
        vec3 spot = vec3(dot(n, east), dot(n, -c), dot(n, south));
        vec3 cell = floor(spot * 150.0) / 150.0;
        float cloud = noise(cell * 5.0 + vec3(ModelOffset.z, 0, 0)) * 0.5 + noise(cell * 12.0 + vec3(0, 0, ModelOffset.z * 1.7)) * 0.3 + noise(cell * 34.0) * 0.2;
        float cover = smoothstep(0.5, 0.62, cloud) * 0.88 * smoothstep(0.012, 0.09, h);
        // The sea throws the sun back.
        vec3 shine = reflect(d, n);
        float sea = step(col.r * 1.6, col.b);
        col += vec3(1.0, 0.92, 0.75) * pow(max(0.0, dot(shine, sun)), 60.0) * 0.55 * sea;
        col = mix(col, vec3(0.96, 0.97, 1.0), cover);
        col *= lit;
        // More air toward the edge.
        float rim = pow(1.0 - clamp(facing, 0.0, 1.0), 2.6) * smoothstep(0.003, 0.05, h);
        col = mix(col, vec3(0.42, 0.66, 1.0) * (0.15 + 0.85 * lit), rim * 0.8);
    }
    col = mix(col, TextureMat[3].rgb, TextureMat[1].w);

    // One soft pixel at the edge instead of a saw.
    float soft = clamp(disc / max(fwidth(disc), 1e-9), 0.0, 1.0);
    fragColor = vec4(col, ColorModulator.a * (h > 0.02 ? soft : 1.0));
}
