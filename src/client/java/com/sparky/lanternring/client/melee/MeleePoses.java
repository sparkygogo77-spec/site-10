package com.sparky.lanternring.client.melee;

import com.sparky.lanternring.melee.Melee;
import com.sparky.lanternring.melee.MeleeState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 🗡 SWORDARMS, third person (how everyone else sees you), all from the synced {@link MeleeState} and the game's own swing:
 * each sword pattern's swing with the body turning into it; the guard held across the body, the parry snapping out, the
 * reel back off a parry; the quick knife stabbed out of the other hand (the knife drawn in it) with the gun lowered; and
 * kneeling beside a body to skin it, the knife arm working in strokes, the knees bent (the leg halves TakePoses adds).
 */
public final class MeleePoses {
	private record Arms(MeleeState s, float t, float swing, boolean sword, boolean gun, boolean right) {
	}

	private static final RenderStateDataKey<Arms> KEY = RenderStateDataKey.create(() -> "lanternring melee arms");
	private static final String THIGH = "lanternring_thigh", SHIN = "lanternring_shin";

	private MeleePoses() {
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	public static void extract(Avatar p, AvatarRenderState state, float partial) {
		FabricRenderState fs = (FabricRenderState) state;
		ItemStack main = p.getMainHandItem();
		MeleeState s = MeleeState.of(p);
		boolean sword = main.is(ItemTags.SWORDS), gun = com.sparky.lanternring.zombies.Guns.of(main) != null;
		if (!sword && !gun && s.hold() != MeleeState.KNEEL) {
			if (fs.getData(KEY) != null) fs.setData(KEY, null);
			return;
		}
		float t = p.level().getGameTime() + partial;
		boolean right = p.getMainArm() == HumanoidArm.RIGHT;
		fs.setData(KEY, new Arms(s, t, SwingArcs.swing(p, partial), sword, gun, right));
		// The quick knife is drawn in the free hand while it stabs.
		if (gun && knifing(s, t) >= 0) {
			var hand = right ? state.leftHandItemState : state.rightHandItemState;
			Minecraft.getInstance().getItemModelResolver().updateForLiving(hand, Melee.knifeStack(), right ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, p);
		}
	}

	private static float knifing(MeleeState s, float t) {
		return s.move() == MeleeState.KNIFE || s.move() == MeleeState.KNIFE_BACK ? (SwingArcs.pinKnife >= 0 ? SwingArcs.pinKnife : s.through(t)) : -1;
	}

	public static void pose(PlayerModel m, AvatarRenderState state) {
		Arms a = ((FabricRenderState) state).getData(KEY);
		if (a == null || state.swimAmount > 0.1f || state.isFallFlying) return;
		ModelPart arm = a.right ? m.rightArm : m.leftArm, other = a.right ? m.leftArm : m.rightArm;
		float f = a.right ? 1 : -1;
		MeleeState s = a.s;
		if (s.hold() == MeleeState.KNEEL) {
			kneel(m, a, f, arm, other);
			return;
		}
		if (a.gun) {
			float k = knifing(s, a.t);
			if (k < 0) return;
			// The gun lowered, the other arm stabbing straight out and back.
			float dip = smooth(k / 0.2f) * smooth((1 - k) / 0.3f), stab = k < 0.3f ? smooth(k / 0.3f) * 0.4f : k < 0.5f ? 0.4f + 0.6f * smooth((k - 0.3f) / 0.2f) : 1 - smooth((k - 0.5f) / 0.4f);
			arm.xRot = Mth.lerp(dip, arm.xRot, -0.45f);
			other.xRot = Mth.lerp(stab, other.xRot, -1.62f + m.head.xRot * 0.6f);
			other.yRot = Mth.lerp(stab, other.yRot, f * 0.2f);
			other.zRot = Mth.lerp(stab, other.zRot, 0);
			m.body.yRot = Mth.lerp(stab, m.body.yRot, -f * 0.25f);
			bodyTurn(m, m.body.yRot);
			return;
		}
		// A sword swing, the pattern's move in place of the game's jab.
		if (a.swing > 0) {
			float w = SwingArcs.weight(a.swing);
			float[] q = SwingArcs.third(s.pattern(a.t), a.swing);
			m.body.yRot = Mth.lerp(w, m.body.yRot, f * q[3]);
			m.body.xRot = Mth.lerp(w, m.body.xRot, q[4]);
			bodyTurn(m, m.body.yRot);
			arm.xRot = Mth.lerp(w, arm.xRot, q[0] + m.head.xRot * 0.3f);
			arm.yRot = Mth.lerp(w, arm.yRot, f * q[1] + m.body.yRot);
			arm.zRot = Mth.lerp(w, arm.zRot, f * q[2]);
			// The other hand goes the other way, for balance.
			other.xRot = Mth.lerp(w, other.xRot, -0.35f);
			other.zRot = Mth.lerp(w, other.zRot, -f * (0.25f + 0.2f * Math.abs(q[3])));
		}
		float through = s.through(a.t);
		if (s.hold() == MeleeState.GUARD) {
			// Up across the body, blade over the other shoulder; the other hand flat on the back of the blade.
			float g = smooth((a.t - s.holdAt()) / 3);
			if (s.move() == MeleeState.PARRY && through >= 0) g = 1;
			arm.xRot = Mth.lerp(g, arm.xRot, -1.25f + m.head.xRot * 0.4f);
			arm.yRot = Mth.lerp(g, arm.yRot, -f * 0.75f);
			arm.zRot = Mth.lerp(g, arm.zRot, f * 0.1f);
			other.xRot = Mth.lerp(g, other.xRot, -1.1f + m.head.xRot * 0.4f);
			other.yRot = Mth.lerp(g, other.yRot, f * 0.55f);
		}
		if (through < 0) return;
		switch (s.move()) {
			case MeleeState.PARRY -> {
				float k = (float) Math.sin(through * Math.PI);
				arm.yRot += f * 0.6f * k;
				arm.xRot -= 0.3f * k;
				m.body.yRot += f * 0.2f * k;
				bodyTurn(m, m.body.yRot);
			}
			case MeleeState.BLOCKED -> arm.xRot += 0.15f * (1 - through) * (float) Math.sin(through * 30);
			case MeleeState.STAGGER -> {
				// Thrown back off the parry: leaning back, arms flung wide, head snapped back.
				float k = smooth(through / 0.15f) * (1 - smooth((through - 0.45f) / 0.55f));
				m.body.xRot -= 0.3f * k;
				m.head.xRot -= 0.35f * k;
				arm.xRot = Mth.lerp(k, arm.xRot, -0.5f);
				arm.zRot = Mth.lerp(k, arm.zRot, f * 0.9f);
				other.xRot = Mth.lerp(k, other.xRot, -0.7f);
				other.zRot = Mth.lerp(k, other.zRot, -f * 0.8f);
			}
			default -> {
			}
		}
	}

	/** As the game does it: the shoulders go round with the body's turn. */
	private static void bodyTurn(PlayerModel m, float yRot) {
		m.rightArm.z = Mth.sin(yRot) * 5;
		m.rightArm.x = -Mth.cos(yRot) * 5;
		m.leftArm.z = -Mth.sin(yRot) * 5;
		m.leftArm.x = Mth.cos(yRot) * 5;
	}

	/** Down on one knee beside the body: the far knee on the ground, the near foot planted ahead, the knife arm working. */
	private static void kneel(PlayerModel m, Arms a, float f, ModelPart arm, ModelPart other) {
		MeleeState s = a.s;
		float since = a.t - s.holdAt(), in = smooth(since / 6), stroke = (float) Math.sin(since / Melee.STROKE * Mth.TWO_PI);
		float drop = 6 * in, lean = 0.42f * in;
		ModelPart down = a.right ? m.rightLeg : m.leftLeg, up = a.right ? m.leftLeg : m.rightLeg;
		for (ModelPart part : new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) part.y += drop;
		m.body.xRot = lean;
		// The head and shoulders go forward with the lean.
		m.head.z -= 12 * Mth.sin(lean) * 0.85f;
		m.head.y += 12 * (1 - Mth.cos(lean)) * 0.85f;
		m.head.xRot = Math.max(m.head.xRot, 0.5f * in);
		for (ModelPart sh : new ModelPart[] {m.rightArm, m.leftArm}) {
			sh.z -= 10 * Mth.sin(lean);
			sh.y += 10 * (1 - Mth.cos(lean));
		}
		down.xRot = 0;
		down.yRot = 0;
		down.zRot = 0;
		up.xRot = -Mth.HALF_PI * 0.92f * in;
		up.yRot = 0;
		up.zRot = -f * 0.1f * in;
		knees(m, a.right, Mth.HALF_PI * in, Mth.HALF_PI * 0.92f * in);
		// The knife arm down at the body, drawing the blade along it; the other hand holding the hide back.
		arm.xRot = -0.95f * in + 0.35f * stroke * in;
		arm.yRot = -f * (0.15f + 0.12f * stroke) * in;
		arm.zRot = 0;
		other.xRot = -0.85f * in;
		other.yRot = f * 0.35f * in;
		other.zRot = 0;
	}

	/** Bends the knees: the leg halves TakePoses adds to the skin model, shown in place of the whole legs. */
	private static void knees(PlayerModel m, boolean right, float downShin, float upShin) {
		ModelPart downLeg = right ? m.rightLeg : m.leftLeg, upLeg = right ? m.leftLeg : m.rightLeg;
		ModelPart downPants = right ? m.rightPants : m.leftPants, upPants = right ? m.leftPants : m.rightPants;
		if (!downLeg.hasChild(THIGH)) return;
		bend(downLeg, downShin);
		bend(upLeg, upShin);
		bend(downPants, downShin);
		bend(upPants, upShin);
	}

	private static void bend(ModelPart leg, float shin) {
		if (!leg.hasChild(THIGH)) return;
		leg.skipDraw = true;
		leg.getChild(THIGH).visible = true;
		ModelPart k = leg.getChild(SHIN);
		k.visible = true;
		k.xRot = shin;
		k.yRot = 0;
		k.zRot = 0;
	}
}
