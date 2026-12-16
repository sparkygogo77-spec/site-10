"""
🌙 MOONFLIGHT2 (15 Dec 2026): teach J's shader pack the moon.

J plays with Iris and "ComplementaryUnbound_r5.8.1 + Lantern Ring.zip". Complementary treats every dimension it does
not know as the overworld, so on the moon it drew a blue sky and its volumetric clouds over the mod's space. This makes
a copy of a Complementary pack with one more dimension folder, world_lr_moon, for lanternring:moon: the overworld's
programs with LANTERN_MOON defined, which turns off clouds, aurora, nebulae, light shafts and sunrise colours, border and atmospheric fog,
and draws the sky from lanternMoonSky.glsl (black space, stars, the milky way, a small far sun, a huge earth).

    python tools/moonpack/make_moon_pack.py "<pack>.zip" "<pack> + Moon.zip"

The source zip is only read. The mod sees the new folder (IrisSwitch) and keeps shaders on while he stands on the moon.
"""
import os
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
MOON = "world_lr_moon"

COMMON_BLOCK = """//Lantern Ring moon (MOONFLIGHT2): no air, so no clouds, no haze, no shafts of light//
    #ifdef LANTERN_MOON
        #undef CLOUD_STYLE
        #define CLOUD_STYLE 0
        #undef BORDER_FOG
        #undef ATMOSPHERIC_FOG
        #undef AURORA_STYLE
        #define AURORA_STYLE 0
        #undef NIGHT_NEBULAE
        #define NIGHT_NEBULAE -1
        #undef LIGHTSHAFT_QUALI_DEFINE
        #define LIGHTSHAFT_QUALI_DEFINE 0
        #undef LIGHTSHAFT_QUALI
        #define LIGHTSHAFT_QUALI 0
    #endif

//Define Handling//"""

# White sunlight with no sunrise colours, and a darker fill: no air scatters light into the shadows.
LIGHT = """        #ifdef LANTERN_MOON
            vec3 lightColor   = vec3(dot(mix(clearLightColor, rainLightColor, rainFactor), vec3(0.3333))) * vec3(1.0, 0.98, 0.95) * 1.1;
            vec3 ambientColor = vec3(dot(mix(clearAmbientColor, rainAmbientColor, rainFactor), vec3(0.3333))) * 0.5;
        #else
        vec3 lightColor   = mix(clearLightColor, rainLightColor, rainFactor);
        vec3 ambientColor = mix(clearAmbientColor, rainAmbientColor, rainFactor);
        #endif"""

SKY_INCLUDE = """#include "/lib/colors/skyColors.glsl"
#ifdef LANTERN_MOON
    #include "/lib/atmospherics/lanternMoonSky.glsl"
#endif"""

SKY_DRAW = """            #ifdef LANTERN_MOON
                color.rgb = LanternMoonSky(normalize(playerPos), normalize(mat3(gbufferModelViewInverse) * sunVec));
            #endif
            #ifdef NETHER
                color.rgb = netherColor"""


def once(text, old, new, where):
    n = text.count(old)
    if n != 1:
        raise SystemExit(f"{where}: expected one '{old[:40]}...', found {n}; this pack is not the Complementary it was made for")
    return text.replace(old, new)


def main(src, dst):
    if os.path.abspath(src) == os.path.abspath(dst):
        raise SystemExit("write the new pack beside the old one, not over it")
    with zipfile.ZipFile(src) as zin:
        names = zin.namelist()
        if any(n.startswith(f"shaders/{MOON}/") for n in names):
            raise SystemExit("this pack already knows the moon")
        files = {n: zin.read(n) for n in names}

    nl = lambda b: "\r\n" if b"\r\n" in b else "\n"

    d = files["shaders/dimension.properties"]
    t = d.decode("utf-8")
    t = once(t, "dimension.world0=*", f"dimension.{MOON}=lanternring:moon{nl(d)}{nl(d)}dimension.world0=*", "dimension.properties")
    files["shaders/dimension.properties"] = t.encode("utf-8")

    # Programs the pack switches off per world folder (shadows, FXAA, coloured light) go off in the moon's too.
    sp = files["shaders/shaders.properties"]
    t = sp.decode("utf-8")
    lines = t.split(nl(sp))
    out = []
    for line in lines:
        out.append(line)
        k = line.strip()
        if k.startswith("program.world0/"):
            out.append(line.replace("program.world0/", f"program.{MOON}/"))
    files["shaders/shaders.properties"] = nl(sp).join(out).encode("utf-8")

    c = files["shaders/lib/common.glsl"]
    t = c.decode("utf-8")
    t = once(t, "//Define Handling//", COMMON_BLOCK.replace("\n", nl(c)), "lib/common.glsl")
    files["shaders/lib/common.glsl"] = t.encode("utf-8")

    p = files["shaders/program/deferred1.glsl"]
    t = p.decode("utf-8")
    t = once(t, '#include "/lib/colors/skyColors.glsl"', SKY_INCLUDE.replace("\n", nl(p)), "program/deferred1.glsl include")
    t = once(t, "            #ifdef NETHER" + nl(p) + "                color.rgb = netherColor", SKY_DRAW.replace("\n", nl(p)), "program/deferred1.glsl sky")
    files["shaders/program/deferred1.glsl"] = t.encode("utf-8")

    l = files["shaders/lib/colors/lightAndAmbientColors.glsl"]
    t = l.decode("utf-8")
    t = once(t, "        vec3 lightColor   = mix(clearLightColor, rainLightColor, rainFactor);" + nl(l) + "        vec3 ambientColor = mix(clearAmbientColor, rainAmbientColor, rainFactor);",
             LIGHT.replace("\n", nl(l)), "lib/colors/lightAndAmbientColors.glsl")
    files["shaders/lib/colors/lightAndAmbientColors.glsl"] = t.encode("utf-8")

    with open(os.path.join(HERE, "lanternMoonSky.glsl"), "rb") as f:
        files["shaders/lib/atmospherics/lanternMoonSky.glsl"] = f.read()

    made = 0
    for n in list(files):
        if not n.startswith("shaders/world0/") or n.endswith("/"):
            continue
        b = files[n]
        new = f"shaders/{MOON}/" + n[len("shaders/world0/"):]
        if n.endswith((".fsh", ".vsh", ".gsh", ".csh", ".glsl")) and b"#define OVERWORLD" in b:
            b = b.replace(b"#define OVERWORLD", b"#define OVERWORLD" + nl(b).encode() + b"#define LANTERN_MOON", 1)
        files[new] = b
        made += 1

    with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
        for n, b in files.items():
            zout.writestr(n, b)
    print(f"{dst}: {made} moon programs, sky from lanternMoonSky.glsl")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(sys.argv[1], sys.argv[2])
