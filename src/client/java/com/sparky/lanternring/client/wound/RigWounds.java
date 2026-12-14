package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.wound.Wounds;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 🩸 BULLETWOUND: wounds on one of J's zombie models (a {@link Rig}): which limb each node is, its changed skin, its raw places and holes. */
public final class RigWounds {
	private RigWounds() {
	}

	/** The {@link BodyMap} limb a node is, or -1. Nodes left of the middle are the body's own left, whatever they are called. */
	public static int limb(Rig rig, int node) {
		boolean left = rig.rest[node * 10] < 0;
		return switch (rig.names[node]) {
			case "body" -> BodyMap.BODY;
			case "head" -> BodyMap.HEAD;
			case "jaw" -> BodyMap.JAW;
			case "arm_left", "arm_right" -> left ? BodyMap.ARM_L : BodyMap.ARM_R;
			case "leg_left", "leg_right" -> left ? BodyMap.LEG_L : BodyMap.LEG_R;
			default -> -1;
		};
	}

	private record Key(String model, int node) {
	}

	static WoundDraw.Shape shape(Rig rig, int node) {
		int limb = limb(rig, node);
		return limb < 0 || rig.meshOf[node] < 0 ? null : WoundDraw.shape(new Key(rig.id, node), () -> Cut.of(rig, node, limb == BodyMap.HEAD || limb == BodyMap.BODY));
	}

	/** Draws the nodes its wounds changed; null when none are. */
	public static TexModel.Skin skin(TexModel m, Wounds w) {
		if (w.none()) return null;
		return (node, world, pose, vc, light, overlay, tint) -> {
			int limb = limb(m.rig, node);
			if (limb < 0 || !WoundDraw.changed(limb, w)) return false;
			WoundDraw.skin(shape(m.rig, node), limb, w, world, pose, vc, light, overlay, tint);
			return true;
		};
	}

	/** The raw places and the holes, over the body. */
	public static void submit(PoseStack stack, SubmitNodeCollector collector, TexModel m, Rig.Play play, Rig.Mod mod, Wounds w, int light) {
		if (w.none()) return;
		collector.submitCustomGeometry(stack, RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			Rig rig = m.rig;
			Matrix4f[] world = rig.frames();
			rig.pose(play, mod, world);
			for (int node = 0; node < rig.n; node++) {
				WoundDraw.Shape s = shape(rig, node);
				if (s == null) continue;
				int limb = limb(rig, node);
				WoundDraw.raw(s, limb, w, world[node], pose, vc, light, 0xFFFFFFFF);
				if (limb == BodyMap.JAW && WoundDraw.changed(limb, w)) continue;
				for (Wounds.Hole h : w.holes) if (h.node() == node)
					WoundDraw.hole(s, limb, w, h, new Vector3f(h.x(), h.y(), h.z()), new Vector3f(h.dx(), h.dy(), h.dz()), 0, world[node], pose, vc, light);
			}
		});
	}

	/** The wounds' way of moving with the jerks of fresh hits on top. */
	public static Rig.Mod flinching(int entity, float age, Rig rig, Rig.Mod wounds) {
		float[][] jerk = new float[rig.n][];
		boolean any = false;
		for (int i = 0; i < rig.n; i++) {
			int limb = limb(rig, i);
			if (limb < 0 || limb == BodyMap.JAW) continue;
			float[] j = Flinch.of(entity, limb, age);
			if (Math.abs(j[0]) + Math.abs(j[1]) < 1e-3f) continue;
			jerk[i] = j;
			any = true;
		}
		if (!any) return wounds;
		return (node, name, trs) -> {
			if (wounds != null) wounds.apply(node, name, trs);
			float[] j = jerk[node];
			if (j == null) return;
			Quaternionf q = new Quaternionf().rotationZ(j[1]).rotateX(j[0]).mul(trs[3], trs[4], trs[5], trs[6]);
			trs[3] = q.x;
			trs[4] = q.y;
			trs[5] = q.z;
			trs[6] = q.w;
		};
	}
}
