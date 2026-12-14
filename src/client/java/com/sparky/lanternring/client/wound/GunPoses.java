package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** 🩸 BULLETWOUND: a player with a gun, seen from outside: it is held up and points where he looks; aiming, or with a rifle, both hands are on it; it jumps as it fires and dips to reload. */
public final class GunPoses {
	private record Hold(boolean rifle, boolean aims, float kick, float reload, boolean right) {
	}

	private static final RenderStateDataKey<Hold> KEY = RenderStateDataKey.create(() -> "lanternring gun in hand");

	private GunPoses() {
	}

	public static void extract(LivingEntity e, LivingEntityRenderState state) {
		if (!(e instanceof Avatar p)) return;
		FabricRenderState s = (FabricRenderState) state;
		ItemStack stack = p.getMainHandItem();
		GunSpec gun = com.sparky.lanternring.client.gunbench.GunClient.spec(stack);
		if (gun == null) {
			if (s.getData(KEY) != null) s.setData(KEY, null);
			return;
		}
		GunModels.Places g = GunModels.of(gun);
		GunAnim a = GunModels.anim(stack);
		float f = GunModels.through(g.model(), a), kick = 0, reload = 0;
		if (f >= 0 && (a.clip() == GunAnim.FIRE || a.clip() == GunAnim.FIRE_LAST)) {
			// The same spring as in your own hand, seen from outside: up, past level, still.
			float t = f * g.model().seconds(GunAnim.CLIPS[a.clip()]);
			kick = (float) (gun.kick_deg * 2.4 * Mth.DEG_TO_RAD) * com.sparky.lanternring.client.gunbench.KickSprings.curve(gun, t);
		} else if (f >= 0 && a.clip() >= GunAnim.RELOAD) reload = Mth.clamp(Math.min(f, 1 - f) * 7, 0, 1);
		s.setData(KEY, new Hold(g.rifle(), p.isUsingItem(), kick, reload, p.getMainArm() == HumanoidArm.RIGHT));
	}

	public static void pose(PlayerModel m, AvatarRenderState state) {
		Hold h = ((FabricRenderState) state).getData(KEY);
		if (h == null || state.swimAmount > 0.1f) return;
		ModelPart arm = h.right ? m.rightArm : m.leftArm, other = h.right ? m.leftArm : m.rightArm;
		arm.xRot = (h.aims || h.rifle ? -Mth.HALF_PI : -1.38f) + m.head.xRot - h.kick + 0.35f * h.reload;
		arm.yRot = m.head.yRot;
		arm.zRot = 0;
		// Aiming, the head goes down to the sights.
		if (h.aims) m.head.zRot = (h.right ? 1 : -1) * 0.14f;
		if (!h.aims && !h.rifle && h.reload == 0) return;
		// The other hand comes across to the gun.
		other.xRot = -1.5f + m.head.xRot - h.kick * 0.8f + 0.5f * h.reload;
		other.yRot = m.head.yRot + (h.right ? 1 : -1) * (h.rifle ? 0.62f : 0.72f);
		other.zRot = 0;
	}
}
