package com.sparky.lanternring.client.zombies;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Rig;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🧟 KINO: one of J's textured Builder models (a gun, a zombie), packed by {@code tools/glb_to_ktm.py}: the same boxes, the
 * same pixels and the same clips as in the Builder, on their node tree ({@link Rig}, read and posed on the server too). Drawn
 * in the model's own space (glTF, Y up); the caller turns it. Posing happens while it is drawn, so one model can be on screen
 * many times at different moments.
 */
public final class TexModel {
	/** 🩸 BULLETWOUND: draws a node in its own way (a head with blocks missing, a caved side); false leaves it to the model. */
	public interface Skin {
		boolean draw(int node, Matrix4f world, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint);
	}

	private static final Map<String, TexModel> CACHE = new HashMap<>();

	public final String id;
	public final Identifier texture, glow;
	public final Rig rig;
	private final Matrix4f[] world;
	private final Matrix4f tmp = new Matrix4f();
	private final Vector3f ps = new Vector3f(), ns = new Vector3f();

	public static TexModel get(String id) {
		return CACHE.computeIfAbsent(id, TexModel::new);
	}

	private TexModel(String id) {
		this.id = id;
		texture = LanternRing.id("textures/ktm/" + id + ".png");
		Identifier g = null;
		try (InputStream e = TexModel.class.getResourceAsStream("/assets/lanternring/textures/ktm/" + id + "_e.png")) {
			if (e != null) g = LanternRing.id("textures/ktm/" + id + "_e.png");
		} catch (IOException ignored) {
			/* no glow picture */
		}
		glow = g;
		rig = Rig.get(id);
		world = rig.frames();
	}

	/** The clip's length in seconds (0 when the model has none by that name). */
	public float seconds(String name) {
		return rig.seconds(name);
	}

	/** Where a node (a muzzle, a hand) sits for this moment, in model space. */
	public Vector3f nodeAt(String name, Rig.Play play) {
		rig.pose(play, null, world);
		int i = rig.node(name);
		return i < 0 ? new Vector3f() : world[i].getTranslation(new Vector3f());
	}

	/** Draws the model posed for {@code play} in the space {@code stack} is in; its glow picture is drawn over it, full bright. */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Rig.Play play, int light, int overlay, int tint) {
		submit(stack, collector, play, null, null, light, overlay, tint);
	}

	/** 🧟 ZOMBIEFINISH: the same, its lamps out when {@code lit} is false (a machine without power). */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Rig.Play play, int light, int overlay, int tint, boolean lit) {
		if (lit) submit(stack, collector, play, light, overlay, tint);
		else collector.submitCustomGeometry(stack, RenderTypes.entityCutout(texture), (p, vc) -> draw(p, vc, play, null, null, light, overlay, tint));
	}

	private float[] bounds;

	/** 🧟 ZOMBIEFINISH: the model's box at rest: least x, y, z, most x, y, z, its flash and flying case left out. */
	public float[] bounds() {
		if (bounds != null) return bounds;
		rig.pose(null, null, world);
		float[] b = {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
		Vector3f v = new Vector3f();
		for (int node = 0; node < rig.n; node++) {
			int m = rig.meshOf[node];
			if (m < 0 || rig.names[node].contains("flash") || rig.names[node].contains("casing")) continue;
			float[] p = rig.mesh[m].pos();
			for (int i = 0; i < p.length; i += 3) {
				world[node].transformPosition(v.set(p[i], p[i + 1], p[i + 2]));
				for (int k = 0; k < 3; k++) {
					b[k] = Math.min(b[k], v.get(k));
					b[k + 3] = Math.max(b[k + 3], v.get(k));
				}
			}
		}
		return bounds = b;
	}

	/** The same with every node's pose changed by {@code mod} and some nodes drawn by {@code skin} (either may be null). */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Rig.Play play, Rig.Mod mod, Skin skin, int light, int overlay, int tint) {
		submit(stack, collector, play, mod, skin, light, overlay, tint, null);
	}

	/** 🧪 GUNLAB: the same in another picture laid on the same pixels (a camo); null is its own. */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Rig.Play play, Rig.Mod mod, Skin skin, int light, int overlay, int tint, Identifier paint) {
		collector.submitCustomGeometry(stack, RenderTypes.entityCutout(paint == null ? texture : paint), (p, vc) -> draw(p, vc, play, mod, skin, light, overlay, tint));
		if (glow != null) collector.submitCustomGeometry(stack, RenderTypes.eyes(glow), (p, vc) -> draw(p, vc, play, mod, skin, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
	}

	/** 🎯 GUNPLAY: the same boxes in a render type of the caller's (the chalk wall gun: its chalk picture, its faint glow). */
	public void submitAs(PoseStack stack, SubmitNodeCollector collector, net.minecraft.client.renderer.rendertype.RenderType type, Rig.Play play, int light, int overlay, int tint) {
		collector.submitCustomGeometry(stack, type, (p, vc) -> draw(p, vc, play, null, null, light, overlay, tint));
	}

	private void draw(PoseStack.Pose pose, VertexConsumer vc, Rig.Play play, Rig.Mod mod, Skin skin, int light, int overlay, int tint) {
		rig.pose(play, mod, world);
		for (int node = 0; node < rig.n; node++) {
			int m = rig.meshOf[node];
			if (m < 0) continue;
			tmp.set(world[node]);
			// A part its clip sized to nothing (the muzzle flash between shots) is not drawn; some are packed very small, so it is measured against its own size at rest.
			float own = Math.abs(rig.rest[node * 10 + 7] * rig.rest[node * 10 + 8] * rig.rest[node * 10 + 9]);
			if (own == 0 || Math.abs(tmp.determinant3x3()) < own * 1e-6f) continue;
			if (skin != null && skin.draw(node, tmp, pose, vc, light, overlay, tint)) continue;
			short[] ix = rig.mesh[m].idx();
			for (int t = 0; t < ix.length; t += 3) {
				vertex(pose, vc, m, ix[t] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 1] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 2] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 2] & 0xFFFF, light, overlay, tint);
			}
		}
	}

	private void vertex(PoseStack.Pose pose, VertexConsumer vc, int m, int i, int light, int overlay, int tint) {
		float[] p = rig.mesh[m].pos(), nm = rig.mesh[m].nor(), u = rig.mesh[m].uv();
		tmp.transformPosition(ps.set(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]));
		tmp.transformDirection(ns.set(nm[i * 3], nm[i * 3 + 1], nm[i * 3 + 2])).normalize();
		vc.addVertex(pose, ps.x, ps.y, ps.z).setColor(tint).setUv(u[i * 2], u[i * 2 + 1]).setOverlay(overlay).setLight(light).setNormal(pose, ns.x, ns.y, ns.z);
	}
}
