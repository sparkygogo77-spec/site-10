package com.sparky.lanternring.melee;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;

/**
 * 🗡 SWORDARMS: what a player's arms are doing with a blade, held by the server and sent to everyone who sees them, so every
 * client draws the same move at the same time (first person for the player, the pose for everyone else).
 * <ul>
 * <li>{@code next}: the sword pattern the next swing makes ({@link com.sparky.lanternring.body.SwordCatch.Swing} order).</li>
 * <li>{@code move}, {@code moveAt}, {@code moveTicks}: the last short move (a swing that landed, the quick knife, a parry, a
 * stagger) and when it started (game time), for how long.</li>
 * <li>{@code hold}, {@code holdAt}: what is held on (a guard up, kneeling to skin) and since when.</li>
 * </ul>
 * Not saved: a player loaded again stands with arms at rest.
 */
public record MeleeState(int next, int move, long moveAt, int moveTicks, int hold, long holdAt) {
	/** Moves: a landed swing is 1 + its pattern (1 right to left, 2 left to right, 3 overhead). */
	public static final int NONE = 0, SWING_RL = 1, SWING_LR = 2, OVERHEAD = 3, KNIFE = 4, KNIFE_BACK = 5, PARRY = 6, STAGGER = 7, BLOCKED = 8;
	/** Holds. */
	public static final int FREE = 0, GUARD = 1, KNEEL = 2;
	public static final MeleeState REST = new MeleeState(0, NONE, -1000, 0, FREE, -1000);

	public static final StreamCodec<io.netty.buffer.ByteBuf, MeleeState> STREAM = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, MeleeState::next,
			ByteBufCodecs.VAR_INT, MeleeState::move,
			ByteBufCodecs.VAR_LONG, MeleeState::moveAt,
			ByteBufCodecs.VAR_INT, MeleeState::moveTicks,
			ByteBufCodecs.VAR_INT, MeleeState::hold,
			ByteBufCodecs.VAR_LONG, MeleeState::holdAt,
			MeleeState::new);

	public static final AttachmentType<MeleeState> TYPE = AttachmentRegistry.create(LanternRing.id("melee"), b -> b
			.syncWith(STREAM.cast(), AttachmentSyncPredicate.all()));

	public static void init() {
	}

	public static MeleeState of(Entity e) {
		MeleeState s = e.getAttached(TYPE);
		return s == null ? REST : s;
	}

	public MeleeState withMove(int kind, long at, int ticks) {
		return new MeleeState(next, kind, at, ticks, hold, holdAt);
	}

	public MeleeState withNext(int n) {
		return new MeleeState(n, move, moveAt, moveTicks, hold, holdAt);
	}

	public MeleeState withHold(int h, long at) {
		return new MeleeState(next, move, moveAt, moveTicks, h, at);
	}

	/** How far through its move it is at game time {@code t} (0 to 1), or -1 when it is over. */
	public float through(float t) {
		if (move == NONE || moveTicks <= 0) return -1;
		float k = (t - moveAt) / moveTicks;
		return k < 0 || k > 1 ? -1 : k;
	}

	/** The pattern a swing makes (0 right to left, 1 left to right, 2 overhead): a landed one still playing, else the next. */
	public int pattern(float t) {
		return move >= SWING_RL && move <= OVERHEAD && t - moveAt <= moveTicks + 2 ? move - 1 : Math.floorMod(next, 3);
	}
}
