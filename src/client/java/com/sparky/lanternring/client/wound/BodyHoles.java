package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.Wounds;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 🩹 WOUNDSALL: the holes on a body drawn by a renderer of its own ({@link Carved}): found on its skin once, then part of that limb whatever it does. */
public final class BodyHoles {
	/** What such a body takes with it to where it is drawn. */
	public record Hurt(Wounds w, int id, Creatures.Creature made, float age, float wave, float going) {
	}

	private record Met(int part, Cut.Spot spot) {
	}

	private static final Map<Long, Met> MET = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Met> e) {
			return size() > 1500;
		}
	};

	private BodyHoles() {
	}

	static void clear() {
		MET.clear();
	}

	/** Null when there is nothing to show. */
	public static Hurt of(Entity e, float partial) {
		Wounds w = Wounds.of(e);
		if (w.none()) return null;
		var l = e instanceof net.minecraft.world.entity.LivingEntity x ? x : null;
		return new Hurt(w, e.getId(), Creatures.of(e), e.tickCount + partial, l == null ? 0 : l.walkAnimation.position(partial) * 0.6662f, l == null ? 0 : Math.min(1, l.walkAnimation.speed(partial) * 1.6f));
	}

	/** Call with the pose stack at its feet, turned so that -z is ahead, and the parts as they are drawn. */
	public static void submit(PoseStack stack, SubmitNodeCollector collector, List<Carved.Placed> parts, Hurt hurt, int light) {
		if (hurt == null || hurt.w.holes.isEmpty()) return;
		collector.order(1).submitCustomGeometry(stack, RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			for (Wounds.Hole h : hurt.w.holes) {
				Met m = MET.computeIfAbsent((long) hurt.id << 32 | h.id(), k -> meet(parts, h));
				if (m.part < 0 || m.part >= parts.size()) continue;
				Matrix4f at = parts.get(m.part).at();
				float size = h.size() / Math.max(0.01f, at.getScale(new Vector3f()).x);
				Cut.decal(m.spot, size, WoundTex.hole(h.look(), hurt.made), h.id() & 3, 0).draw(at, pose, vc, light, OverlayTexture.NO_OVERLAY, WoundTex.ink(h.look(), hurt.made));
			}
		});
	}

	private static Met meet(List<Carved.Placed> parts, Wounds.Hole h) {
		Met best = null;
		float near = Float.MAX_VALUE;
		for (int pass = 0; pass < 2 && best == null; pass++) for (int i = 0; i < parts.size(); i++) {
			Carved.Placed p = parts.get(i);
			Matrix4f back = new Matrix4f(p.at()).invert();
			Vector3f o = back.transformPosition(new Vector3f(h.x(), h.y(), h.z())), d = back.transformDirection(new Vector3f(h.dx(), h.dy(), h.dz())).normalize();
			float unit = p.at().getScale(new Vector3f()).x, far = 0;
			if (pass == 1) {
				// It has moved on since: the part nearest to the line.
				float[] b = p.skin().box();
				Vector3f to = new Vector3f((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2).sub(o);
				far = (to.length() + new Vector3f(to).cross(d).length() * 3) * unit;
				d = to.normalize();
			}
			Cut.Spot s = Cut.meet(p.skin(), o, d);
			if (s == null) continue;
			float t = pass == 0 ? s.t() * unit : far;
			if (t >= near) continue;
			near = t;
			best = new Met(i, s);
		}
		return best == null ? new Met(-1, null) : best;
	}
}
