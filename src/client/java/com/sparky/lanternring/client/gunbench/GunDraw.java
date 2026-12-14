package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🔧 GUNBENCH: a gun with what is on it, wherever it is drawn: its own parts left out where they were taken off, each other part
 * on the bone it rides on (a red dot goes back with a pistol's slide, a silencer sits on the barrel). In the model's own space:
 * metres, barrel along +x, up +y.
 */
public final class GunDraw {
	/** Where the eye goes: {@code kind} irons, dot or scope; {@code at} the spot it looks through; the dot's colour. */
	public record Sight(String kind, Vector3f at, int rgb, String part) {
		public boolean scope() {
			return kind.equals("scope");
		}
	}

	/** Parts on their way on or off: how far on each slot is (0 away, 1 home), and the part that is leaving it ("" its own). */
	public interface Moves {
		/** 0 to 1 for the part that is on now, 1 when nothing moves. */
		float on(String slot);

		/** The part that still comes off here, or null. */
		GunParts.Part leaving(String slot);

		/** Whether the one leaving is what the gun came with. */
		boolean leavingOwn(String slot);

		/** How far on the leaving one still is. */
		float off(String slot);
	}

	private static final Map<String, Matrix4f[]> REST = new HashMap<>(), NOW = new HashMap<>();
	private static final Matrix4f GONE = new Matrix4f().scaling(0);

	private GunDraw() {
	}

	private static String ride(GunSpec s, GunParts.Part p) {
		return switch (p.slot) {
			case "sight" -> GunParts.rifle(s.id) || p.kind.equals("scope") ? "g_root" : "g_slide";
			case "muzzle" -> "g_barrel";
			case "mag" -> "g_mag";
			default -> "g_root";
		};
	}

	private static TexModel model(GunSpec s, GunParts.Part p) {
		// On every gun but the 1911 the long scope leaves its bracket at home.
		return TexModel.get("part_" + (p.rail != null && GunParts.mount(s.id, p, false).at() != null ? p.rail : p.id));
	}

	private static boolean beside(GunBuild b, GunParts.Part p) {
		return p.slot.equals("laser") && GunParts.byId(b.parts().getOrDefault("light", "")) != null;
	}

	/** From a part's own model to its place on the gun at rest. */
	public static Matrix4f mount(GunSpec s, GunBuild b, GunParts.Part p) {
		GunParts.Mount m = GunParts.mount(s.id, p, beside(b, p));
		if (m.at() == null) return new Matrix4f();
		return new Matrix4f().translation(m.at()[0], m.at()[1], m.at()[2]).rotateZ(m.pitch() * Mth.DEG_TO_RAD).rotateX(m.roll() * Mth.DEG_TO_RAD).scale(m.size()[0], m.size()[1], m.size()[2])
				.translate(-m.from()[0], -m.from()[1], -m.from()[2]);
	}

	/** A spot of a part ({@code x} and height in its own model) on the gun at rest. */
	private static Vector3f spot(GunSpec s, GunBuild b, GunParts.Part p, float[] at) {
		return mount(s, b, p).transformPosition(new Vector3f(at[0], at[1], 0));
	}

	public static Sight sight(GunSpec s, GunBuild b) {
		GunParts.Part p = GunParts.in(s, b, "sight");
		if (p == null || p.eye == null) return new Sight("irons", new Vector3f(0, GunParts.irons(s.id), 0), 0, "");
		boolean own = GunParts.asCame(b, "sight");
		return new Sight(p.kind, own ? new Vector3f(p.eye[0], p.eye[1], 0) : spot(s, b, p, p.eye), p.rgb(), own ? "" : p.id);
	}

	/** Where the round leaves the gun with what is on its muzzle. */
	public static Vector3f muzzle(GunSpec s, GunBuild b) {
		GunModels.Places g = GunModels.of(s);
		Vector3f at = new Vector3f(g.muzzle(), g.bore(), 0);
		if (GunParts.asCame(b, "muzzle")) return at;
		GunParts.Part p = GunParts.in(s, b, "muzzle");
		if (p != null) {
			float[] box = model(s, p).bounds();
			return mount(s, b, p).transformPosition(new Vector3f(box[3], 0.114f, 0));
		}
		float[] end = GunParts.barrel(s.id);
		return end == null ? at : new Vector3f(end[0], end[1], 0);
	}

	/** Where a lamp's light or a laser's beam comes out, or null when the gun has none. */
	public static Vector3f lamp(GunSpec s, GunBuild b, String slot) {
		GunParts.Part p = GunParts.byId(b.parts().getOrDefault(slot, ""));
		return p == null || p.end == null ? null : spot(s, b, p, p.end);
	}

	/** The middle of where a slot's part sits, on it or not: for the bench's dots. */
	public static Vector3f place(GunSpec s, GunBuild b, String slot) {
		GunParts.Part p = GunParts.byId(b.parts().getOrDefault(slot, ""));
		if (p != null) {
			float[] x = model(s, p).bounds();
			return mount(s, b, p).transformPosition(new Vector3f((x[0] + x[3]) / 2, (x[1] + x[4]) / 2, (x[2] + x[5]) / 2));
		}
		GunModels.Places g = GunModels.of(s);
		boolean rifle = GunParts.rifle(s.id);
		// Nothing there yet: where the first part that fits would sit.
		if (slot.equals("light") || slot.equals("laser") || slot.equals("grip") && rifle && GunParts.in(s, b, slot) == null) for (String id : GunParts.options(s.id, slot)) {
			if (GunParts.byId(id) == null) continue;
			// Beside where the light goes, so the two dots are never on each other.
			if (slot.equals("laser") && GunParts.byId(b.parts().getOrDefault("light", "")) == null) b = b.with("light", "light1");
			return place(s, b.with(slot, id), slot);
		}
		return switch (slot) {
			case "sight" -> new Vector3f(rifle ? 0.12f : 0.04f, GunParts.irons(s.id), 0);
			case "muzzle" -> muzzle(s, b);
			case "mag" -> g.model().nodeAt("g_mag", null).add(0, rifle ? -0.05f : -0.04f, 0);
			case "stock" -> new Vector3f(rifle ? -0.15f : -0.02f, rifle ? 0.02f : 0.07f, 0);
			case "grip" -> rifle ? new Vector3f(g.fore()) : new Vector3f(g.grip()).add(-0.005f, -0.02f, 0);
			case "light" -> new Vector3f(g.fore()).add(rifle ? 0.06f : 0.02f, 0, 0);
			default -> new Vector3f(g.fore()).add(rifle ? -0.06f : 0.05f, 0.015f, 0);
		};
	}

	private static final Map<String, float[]> BOUNDS = new HashMap<>();

	/** The box round a gun and all that is on it, at rest: least x, y, z, most x, y, z. */
	public static float[] bounds(GunSpec s, GunBuild b) {
		return BOUNDS.computeIfAbsent(s.id + b.parts(), k -> {
			TexModel gun = GunModels.of(s).model();
			float[] out = {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
			Matrix4f[] world = gun.rig.frames();
			gun.rig.pose(null, null, world);
			for (int i = 0; i < gun.rig.n; i++) {
				String name = gun.rig.names[i];
				if (gun.rig.meshOf[i] < 0 || name.contains("flash") || name.contains("casing")) continue;
				if (name.startsWith("own_")) {
					String what = name.substring(4, name.indexOf('_', 4));
					if (!GunParts.asCame(b, what.equals("glass") ? "sight" : what)) continue;
				}
				float[] p = gun.rig.mesh[gun.rig.meshOf[i]].pos();
				for (int v = 0; v < p.length; v += 3) grow(out, world[i].transformPosition(new Vector3f(p[v], p[v + 1], p[v + 2])));
			}
			for (String slot : GunParts.SLOTS) {
				GunParts.Part p = GunParts.byId(b.parts().getOrDefault(slot, ""));
				if (p == null) continue;
				float[] x = model(s, p).bounds();
				Matrix4f m = mount(s, b, p);
				for (int i = 0; i < 8; i++) grow(out, m.transformPosition(new Vector3f(x[(i & 1) * 3], x[1 + (i >> 1 & 1) * 3], x[2 + (i >> 2 & 1) * 3])));
			}
			return out;
		});
	}

	private static void grow(float[] b, Vector3f p) {
		for (int k = 0; k < 3; k++) {
			b[k] = Math.min(b[k], p.get(k));
			b[k + 3] = Math.max(b[k + 3], p.get(k));
		}
	}

	/**
	 * Draws it posed for {@code play}. {@code through}: the eye is at the sight, so glass is not in the way and the scope's tube
	 * is left to SightView. {@code moves} may be null.
	 */
	public static void submit(PoseStack stack, SubmitNodeCollector out, GunSpec s, GunBuild b, Rig.Play play, boolean through, Moves moves, int light, int overlay) {
		GunModels.Places g = GunModels.of(s);
		TexModel gun = g.model();
		Vector3f end = muzzle(s, b);
		float dx = end.x - g.muzzle(), dy = end.y - g.bore(), flash = (float) Math.sqrt(Math.max(0, s.flash));
		Map<String, Matrix4f> own = new HashMap<>();
		String hides = null;
		for (String slot : GunParts.SLOTS) {
			GunParts.Part o = GunParts.own(s.id, slot), p = GunParts.in(s, b, slot);
			if (p != null && p.hides != null) hides = p.hides;
			if (o == null) continue;
			boolean home = GunParts.asCame(b, slot);
			if (home) {
				if (moves != null && moves.on(slot) < 1) own.put(slot, moves.on(slot) <= 0.001f ? GONE : way(s, slot, moves.on(slot)));
			} else own.put(slot, moves != null && moves.leaving(slot) != null && moves.leavingOwn(slot) ? way(s, slot, moves.off(slot)) : GONE);
		}
		boolean scope = through && sight(s, b).scope();
		String mag = hides;
		Rig.Mod mod = (node, name, trs) -> {
			GunModels.CASE_FLIES.apply(node, name, trs);
			if (name.equals("g_flash")) {
				trs[0] += dx;
				trs[1] += dy;
				for (int i = 7; i < 10; i++) trs[i] *= flash;
			} else if (name.equals(mag)) trs[7] = trs[8] = trs[9] = 0;
			else if (name.startsWith("own_")) {
				String what = name.substring(4, name.indexOf('_', 4)), slot = what.equals("glass") ? "sight" : what;
				Matrix4f m = own.get(slot);
				if (m == GONE || through && what.equals("glass") || scope && slot.equals("sight")) trs[7] = trs[8] = trs[9] = 0;
				else if (m != null) {
					// Moves are straight for what the gun came with: its boxes hang on their own bone.
					trs[0] += m.m30();
					trs[1] += m.m31();
					trs[2] += m.m32();
				}
			}
		};
		gun.submit(stack, out, play, mod, null, light, overlay, 0xFFFFFFFF);
		if (b.parts().isEmpty() && moves == null) return;
		Matrix4f[] rest = REST.computeIfAbsent(gun.id, k -> {
			Matrix4f[] w = gun.rig.frames();
			gun.rig.pose(null, null, w);
			return w;
		}), now = NOW.computeIfAbsent(gun.id, k -> gun.rig.frames());
		gun.rig.pose(play, null, now);
		for (String slot : GunParts.SLOTS) {
			GunParts.Part p = GunParts.byId(b.parts().getOrDefault(slot, ""));
			if (p != null && !(scope && slot.equals("sight"))) part(stack, out, s, b, p, rest, now, moves == null ? 1 : moves.on(slot), light, overlay);
			if (moves != null && moves.leaving(slot) != null && !moves.leavingOwn(slot)) part(stack, out, s, b, moves.leaving(slot), rest, now, moves.off(slot), light, overlay);
		}
	}

	private static void part(PoseStack stack, SubmitNodeCollector out, GunSpec s, GunBuild b, GunParts.Part p, Matrix4f[] rest, Matrix4f[] now, float on, int light, int overlay) {
		if (on <= 0.001f) return;
		int bone = GunModels.of(s).model().rig.node(ride(s, p));
		Matrix4f m = new Matrix4f();
		if (bone >= 0) m.set(now[bone]).mul(new Matrix4f(rest[bone]).invert());
		if (on < 1) m.mul(way(s, p.slot, on));
		stack.pushPose();
		stack.mulPose(m.mul(mount(s, b, p)));
		model(s, p).submit(stack, out, null, light, overlay, 0xFFFFFFFF, !((p.slot.equals("light") || p.slot.equals("laser")) && b.dark()));
		stack.popPose();
	}

	/**
	 * How a part goes on, as J picked them: a silencer slides up and screws on, a sight is set on a little ahead and slides back
	 * into its groove, a lamp slides on from the front, a magazine is pushed up, a stock comes from behind, grips from below.
	 */
	static Matrix4f way(GunSpec s, String slot, float on) {
		float size = GunParts.rifle(s.id) ? 1.5f : 1, first = ease(on / 0.55f), then = ease((on - 0.55f) / 0.45f);
		Matrix4f m = new Matrix4f();
		switch (slot) {
			case "muzzle" -> {
				float bore = GunModels.of(s).bore();
				m.translation(((1 - first) * 0.16f + (1 - then) * 0.014f) * size, bore, 0).rotateX((1 - then) * Mth.TWO_PI * 2).translate(0, -bore, 0);
			}
			case "sight" -> m.translation((1 - then) * 0.05f * size, (1 - first) * 0.09f * size, 0);
			case "mag" -> m.translation(-(1 - first) * 0.03f, -((1 - first) * 0.12f + (1 - then) * 0.02f) * size, 0);
			case "stock" -> m.translation(-((1 - first) * 0.16f + (1 - then) * 0.02f) * size, 0, 0);
			case "grip" -> m.translation(0, -((1 - first) * 0.09f + (1 - then) * 0.01f) * size, 0);
			default -> m.translation(((1 - first) * 0.1f + (1 - then) * 0.03f) * size, -(1 - first) * 0.012f * size, 0);
		}
		return m;
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}
}
