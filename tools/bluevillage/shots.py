"""blender -b -P shots.py -- <out folder> <size> <glb>@<clip>:<seconds>[:view] ...   pictures of the Builder's files; --blend saves a .blend beside each glb"""
import bpy, math, os, sys
from mathutils import Vector

a = sys.argv[sys.argv.index("--") + 1:]
blend = "--blend" in a
a = [x for x in a if x != "--blend"]
out, size, jobs = a[0], int(a[1]), a[2:]
os.makedirs(out, exist_ok=True)
VIEWS = dict(q=(35, 14), front=(0, 6), side=(90, 6), back=(205, 16), top=(30, 55), low=(48, 4), other=(-40, 12))
last = None
for j in jobs:
    path, rest = j.rsplit("@", 1)
    bits = rest.split(":")
    clip, t, view = bits[0], float(bits[1]), bits[2] if len(bits) > 2 else "q"
    if path != last:
        bpy.ops.wm.read_factory_settings(use_empty=True)
        bpy.ops.import_scene.gltf(filepath=path)
        last = path
        sc = bpy.context.scene
        sc.render.fps = 24
        for m in bpy.data.materials:
            for n in m.node_tree.nodes:
                if n.type == "TEX_IMAGE":
                    n.interpolation = "Closest"
        w = bpy.data.worlds.new("w")
        sc.world = w
        w.use_nodes = True
        bg = w.node_tree.nodes.get("Background") or w.node_tree.nodes.new("ShaderNodeBackground")
        bg.inputs[0].default_value = (0.42, 0.52, 0.66, 1)
        bg.inputs[1].default_value = 0.8
        sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
        sun.data.energy = 3.2
        sun.rotation_euler = (math.radians(48), 0, math.radians(28))
        sc.collection.objects.link(sun)
        bpy.ops.mesh.primitive_plane_add(size=60)
        g = bpy.context.object
        gm = bpy.data.materials.new("g")
        gm.use_nodes = True
        gm.node_tree.nodes["Principled BSDF"].inputs[0].default_value = (0.2, 0.27, 0.17, 1)
        g.data.materials.append(gm)
        cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
        cam.data.lens = 60
        sc.collection.objects.link(cam)
        sc.camera = cam
        sc.render.engine = "BLENDER_EEVEE"
        sc.eevee.taa_render_samples = 8
        sc.view_settings.view_transform = "Standard"
        sc.render.resolution_x = sc.render.resolution_y = size
        if blend:
            bpy.ops.wm.save_as_mainfile(filepath=path[:-4] + ".blend")
    for o in bpy.data.objects:
        ad = o.animation_data
        if not ad:
            continue
        for tr in ad.nla_tracks:
            on = tr.name == clip
            tr.mute = not on
            if on:
                ad.action = None
    sc.frame_set(int(t * 24), subframe=(t * 24) % 1)
    bpy.context.view_layer.update()
    pts = [o.matrix_world @ Vector(c) for o in bpy.data.objects if o.type == "MESH" and o is not g and min(o.matrix_world.to_scale()) > 0.01 for c in o.bound_box]
    lo, hi = [min(p[i] for p in pts) for i in range(3)], [max(p[i] for p in pts) for i in range(3)]
    mid = Vector([(lo[i] + hi[i]) / 2 for i in range(3)])
    rad = max((p - mid).length for p in pts)
    yaw, el = [math.radians(v) for v in VIEWS[view]]
    d = Vector((math.sin(yaw) * math.cos(el), -math.cos(yaw) * math.cos(el), math.sin(el)))
    cam.location = mid + d * rad * 3.6
    cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()
    n = "%s_%s_%s_%s" % (os.path.basename(path)[:-4].replace("bluevillager_", ""), clip, bits[1].replace(".", ""), view)
    sc.render.filepath = os.path.join(out, n + ".png")
    bpy.ops.render.render(write_still=True)
    print("SHOT", n, "low %.3f" % lo[2])
