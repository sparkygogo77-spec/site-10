package com.sparky.lanternring.boss;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * ⚔ BOSSCOOP: what one boss brings to the kit: its phases (with the ward that stands at a phase's start and what breaks
 * it), its moves (each with a wind-up tell: a pose, a sound and a light, 0.5 to 1.5 s), the set change each phase makes,
 * its arena's look and the shared reward. {@link BossFight} runs the rest the same way for every boss.
 */
public abstract class BossPlan {
	/** What breaks a ward: nothing (no ward), two seals held at once, or players at full ring near the boss together. */
	public enum Lock {NONE, SEALS, RINGS}

	/** One phase: it ends when the boss's life falls to {@code until} of its most and its ward (if any) is broken. */
	public record Phase(String key, double until, Lock lock) {
	}

	/** How a move strikes once its tell is over. */
	@FunctionalInterface
	public interface Strike {
		void hit(BossFight fight, ServerLevel level);
	}

	/**
	 * One move: from which phase on it is used, its wind-up in ticks (10..30), the tell's pose (a number the plan reads),
	 * sound, pitch and light colour, and the strike. {@code grabs} marks the grab (only one player can be held at once).
	 */
	public record Move(String id, int fromPhase, int windup, int pose, SoundEvent sound, float pitch, int rgb, boolean grabs, Strike strike) {
		public Move {
			windup = Math.max(10, Math.min(30, windup));
		}
	}

	public abstract String id();

	public abstract boolean applies(LivingEntity e);

	public abstract List<Phase> phases();

	public abstract List<Move> moves();

	/** The settings key prefix ("cthulhu", "warden", "dragon"). */
	public abstract String key();

	public double health() {
		return BossSettings.get(key() + ".health");
	}

	public double radius() {
		return BossSettings.get(key() + ".radius");
	}

	/** Pillars of the arena for this phase (body, cap: the cap is a light). */
	public abstract BlockState pillar(int phase);

	public abstract BlockState cap(int phase);

	/** The colour of its arena's curtain and its light. */
	public abstract int colour();

	/** Puts the boss in (on) or out of (off) a tell's pose. */
	public abstract void pose(BossFight fight, Move move, boolean on);

	/** The set change as a phase starts (and when its ward breaks: {@code wardBroken}). */
	public abstract void phase(BossFight fight, ServerLevel level, int phase, boolean wardBroken);

	/** Where a grabbed player is held. */
	public abstract Vec3 grabPoint(BossFight fight);

	/** Everything each fighter gets when it is beaten. */
	public abstract List<ItemStack> reward();

	/** Whether a player near it starts the fight (the Rage Warden lets red ring bearers be). */
	public boolean engages(LivingEntity boss, Player p) {
		return true;
	}

	/** Whether the kit should also weaken the aggro holder's own blows (Cthulhu's gaze already does). */
	public boolean weakensHolder() {
		return true;
	}

	/** Called when aggro moves to a new player. */
	public void aggro(BossFight fight, Player holder) {
	}

	/** Each tick of a running fight, after the kit's own work. */
	public void tick(BossFight fight, ServerLevel level) {
	}

	/** At the end, won or lost. */
	public void end(BossFight fight, ServerLevel level, boolean won) {
	}
}
