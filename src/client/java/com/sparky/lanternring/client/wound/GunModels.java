package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 🩸 BULLETWOUND: J's guns as models: which clip one is playing now, and where its grip, sights, muzzle and front grip are, read off the model itself (metres, barrel along +x). */
public final class GunModels {
	/** A gun's places: {@code grip} is the middle of where the hand goes, {@code fore} under the barrel where the other one does, {@code sights} how high its top is. */
	public record Places(TexModel model, Vector3f grip, Vector3f fore, float sights, float muzzle, float bore, float back, boolean rifle) {
	}

	private static final Map<String, Places> PLACES = new HashMap<>();

	/** The case in the model stays in the gun: the one that flies is a piece of its own (ShotFx). */
	public static final Rig.Mod CASE_FLIES = (node, name, trs) -> {
		if (name.equals("g_casing")) trs[7] = trs[8] = trs[9] = 0;
	};

	private GunModels() {
	}

	public static Places of(GunSpec s) {
		return PLACES.computeIfAbsent(s.model, GunModels::measure);
	}

	static boolean rifle(GunSpec s) {
		return of(s).rifle;
	}

	private static Places measure(String id) {
		TexModel m = TexModel.get(id);
		Rig rig = m.rig;
		Matrix4f[] world = rig.frames();
		rig.pose(Rig.Play.of("g_idle", 0, true), null, world);
		Vector3f trigger = new Vector3f(0.07f, 0.08f, 0), muzzle = new Vector3f(0.2f, 0.11f, 0), v = new Vector3f();
		for (int i = 0; i < rig.n; i++) {
			if (rig.names[i].equals("g_trigger")) world[i].getTranslation(trigger);
			if (rig.names[i].equals("g_flash")) world[i].getTranslation(muzzle);
		}
		float foreX = Math.min(0.36f, muzzle.x * 0.55f), under = 9, top = -9, back = 9;
		for (int i = 0; i < rig.n; i++) {
			if (rig.meshOf[i] < 0 || rig.names[i].startsWith("flash") || rig.names[i].startsWith("casing")) continue;
			float[] p = rig.mesh[rig.meshOf[i]].pos();
			for (int k = 0; k < p.length; k += 3) {
				world[i].transformPosition(v.set(p[k], p[k + 1], p[k + 2]));
				top = Math.max(top, v.y);
				back = Math.min(back, v.x);
				if (!rig.names[i].startsWith("mag") && !rig.names[i].startsWith("own_") && Math.abs(v.x - foreX) < 0.09f) under = Math.min(under, v.y);
			}
		}
		Vector3f grip = new Vector3f(trigger.x - 0.045f, trigger.y - 0.03f, 0), fore = new Vector3f(foreX, under > 8 ? muzzle.y - 0.03f : under, 0);
		return new Places(m, grip, fore, top, muzzle.x, muzzle.y, back, muzzle.x > 0.4f);
	}

	/** Game time now, with the part of a tick. */
	private static float now() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0 : mc.level.getGameTime() % 1_000_000 + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
	}

	public static GunAnim anim(ItemStack stack) {
		return stack.getOrDefault(ModComponents.GUN_ANIM, GunAnim.NONE);
	}

	public static int rounds(ItemStack stack) {
		return stack.getOrDefault(ModComponents.ROUNDS, 1);
	}

	/** How far through its clip it is (0 to 1), or -1 when none is playing. Reloads and the look-over are stretched to their ticks. */
	public static float through(TexModel m, GunAnim a) {
		if (a.clip() <= GunAnim.IDLE || a.clip() >= GunAnim.CLIPS.length || a.clip() == GunAnim.EMPTY) return -1;
		float t = now() - a.start() % 1_000_000, len = m.seconds(GunAnim.CLIPS[a.clip()]);
		if (t < -2 || len <= 0) return -1;
		float f = Math.max(0, t) / (a.clip() >= GunAnim.RELOAD ? Math.max(1, a.ticks()) : len * 20);
		return f >= 1 ? -1 : f;
	}

	/** What the model plays now: its clip; after it the slide stays back on an empty magazine, else it rests. */
	public static Rig.Play play(TexModel m, GunAnim a, int rounds) {
		float f = through(m, a);
		if (f >= 0) return Rig.Play.of(GunAnim.CLIPS[a.clip()], f * m.seconds(GunAnim.CLIPS[a.clip()]), false);
		return rounds <= 0 ? Rig.Play.of("g_empty", 0, true) : Rig.Play.of("g_idle", now() / 20, true);
	}
}
