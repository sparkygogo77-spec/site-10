package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sparky.lanternring.client.mixin.ModelPartAccessor;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.Limbs;
import com.sparky.lanternring.wound.WoundPose;
import com.sparky.lanternring.wound.Wounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: wounds on the game's own models (zombies, players, villagers, animals, everything a LivingEntityRenderer
 * draws). Its parts bend the way {@link WoundPose} bends J's zombies; a part that lost something is hidden and drawn cut
 * ({@link WoundDraw}) with whatever picture was bound, so clothes and armour are cut with the body under them; {@link Layer}
 * adds the raw places and the holes. A body with no wounds carries nothing and costs nothing.
 */
public final class WoundedModel {
	/** What a hurt body takes with it to where it is drawn. */
	private record Body(Wounds w, int id, float age, boolean four, boolean down, float yaw, Creatures.Creature made, boolean dead) {
	}

	private static final RenderStateDataKey<Body> BODY = RenderStateDataKey.create(() -> "lanternring wounds");
	private static final RenderStateDataKey<Matrix4f> FEET = RenderStateDataKey.create(() -> "lanternring wounded feet");
	/** A villager's folded arms: one part for both. */
	private static final int FOLDED = 20;

	private WoundedModel() {
	}

	/* ---------------- what goes along ---------------- */

	public static void extract(LivingEntity e, EntityRenderState state, float partial) {
		FabricRenderState s = (FabricRenderState) state;
		Wounds w = Wounds.of(e);
		boolean dead = CorpseClient.lies(e);
		if (w.none() && !Flinch.any(e.getId()) && !dead && !SwayClient.any(e.getId())) {
			if (s.getData(BODY) != null) s.setData(BODY, null);
			return;
		}
		boolean person = BodyMap.shape(e) == BodyMap.Shape.PERSON && (e.getPose() == Pose.STANDING || e.getPose() == Pose.CROUCHING || e.getPose() == Pose.DYING);
		s.setData(BODY, new Body(w, e.getId(), e.tickCount + partial, BodyMap.shape(e) == BodyMap.Shape.FOUR_LEGS, person && w.drags() && !dead,
				state instanceof LivingEntityRenderState l ? l.bodyRot : e.getYRot(), Creatures.of(e), dead));
	}

	private static Body body(Object state) {
		return state instanceof EntityRenderState && state instanceof FabricRenderState f ? f.getData(BODY) : null;
	}

	/** Where its feet are, before it is turned: the holes' places are measured from there. */
	public static void feet(EntityRenderState state, PoseStack stack) {
		Body b = body(state);
		if (b != null && !b.w.holes.isEmpty()) ((FabricRenderState) state).setData(FEET, new Matrix4f(stack.last().pose()));
	}

	/** One whose knee is gone lies face down, as {@link BodyMap#lieDown} has it for the bullets. */
	public static void lieDown(LivingEntityRenderState state, PoseStack stack) {
		Body b = body(state);
		if (b == null || !b.down) return;
		// Dying, the game tips it on its side: this one is on the ground already.
		if (state.deathTime > 0) stack.rotateDegrees(Axis.ZP, -90 * Math.min(1, Mth.sqrt(Math.max(0, (state.deathTime - 1) / 20f * 1.6f))));
		stack.mulPose(BodyMap.lieDown(new Matrix4f()));
	}

	/* ---------------- a model's parts ---------------- */

	/** One part that has boxes, the way down to it from the root, and which limb it is (-1: just a part). */
	private record Node(ModelPart part, ModelPart[] path, String name, int limb) {
		Matrix4f place() {
			PoseStack s = new PoseStack();
			for (ModelPart p : path) p.translateAndRotate(s);
			return new Matrix4f(s.last().pose());
		}
	}

	private static final class Frame {
		final List<Node> nodes = new ArrayList<>();
		final Map<String, ModelPart> byName = new HashMap<>();
		float hip = 12;
		/** 🩹 WOUNDSALL: the limbs of a body that is not a person's, by {@link Limbs}: front legs, hind legs, wings or fins, left then right; tails. */
		final List<ModelPart>[] fore = lists(), hind = lists(), wing = lists();
		final List<ModelPart> tail = new ArrayList<>();
		/** What stands beside the trunk in the model and leans with it. */
		final List<ModelPart> trunk = new ArrayList<>();
		/** How long its legs are. */
		float leg = 6;

		@SuppressWarnings("unchecked")
		private static List<ModelPart>[] lists() {
			return new List[] {new ArrayList<ModelPart>(), new ArrayList<ModelPart>()};
		}
	}

	/** Finds the limbs of any model by their names, the topmost part of each. */
	private static void limbs(Frame f, ModelPart p, String path, List<ModelPart> beside, boolean in) {
		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) p).lanternring$children();
		for (Map.Entry<String, ModelPart> e : children.entrySet()) {
			String name = path + "/" + e.getKey();
			ModelPart c = e.getValue();
			float[] b = reach(c);
			int limb = e.getKey().startsWith("lanternring_") ? BodyMap.BODY : Limbs.of(name, c.x + (b[0] + b[3]) / 2 < 0);
			boolean takes = true;
			if (in) takes = false;
			else switch (limb) {
				case BodyMap.ARM_L -> f.fore[0].add(c);
				case BodyMap.ARM_R -> f.fore[1].add(c);
				case BodyMap.LEG_L -> f.hind[0].add(c);
				case BodyMap.LEG_R -> f.hind[1].add(c);
				case BodyMap.WING_L -> f.wing[0].add(c);
				case BodyMap.WING_R -> f.wing[1].add(c);
				case BodyMap.TAIL -> f.tail.add(c);
				default -> takes = false;
			}
			if (takes && (limb == BodyMap.LEG_L || limb == BodyMap.ARM_L)) f.leg = Math.max(2, b[4]);
			if (e.getKey().equals("body") && f.trunk.isEmpty()) children.forEach((n, o) -> {
				int l = Limbs.of(path + "/" + n, false);
				if (l == BodyMap.BODY || l == BodyMap.HEAD || l == BodyMap.NECK || l == BodyMap.TAIL || l == BodyMap.SHELL || l == BodyMap.JAW) f.trunk.add(o);
			});
			limbs(f, c, name, beside, in || takes);
		}
	}

	/** The box round a part's own boxes, in pixels. */
	private static float[] reach(ModelPart p) {
		float[] b = {0, 0, 0, 0, 0, 0};
		for (ModelPart.Cube c : ((ModelPartAccessor) (Object) p).lanternring$cubes()) {
			b[0] = Math.min(b[0], c.minX);
			b[3] = Math.max(b[3], c.maxX);
			b[4] = Math.max(b[4], c.maxY);
		}
		return b;
	}

	private static final Map<ModelPart, Frame> FRAMES = new WeakHashMap<>();

	static int limb(String name) {
		return switch (name) {
			case "head" -> BodyMap.HEAD;
			case "body" -> BodyMap.BODY;
			case "left_arm", "left_front_leg" -> BodyMap.ARM_L;
			case "right_arm", "right_front_leg" -> BodyMap.ARM_R;
			case "left_leg", "left_hind_leg" -> BodyMap.LEG_L;
			case "right_leg", "right_hind_leg" -> BodyMap.LEG_R;
			case "arms" -> FOLDED;
			default -> -1;
		};
	}

	private static Frame frame(Model<?> model) {
		return FRAMES.computeIfAbsent(model.root(), root -> {
			Frame f = new Frame();
			walk(f, root, "root", List.of(), false);
			ModelPart leg = f.byName.getOrDefault("left_leg", f.byName.get("left_hind_leg"));
			if (leg != null) f.hip = leg.getInitialPose().y();
			limbs(f, root, "", List.of(), false);
			return f;
		});
	}

	private static void walk(Frame f, ModelPart p, String name, List<ModelPart> above, boolean inLimb) {
		List<ModelPart> path = new ArrayList<>(above);
		path.add(p);
		int limb = limb(name);
		f.byName.putIfAbsent(name, p);
		// What hangs on a limb (a hat, a sleeve) is part of that limb's skin.
		boolean own = !((ModelPartAccessor) (Object) p).lanternring$cubes().isEmpty() && (limb >= 0 || !inLimb);
		if (own) f.nodes.add(new Node(p, path.toArray(ModelPart[]::new), name, limb));
		boolean in = inLimb || own && limb >= 0;
		((ModelPartAccessor) (Object) p).lanternring$children().forEach((n, c) -> walk(f, c, n, path, in));
	}

	private record Key(ModelPart part, int shown, boolean brim) {
	}

	/** Which of the things hanging on a limb are shown, as bits. */
	private static int shown(ModelPart p) {
		int bits = 1;
		for (ModelPart c : ((ModelPartAccessor) (Object) p).lanternring$children().values()) bits = bits * 3 + (c.visible ? 1 + shown(c) % 2 : 0);
		return bits;
	}

	private static WoundDraw.Shape shape(Node n, boolean brim) {
		return WoundDraw.shape(new Key(n.part, shown(n.part), brim), () -> Cut.of(n.part, brim));
	}

	private static boolean changed(Node n, Wounds w) {
		return n.limb >= 0 && n.limb != FOLDED && WoundDraw.changed(n.limb, w);
	}

	/* ---------------- how it moves ---------------- */

	/** Turns a part about a point and with it. */
	private static void turn(ModelPart p, Quaternionf by, float hip, float drop) {
		Vector3f at = new Vector3f(p.x, p.y - hip, p.z);
		by.transform(at);
		p.x = at.x;
		p.y = at.y + hip + drop;
		p.z = at.z;
		Vector3f e = new Quaternionf(by).mul(new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot)).getEulerAnglesZYX(new Vector3f());
		p.xRot = e.x;
		p.yRot = e.y;
		p.zRot = e.z;
	}

	private static void toward(ModelPart p, float x, float y, float z, float f) {
		p.xRot = Mth.lerp(f, p.xRot, x);
		p.yRot = Mth.lerp(f, p.yRot, y);
		p.zRot = Mth.lerp(f, p.zRot, z);
	}

	/**
	 * Bends the parts after {@code setupAnim}. The game's models hang upside down (y down, the body's own left on +x), so a turn
	 * about z keeps the sign it has in {@link WoundPose} and turns about x and y flip.
	 */
	private static void bend(Frame f, EntityRenderState state, Body b) {
		wounds(f, state, b);
		swing(f, SwayClient.pose(state), b);
	}

	/**
	 * 🤸 BODIES2: arms, head and a dead body's legs swing free on top of the pose they have, held item or not ({@link
	 * SwayClient}); off balance the arms go out wide to catch it, and windmill while it goes over. A model hangs upside down: a
	 * swing toward the body's back is +x turn, toward its right +z (a head the other way round, its top going).
	 */
	private static void swing(Frame f, SwayClient.Pose p, Body b) {
		if (p == null) return;
		float[] s = p.swing();
		ModelPart head = f.byName.get("head");
		if (head != null) {
			head.xRot -= s[SwayClient.HEAD + 1];
			head.zRot -= s[SwayClient.HEAD];
		}
		float reach = p.reach(), mill = p.phase() == com.sparky.lanternring.body.SwayState.FALLS ? Mth.sin(p.age() * 1.1f) * 0.5f : Mth.sin(p.age() * 0.55f) * 0.18f;
		if (b.made.plan() == Creatures.Plan.PERSON) {
			ModelPart armL = f.byName.get("left_arm"), armR = f.byName.get("right_arm"), arms = f.byName.get("arms");
			ModelPart legL = f.byName.get("left_leg"), legR = f.byName.get("right_leg");
			for (int k = 0; k < 2; k++) {
				ModelPart arm = k == 0 ? armL : armR;
				if (arm == null) continue;
				int i = k == 0 ? SwayClient.ARM_L : SwayClient.ARM_R, out = k == 0 ? -1 : 1;
				// Out wide and a little forward, the two going opposite ways.
				arm.zRot += out * reach * 1.25f + s[i];
				arm.xRot += s[i + 1] - reach * (0.35f + mill * (k == 0 ? 1 : -1));
			}
			if (arms != null) {
				// Folded arms let go when it is thrown about.
				arms.xRot += (s[SwayClient.ARM_L + 1] + s[SwayClient.ARM_R + 1]) * 0.5f - reach * 0.6f;
				arms.y += reach * 1.5f;
			}
			if (p.dead()) for (int k = 0; k < 2; k++) {
				ModelPart leg = k == 0 ? legL : legR;
				if (leg == null) continue;
				leg.xRot += s[SwayClient.LEGS + 1] * (k == 0 ? 1 : 0.8f);
				leg.zRot += s[SwayClient.LEGS] * (k == 0 ? 0.8f : 1);
			}
			return;
		}
		// Four legs and the rest: the front legs swing like arms, and once dead the back ones too.
		for (int k = 0; k < 2; k++) {
			int i = k == 0 ? SwayClient.ARM_L : SwayClient.ARM_R, out = k == 0 ? -1 : 1;
			for (ModelPart leg : f.fore[k]) {
				leg.zRot += s[i] * (p.dead() ? 1 : 0.35f) + out * reach * 0.3f;
				leg.xRot += s[i + 1] * (p.dead() ? 1 : 0.35f);
			}
			if (p.dead()) for (ModelPart leg : f.hind[k]) {
				leg.zRot += s[SwayClient.LEGS];
				leg.xRot += s[SwayClient.LEGS + 1];
			}
			for (ModelPart wing : f.wing[k]) wing.zRot += out * (reach * 0.5f + s[i] * 0.5f);
		}
	}

	private static void wounds(Frame f, EntityRenderState state, Body b) {
		Wounds w = b.w;
		if (b.dead) {
			slack(f, b);
			return;
		}
		ModelPart head = f.byName.get("head"), body = f.byName.get("body"), armL = f.byName.get("left_arm"), armR = f.byName.get("right_arm"), arms = f.byName.get("arms");
		ModelPart legL = f.byName.getOrDefault("left_leg", f.byName.get("left_hind_leg")), legR = f.byName.getOrDefault("right_leg", f.byName.get("right_hind_leg"));
		ModelPart foreL = f.byName.get("left_front_leg"), foreR = f.byName.get("right_front_leg");
		if (b.made.plan() != Creatures.Plan.PERSON) {
			beast(f, state, b);
			return;
		}
		LivingEntityRenderState s = (LivingEntityRenderState) state;
		float wave = s.walkAnimationPos * 0.6662f, stride = wave / Mth.TWO_PI, going = Math.min(1, s.walkAnimationSpeed * 1.6f);
		float[] jb = Flinch.of(b.id, BodyMap.BODY, b.age), jh = Flinch.of(b.id, BodyMap.HEAD, b.age);
		if (b.down) {
			// It goes slowly, so its pulls are counted three to the step and are never half-hearted.
			crawl(b, w, head, body, armL, armR, legL, legR, wave * 3, Math.min(1, s.walkAnimationSpeed * 8), jb, jh);
			return;
		}
		WoundPose.Gait g = WoundPose.gait(w, stride, going);
		float lean = b.four ? g.lean() * 0.45f : g.lean(), pitch = b.four ? 0 : g.pitch(), drop = g.drop() * 16;
		if (b.four && w.drags()) drop += 2.5f;
		Quaternionf trunk = new Quaternionf().rotationZ(lean + jb[1]).rotateX(pitch - jb[0]);
		for (ModelPart p : new ModelPart[] {body, head, armL, armR, arms}) if (p != null) turn(p, trunk, f.hip, drop);
		if (head != null) {
			head.zRot += jh[1];
			head.xRot -= jh[0];
			if (w.neck > 0) {
				head.zRot += 0.5f + 0.1f * Mth.sin(wave);
				head.xRot += 0.25f;
			} else head.zRot -= lean * 0.5f;
		}
		for (int k = 0; k < 2; k++) {
			boolean left = k == 0;
			int out = left ? 1 : -1, dent = left ? w.dentL : w.dentR, leg = left ? w.legL : w.legR;
			boolean hangs = (left ? w.armL : w.armR) > 0 || dent > 0;
			ModelPart arm = left ? armL : armR, shin = left ? legL : legR, fore = left ? foreL : foreR;
			float[] ja = Flinch.of(b.id, left ? BodyMap.ARM_L : BodyMap.ARM_R, b.age), jl = Flinch.of(b.id, left ? BodyMap.LEG_L : BodyMap.LEG_R, b.age);
			if (arm != null) {
				if (hangs) {
					// It hangs straight down whatever the trunk does, lower at the shoulder, with a small late swing.
					float swing = Mth.sin(wave - 1.1f) * 0.07f * going;
					toward(arm, -swing - 0.06f, 0, lean * 0.2f - out * 0.05f, 0.92f);
					arm.y += 1.1f + 1.1f * dent;
					arm.x -= out * 0.6f * dent;
				}
				arm.zRot += ja[1];
				arm.xRot -= ja[0];
			}
			if (shin != null) {
				if (leg > 0) drag(shin, left, wave, going, leg == 2 && b.four);
				shin.zRot += jl[1];
				shin.xRot -= jl[0];
			}
			if (fore != null) {
				if (hangs) drag(fore, left, wave, going, false);
				fore.zRot += ja[1];
				fore.xRot -= ja[0];
			}
		}
		if (arms != null && (w.armL > 0 || w.armR > 0 || w.dentL + w.dentR > 0)) {
			// Folded arms: the hurt side lets go and sinks.
			arms.zRot += w.armL > 0 && w.armR > 0 ? 0 : w.armL > 0 || w.dentL > 0 ? 0.2f : -0.2f;
			arms.xRot *= 0.55f;
			arms.y += 1.4f;
		}
	}

	/**
	 * 🩹 WOUNDSALL: anything that is not a person. One bad leg of four drags; one that no longer carries is held up and the body
	 * hops along on the other three, dipping at the corner that is missing; with two gone it lies on its belly and pushes. A torn
	 * wing beats short, a useless one hangs and shivers; a shot tail trails.
	 */
	private static void beast(Frame f, EntityRenderState state, Body b) {
		Wounds w = b.w;
		float wave = 0, going = 0;
		if (state instanceof LivingEntityRenderState s) {
			wave = s.walkAnimationPos * 0.6662f;
			going = Math.min(1, s.walkAnimationSpeed * 1.6f);
		}
		float[] jb = Flinch.of(b.id, BodyMap.BODY, b.age), jh = Flinch.of(b.id, BodyMap.HEAD, b.age);
		ModelPart head = f.byName.get("head");
		float drop = 0, roll = jb[1], pitch = -jb[0];
		int[][] legs = {{w.foreL, w.foreR}, {w.legL, w.legR}};
		boolean lies = w.drags();
		if (b.four) {
			for (int end = 0; end < 2; end++) for (int k = 0; k < 2; k++) {
				int bad = legs[end][k];
				if (bad == 0) continue;
				// The corner sinks, most at the moment that leg should have carried it.
				float due = going * Math.max(0, Mth.sin(wave * 2 + (end == k ? 0 : Mth.PI))), deep = bad == 2 ? 1 : 0.5f;
				roll += (k == 0 ? 1 : -1) * deep * (0.05f + 0.05f * due);
				pitch += (end == 0 ? 1 : -1) * deep * (0.035f + 0.075f * due);
				drop += deep * (0.35f + 1.1f * due) * f.leg / 12;
			}
			if (w.lame() > 0 && !lies) drop -= Math.abs(Mth.sin(wave * 2)) * going * f.leg * 0.13f;
			if (lies) {
				drop = f.leg * 0.72f;
				roll = jb[1] + 0.05f * Mth.sin(wave * 2) * going + (w.foreL + w.legL > w.foreR + w.legR ? 0.09f : -0.09f);
				pitch = -jb[0];
			}
		}
		roll += (w.dentL - w.dentR) * 0.035f;
		if (Math.abs(roll) + Math.abs(pitch) + Math.abs(drop) > 1e-4f) {
			Quaternionf trunk = new Quaternionf().rotationZ(roll).rotateX(pitch);
			for (ModelPart p : f.trunk) turn(p, trunk, f.hip, drop);
		}
		if (head != null) {
			head.zRot += jh[1] + (w.neck > 0 ? 0.35f : 0);
			head.xRot -= jh[0] - (w.neck > 0 ? 0.2f : 0);
			// A sound front leg comes down: the head goes up off the bad one.
			if (b.four && !lies && w.foreL + w.foreR > 0) head.xRot -= 0.16f * going * Mth.sin(wave * 2);
			if (lies) head.xRot -= 0.12f;
		}
		for (int end = 0; end < 2; end++) for (int k = 0; k < 2; k++) {
			int out = k == 0 ? 1 : -1, bad = legs[end][k];
			float[] j = Flinch.of(b.id, (end == 0 ? BodyMap.ARM_L : BodyMap.LEG_L) + k, b.age);
			for (ModelPart leg : (end == 0 ? f.fore : f.hind)[k]) {
				if (lies) {
					// On its belly: the good ones push, the bad ones lie.
					float push = bad > 0 ? 0 : Mth.sin(wave * 2 + (k == 0 ? 0 : Mth.PI)) * Math.max(0.12f, going);
					toward(leg, (end == 0 ? -0.75f : 0.75f) + push * 0.45f, 0, -out * (bad == 2 ? 1.35f : 1.12f), 1);
					leg.y += drop * 0.92f;
				} else if (bad == 2) {
					float shake = 0.05f * Mth.sin(b.age * 0.8f);
					toward(leg, (end == 0 ? 0.85f : 0.62f) + shake + 0.18f * Mth.sin(wave * 2) * going, 0, -out * 0.1f, 0.94f);
					leg.y -= f.leg * 0.1f - drop * 0.5f;
				} else if (bad == 1) {
					leg.xRot *= 0.42f;
					leg.xRot += 0.14f;
					leg.zRot -= out * 0.07f;
					leg.yRot -= out * 0.22f;
				}
				leg.zRot += j[1];
				leg.xRot -= j[0];
			}
		}
		for (int k = 0; k < 2; k++) {
			int torn = k == 0 ? w.wingL : w.wingR, out = k == 0 ? 1 : -1;
			float[] j = Flinch.of(b.id, BodyMap.WING_L + k, b.age);
			for (ModelPart p : f.wing[k]) {
				PartPose rest = p.getInitialPose();
				if (torn == 1) {
					toward(p, rest.xRot(), rest.yRot(), rest.zRot(), 0.5f);
					p.zRot += out * 0.16f;
				} else if (torn == 2) toward(p, rest.xRot() + 0.1f, rest.yRot() * 0.6f - out * 0.15f, rest.zRot() + out * (0.72f + 0.05f * Mth.sin(b.age * 1.1f)), 0.96f);
				p.zRot += j[1];
				p.xRot -= j[0];
			}
		}
		if (w.tail > 0) for (ModelPart p : f.tail) {
			PartPose rest = p.getInitialPose();
			toward(p, rest.xRot() * 0.75f, 0.12f * Mth.sin(b.age * 0.2f), 0.16f, 0.85f);
		}
	}

	/**
	 * 🩸 BODIES: a body lying dead, its limbs gone slack: a person's arms flung out and its legs fallen apart, its head lolled to
	 * one side; four legs stuck out stiff from the side it lies on; wings spread on the ground. Each body a little its own way.
	 */
	private static void slack(Frame f, Body b) {
		float k = ((b.id * 0x9E3779B9) >>> 16 & 0xFF) / 255f, side = k < 0.5f ? 1 : -1;
		ModelPart head = f.byName.get("head");
		if (head != null) toward(head, 0.18f + 0.2f * k, side * (0.35f + 0.4f * k), side * 0.25f, 1);
		if (b.made.plan() == Creatures.Plan.PERSON) {
			ModelPart armL = f.byName.get("left_arm"), armR = f.byName.get("right_arm"), legL = f.byName.get("left_leg"), legR = f.byName.get("right_leg"), arms = f.byName.get("arms");
			if (armR != null) toward(armR, -0.25f - 0.5f * k, 0.1f, 0.9f + 0.6f * k, 1);
			if (armL != null) toward(armL, -0.15f - 0.6f * (1 - k), -0.1f, -0.8f - 0.7f * (1 - k), 1);
			if (arms != null) toward(arms, 0.2f, 0, side * 0.3f, 1);
			if (legR != null) toward(legR, 0.06f * side, 0.2f, 0.16f + 0.12f * k, 1);
			if (legL != null) toward(legL, -0.06f * side, -0.2f, -0.16f - 0.12f * (1 - k), 1);
			return;
		}
		for (int end = 0; end < 2; end++) for (int s = 0; s < 2; s++) {
			int out = s == 0 ? 1 : -1;
			for (ModelPart leg : (end == 0 ? f.fore : f.hind)[s]) toward(leg, (end == 0 ? -0.35f : 0.4f) + 0.15f * (k - 0.5f) * out, 0, -out * (0.12f + 0.1f * k), 1);
		}
		for (int s = 0; s < 2; s++) {
			int out = s == 0 ? 1 : -1;
			for (ModelPart p : f.wing[s]) {
				PartPose rest = p.getInitialPose();
				toward(p, rest.xRot(), rest.yRot(), rest.zRot() + out * 0.6f, 1);
			}
		}
		for (ModelPart p : f.tail) {
			PartPose rest = p.getInitialPose();
			toward(p, rest.xRot() * 0.4f, side * 0.3f, 0, 1);
		}
	}

	/** Stiff, a step behind, the foot turned out and scraping. */
	private static void drag(ModelPart leg, boolean left, float wave, float going, boolean gone) {
		float lift = Math.max(0, Mth.sin(wave + (left ? Mth.PI : 0)));
		toward(leg, gone ? 1.1f : 0.3f + 0.12f * lift * going, left ? -0.4f : 0.4f, left ? -0.07f : 0.07f, 0.74f);
		leg.y -= 0.3f;
	}

	/** On its front, pulling itself along with the arms that still work, its legs trailing and its head up. */
	private static void crawl(Body b, Wounds w, ModelPart head, ModelPart body, ModelPart armL, ModelPart armR, ModelPart legL, ModelPart legR, float wave, float going, float[] jb, float[] jh) {
		float sway = 0.09f * Mth.sin(wave) * (0.25f + going) + jb[1];
		Quaternionf trunk = new Quaternionf().rotationZ(sway).rotateX(-0.06f - jb[0]);
		for (ModelPart p : new ModelPart[] {body, head, armL, armR}) if (p != null) turn(p, trunk, 12, 0);
		if (head != null) {
			head.xRot = Math.min(head.xRot, 0) * 0.3f - 0.85f - jh[0];
			head.yRot *= 0.6f;
			head.zRot = -sway * 0.6f + jh[1] + (w.neck > 0 ? 0.5f : 0);
		}
		for (int k = 0; k < 2; k++) {
			boolean left = k == 0;
			int out = left ? -1 : 1;
			ModelPart arm = left ? armL : armR, leg = left ? legL : legR;
			float c = wave + (left ? 0 : Mth.PI) + b.age * 0.02f;
			if (arm != null) {
				// With both hurt they are still all it has to drag itself with: shorter, weaker pulls.
				boolean both = w.armL > 0 && w.armR > 0;
				if (both) toward(arm, 0.04f + 0.16f * Math.max(0, Mth.cos(c)) * going, 0, out * (2.15f + 0.3f * Mth.sin(c)), 1);
				else if ((left ? w.armL : w.armR) > 0) toward(arm, 0.1f, 0, out * 0.16f, 0.95f);
				else toward(arm, 0.04f + 0.3f * Math.max(0, Mth.cos(c)) * going, 0, out * (2.5f + 0.5f * Mth.sin(c)), 1);
			}
			if (leg != null) {
				boolean bad = (left ? w.legL : w.legR) > 0;
				toward(leg, bad ? 0.03f : 0.08f + 0.06f * Mth.sin(c), 0, out * (bad ? 0.14f : 0.06f + 0.06f * Mth.sin(c)), 1);
			}
		}
	}

	/** Bends this model for this state right after the game posed it; true when it has wounds (or a jerk) to show. */
	private static boolean pose(Model<?> model, Object state) {
		Body b = body(state);
		if (b == null) return false;
		bend(frame(model), (EntityRenderState) state, b);
		return true;
	}

	/** Before the layers are handed in: what it holds and wears goes with its bent arms. */
	public static void poseForLayers(LivingEntityRenderState state, EntityModel<?> model) {
		pose(model, state);
	}

	/** One limb of a body as it looks: its picture and its shape (for the pieces that fly off). */
	record Look(Identifier picture, WoundDraw.Shape shape) {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	static Look look(LivingEntity e, int limb) {
		if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof LivingEntityRenderer r)) return null;
		LivingEntityRenderState state = (LivingEntityRenderState) r.createRenderState(e, 1f);
		for (Node n : frame(r.getModel()).nodes) if (n.limb == limb) {
			WoundDraw.Shape s = shape(n, true);
			return s == null ? null : new Look(r.getTextureLocation(state), s);
		}
		return null;
	}

	/* ---------------- drawing it ---------------- */

	/** A part under another that only hangs on it (a hat, a sleeve, an ear) and is cut with it; a limb of its own is not. */
	static boolean hangs(String name) {
		if (limb(name) >= 0) return false;
		int l = Limbs.of(name, false);
		return l != BodyMap.WING_L && l != BodyMap.WING_R && l != BodyMap.TAIL && l != BodyMap.ARM_L && l != BodyMap.ARM_R && l != BodyMap.LEG_L && l != BodyMap.LEG_R && l != BodyMap.NECK;
	}

	private static final List<ModelPart> HUNG = new ArrayList<>();
	private static final List<Node> HIDDEN = new ArrayList<>();
	private static Body now;

	/** As a model is about to be drawn: bent, and its cut parts hidden. False when there is nothing to do. */
	public static boolean begin(Model<?> model, Object state) {
		if (!pose(model, state)) return false;
		now = body(state);
		HIDDEN.clear();
		if (now.w.none()) return true;
		for (Node n : frame(model).nodes) if (n.part.visible && changed(n, now.w) && shape(n, true) != null) {
			// Only its own boxes and what hangs on it: a head set on the trunk is still drawn.
			n.part.skipDraw = true;
			HIDDEN.add(n);
			((ModelPartAccessor) (Object) n.part).lanternring$children().forEach((name, c) -> {
				if (c.visible && hangs(name)) {
					c.visible = false;
					HUNG.add(c);
				}
			});
		}
		return true;
	}

	/** After it: the hidden parts as they are now, with the same picture. */
	public static void skin(PoseStack stack, VertexConsumer vc, int light, int overlay, int tint) {
		for (ModelPart p : HUNG) p.visible = true;
		HUNG.clear();
		for (Node n : HIDDEN) {
			WoundDraw.Shape s = shape(n, true);
			if (s == null) continue;
			stack.pushPose();
			for (ModelPart p : n.path) p.translateAndRotate(stack);
			WoundDraw.skin(s, n.limb, now.w, null, stack.last(), vc, light, overlay, tint);
			stack.popPose();
		}
	}

	public static void end() {
		for (ModelPart p : HUNG) p.visible = true;
		HUNG.clear();
		for (Node n : HIDDEN) n.part.skipDraw = false;
		HIDDEN.clear();
		now = null;
	}

	/* ---------------- holes ---------------- */

	/** Where a hole sits: the part of the model its round met, and the line in that part's own space. */
	private record Met(int node, Vector3f o, Vector3f d, float off) {
	}

	private static final Map<Long, Met> MET = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Met> e) {
			return size() > 2000;
		}
	};

	/** Another world: its holes have other numbers. */
	static void clear() {
		MET.clear();
	}

	private static Met meet(Frame f, Wounds w, Wounds.Hole h, Matrix4f toModel) {
		Vector3f a = toModel.transformPosition(new Vector3f(h.x(), h.y(), h.z())), d = toModel.transformDirection(new Vector3f(h.dx(), h.dy(), h.dz())).normalize();
		Met best = null;
		float near = Float.MAX_VALUE;
		// On the line; failing that (a leg that has swung on since) the part that was nearest to it.
		for (int pass = 0; pass < 2 && best == null; pass++) for (int i = 0; i < f.nodes.size(); i++) {
			Node n = f.nodes.get(i);
			if (!n.part.visible) continue;
			WoundDraw.Shape s = shape(n, false);
			if (s == null) continue;
			Matrix4f back = n.place().invert();
			Vector3f o = back.transformPosition(new Vector3f(a)), v = back.transformDirection(new Vector3f(d)).normalize();
			float far = 0;
			if (pass == 1) {
				float[] b = s.skin.box();
				Vector3f to = new Vector3f((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2).sub(o);
				far = to.length() + new Vector3f(to).cross(v).length() * 3;
				v = to.normalize();
			}
			Cut.Spot spot = Cut.meet(s.skin, o, v);
			if (spot == null || pass == 0 && spot.t() >= near || pass == 1 && far >= near) continue;
			near = pass == 0 ? spot.t() : far;
			best = new Met(i, o, v, pass * 10 + Math.abs(spot.t()));
		}
		return best == null ? new Met(-1, a, d, 99) : best;
	}

	/** The same for a model that is not a LivingEntityRenderer's (a dragon): its stack as the model was handed in. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void over(PoseStack stack, SubmitNodeCollector collector, int light, EntityRenderState state, Model<?> model) {
		Body b = body(state);
		if (b == null || b.w.none()) return;
		draw(stack, collector, light, state, (Model) model, b, state instanceof net.minecraft.client.renderer.entity.state.EnderDragonRenderState d ? 180 + d.getHistoricalPos(7).yRot() : b.yaw, false, false);
	}

	/** The raw places and the holes, over everything a LivingEntityRenderer draws. */
	public static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		public Layer(RenderLayerParent<S, M> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack stack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
			Body b = body(state);
			if (b == null || b.w.none() || state.isInvisible) return;
			boolean wool = state instanceof SheepRenderState sheep && !sheep.isSheared, hair = state instanceof AvatarRenderState a && a.showHat;
			draw(stack, collector, light, state, getParentModel(), b, state.bodyRot, wool, hair);
		}
	}

	private static <S extends EntityRenderState> void draw(PoseStack stack, SubmitNodeCollector collector, int light, S state, Model<? super S> model, Body b, float yaw, boolean wool, boolean hair) {
		Wounds w = b.w;
		Matrix4f feet = ((FabricRenderState) state).getData(FEET);
		Matrix4f toModel = feet == null ? null : new Matrix4f(stack.last().pose()).invert().mul(feet).rotateY((180 - yaw) * Mth.DEG_TO_RAD);
		collector.submitCustomGeometry(stack, RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			WoundDraw.made = b.made;
			WoundDraw.unit = toModel == null ? 1 : toModel.getScale(new Vector3f()).x;
			model.setupAnim(state);
			Frame f = frame(model);
			bend(f, state, b);
			for (Node n : f.nodes) if (n.part.visible && changed(n, w)) {
				WoundDraw.Shape s = shape(n, true);
				// 🎭 DOOMGAME: a cut by Doom's beam is singed black (DoomTumble keeps which bodies).
				if (s != null) WoundDraw.raw(s, n.limb, w, n.place(), pose, vc, light, com.sparky.lanternring.client.doom.DoomTumble.singeTint(b.id()));
			}
			if (toModel == null) {
				WoundDraw.made = null;
				return;
			}
			for (Wounds.Hole h : w.holes) {
				if (h.node() >= 0) continue;
				Met m = MET.get((long) b.id << 32 | h.id());
				if (m == null) {
					// Found on the body as the round met it: without this hit's jerk and lean, its arms up or down, whichever fits.
					model.setupAnim(state);
					m = b.down ? null : meet(f, w, h, toModel);
					model.setupAnim(state);
					bend(f, state, new Body(w, -1, b.age, b.four, b.down, b.yaw, b.made, b.dead));
					Met bent = meet(f, w, h, toModel);
					if (m == null || bent.off < m.off) m = bent;
					MET.put((long) b.id << 32 | h.id(), m);
					model.setupAnim(state);
					bend(f, state, b);
				}
				if (m.node < 0 || m.node >= f.nodes.size()) continue;
				Node n = f.nodes.get(m.node);
				WoundDraw.Shape s = shape(n, false);
				if (s == null) continue;
				// Over a sheep's wool, over a player's hair.
				float lift = wool ? n.limb == BodyMap.BODY ? 1.76f / 16 : 0.62f / 16 : hair && n.limb == BodyMap.HEAD ? 0.5f / 16 : 0;
				WoundDraw.hole(s, n.limb == FOLDED ? -1 : n.limb, w, h, m.o, m.d, lift, n.place(), pose, vc, light);
			}
			WoundDraw.unit = 1;
			WoundDraw.made = null;
		});
	}
}
