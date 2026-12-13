package com.sparky.lanternring.client.gunbench;

import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** 🔧 GUNBENCH: parts on their way on the bench's screen: the old one comes off, then the new one goes on and clicks home. */
final class BenchMoves implements GunDraw.Moves {
	private static final float OFF = 0.35f, ON = 0.7f;

	private record Move(GunParts.Part leaving, boolean own, boolean comes, long began) {
		float gone() {
			return leaving == null ? 0 : OFF;
		}
	}

	private final Map<String, Move> moves = new HashMap<>();

	/** Starts the way from one build to the next. */
	void change(GunSpec s, GunBuild from, GunBuild to) {
		boolean comes = false, goes = false;
		for (String slot : GunParts.SLOTS) {
			if (from.parts().getOrDefault(slot, "").equals(to.parts().getOrDefault(slot, ""))) continue;
			GunParts.Part was = GunParts.in(s, from, slot), now = GunParts.in(s, to, slot);
			moves.put(slot, new Move(was, GunParts.asCame(from, slot), now != null, System.nanoTime()));
			comes |= now != null;
			goes |= was != null;
		}
		if (goes) sound(1.5f, 0.35f);
	}

	private static void sound(float pitch, float loud) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.IRON_TRAPDOOR_CLOSE, pitch, loud));
	}

	private static float since(Move m) {
		return (System.nanoTime() - m.began) / 1e9f;
	}

	/** Once a tick: what is home clicks. */
	void tick() {
		moves.values().removeIf(m -> {
			if (since(m) < m.gone() + (m.comes ? ON : 0)) return false;
			if (m.comes) sound(1.9f, 0.6f);
			return true;
		});
	}

	boolean moving() {
		return !moves.isEmpty();
	}

	@Override
	public float on(String slot) {
		Move m = moves.get(slot);
		return m == null ? 1 : Mth.clamp((since(m) - m.gone()) / ON, 0, 1);
	}

	@Override
	public GunParts.Part leaving(String slot) {
		Move m = moves.get(slot);
		return m == null || since(m) >= m.gone() ? null : m.leaving;
	}

	@Override
	public boolean leavingOwn(String slot) {
		Move m = moves.get(slot);
		return m != null && m.own;
	}

	@Override
	public float off(String slot) {
		Move m = moves.get(slot);
		return m == null ? 0 : Mth.clamp(1 - since(m) / OFF, 0, 1);
	}
}
