// 🌙 Lantern Ring moon sky (MOONFLIGHT2, 15 Dec 2026). Drawn by the pack on the moon (lanternring:moon), in place of
// the overworld's blue sky and clouds: black space, two layers of stars, the milky way, faint nebulae, a small far sun,
// and the earth hanging huge where the mod hangs it (SpaceView.earthFrom: lower the further south, set at z 2400).
// J (15 Dec): "find the best looking space void to replace these clouds and sky and i want to be able to see a huge
// earth ... and the sun way way way further".

#ifndef LANTERN_MOON_SKY
#define LANTERN_MOON_SKY

// Degrees across, as the mod's "Earth across the sky" setting (34 by default).
#define LANTERN_EARTH_DEG 34.0
// The sun's half width in radians (the old space sun was 0.032; this one is a third of it).
#define LANTERN_SUN_RAD 0.0095

float lmHash(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.71, 0.113, 0.419));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float lmNoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(lmHash(i), lmHash(i + vec3(1, 0, 0)), f.x), mix(lmHash(i + vec3(0, 1, 0)), lmHash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(lmHash(i + vec3(0, 0, 1)), lmHash(i + vec3(1, 0, 1)), f.x), mix(lmHash(i + vec3(0, 1, 1)), lmHash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

float lmFbm(vec3 p) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 5; i++) {
        s += a * lmNoise(p);
        p = p * 2.03 + 1.7;
        a *= 0.5;
    }
    return s;
}

// Where the earth hangs, seen from this camera (the same sum as the mod's SpaceView.earthFrom).
vec3 lmEarthDir() {
    vec3 hang = normalize(vec3(0.12, 0.62, -0.78));
    float up = asin(hang.y) * (1.0 - cameraPosition.z / 2400.0);
    up = clamp(up, -1.45, 1.5);
    float flatK = cos(up) / length(hang.xz);
    return normalize(vec3(hang.x * flatK, sin(up), hang.z * flatK));
}

vec3 lmStars(vec3 d, float scale, float keep, float bright) {
    vec3 g = d * scale;
    vec3 cell = floor(g);
    float h = lmHash(cell);
    if (h < keep) return vec3(0.0);
    vec3 c = cell + 0.5 + (vec3(lmHash(cell + 1.3), lmHash(cell + 2.7), lmHash(cell + 4.1)) - 0.5) * 0.5;
    float r = length(g - c);
    float b = (0.12 + 2.2 * pow(lmHash(cell + 7.0), 7.0)) * bright;
    float t = lmHash(cell + 9.0);
    vec3 tint = t < 0.62 ? vec3(1.0) : t < 0.82 ? vec3(0.75, 0.83, 1.0) : t < 0.94 ? vec3(1.0, 0.91, 0.78) : vec3(1.0, 0.76, 0.6);
    return tint * b * smoothstep(0.42, 0.0, r);
}

// d: the way he looks, in world directions. sunW: the sun, the same way.
vec3 LanternMoonSky(vec3 d, vec3 sunW) {
    vec3 col = vec3(0.0);

    // The milky way, with dark lanes, and two faint far nebulae.
    float off = dot(d, normalize(vec3(0.35, 0.42, 0.84)));
    float band = exp(-off * off * 14.0);
    float cloud = lmFbm(d * 5.0);
    float lane = smoothstep(0.42, 0.62, lmNoise(d * 7.0 + 4.0) * 0.6 + lmNoise(d * 17.0) * 0.4);
    col += mix(vec3(0.34, 0.38, 0.56), vec3(0.55, 0.45, 0.42), lmNoise(d * 3.0 + 9.0)) * band * cloud * cloud * (0.35 + 0.65 * lane) * 0.22;
    float neb = pow(lmNoise(d * 2.2 + 1.7), 4.0), neb2 = pow(lmNoise(d * 1.6 + 7.3), 5.0);
    col += (vec3(0.30, 0.12, 0.34) * neb + vec3(0.08, 0.18, 0.36) * neb2) * 0.12;

    // Stars: many faint, a few bright, more along the band.
    col += lmStars(d, 260.0, 0.982 - band * 0.01, 1.0);
    col += lmStars(d, 90.0, 0.992, 1.6);

    // The sun: small, white, far, with a soft glare round it.
    float a = acos(clamp(dot(d, sunW), -1.0, 1.0));
    col += vec3(1.0, 0.97, 0.92) * (1.0 - smoothstep(LANTERN_SUN_RAD * 0.85, LANTERN_SUN_RAD, a)) * 40.0;
    col += vec3(1.0, 0.93, 0.82) * (0.00012 / (0.00006 + a * a)) * 0.35;

    // The earth: a ball LANTERN_EARTH_DEG across, lit by the sun, blocky like everything here.
    vec3 e = lmEarthDir();
    float R = radians(LANTERN_EARTH_DEG * 0.5), D = 1.0 / sin(R);
    float dd = dot(d, e), ang = acos(clamp(dd, -1.0, 1.0));
    float day = dot(e, sunW);
    if (ang < R) {
        vec3 c = e * D;
        float b = dot(d, c), disc = b * b - (D * D - 1.0);
        vec3 n = normalize(d * (b - sqrt(max(disc, 0.0))) - c);
        vec3 q = floor(n * 48.0) / 48.0;
        float land = lmFbm(q * 2.1 + 3.0);
        vec3 ground = mix(vec3(0.09, 0.22, 0.06), vec3(0.40, 0.33, 0.19), smoothstep(0.35, 0.7, lmNoise(q * 6.0)));
        vec3 surf = land > 0.52 ? ground : mix(vec3(0.015, 0.05, 0.17), vec3(0.03, 0.12, 0.30), smoothstep(0.35, 0.52, land));
        if (abs(n.y) > 0.86 + 0.05 * lmNoise(q * 9.0)) surf = vec3(0.82, 0.88, 0.94);
        float clouds = lmFbm(q * 3.4 + vec3(frameTimeCounter * 0.003, 0.0, 0.0));
        surf = mix(surf, vec3(0.92, 0.94, 0.97), smoothstep(0.55, 0.72, clouds) * 0.85);
        float lit = max(dot(n, sunW), 0.0);
        vec3 earth = surf * (lit * 1.5 + 0.012);
        float rim = pow(1.0 - max(dot(n, -d), 0.0), 3.0);
        earth += vec3(0.22, 0.48, 1.0) * rim * (0.08 + 0.9 * smoothstep(-0.2, 0.5, dot(n, sunW)));
        col = mix(col, earth, smoothstep(R, R - 0.002, ang));
    } else {
        // Its thin air, a blue line round the lit edge.
        col += vec3(0.2, 0.45, 1.0) * exp(-(ang - R) * 90.0) * 0.35 * smoothstep(-0.4, 0.5, day);
    }
    return col;
}

#endif
