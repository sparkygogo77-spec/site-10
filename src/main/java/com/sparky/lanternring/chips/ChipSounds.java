package com.sparky.lanternring.chips;

import com.sparky.lanternring.wound.BlockKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL item 5: the sounds of blocks coming apart, per material, from the block's own sounds (so another mod's
 * blocks sound like themselves) with a layer by what it is made of: a crumble when bits break off or a chunk breaks up,
 * a crack and rumble when a piece lets go and falls, a thud when it lands (deeper for more, from higher), a knock for each
 * bounce of a thrown chunk. Played by the server, heard by every player near.
 */
public final class ChipSounds {
	private ChipSounds() {
	}

	private static void play(ServerLevel level, Vec3 at, SoundEvent s, float vol, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.BLOCKS, vol, pitch);
	}

	private static float jitter(ServerLevel level) {
		return 0.92f + level.getRandom().nextFloat() * 0.16f;
	}

	/** Bits breaking off, or a chunk breaking up: {@code sixteenths} of it. */
	public static void crumble(ServerLevel level, Vec3 at, BlockState real, int sixteenths) {
		SoundType t = real.getSoundType();
		float big = (float) Math.min(1, Math.cbrt(sixteenths) / 8);
		float r = jitter(level);
		play(level, at, t.getBreakSound(), 0.25f + 0.45f * big, (1.7f - 0.5f * big) * r);
		switch (BlockKind.of(real)) {
			case STONE -> play(level, at, SoundEvents.GRAVEL_BREAK, 0.3f + 0.4f * big, 1.45f * r);
			case WOOD -> play(level, at, SoundEvents.SCAFFOLDING_BREAK, 0.25f + 0.3f * big, 1.3f * r);
			case DIRT, SAND -> play(level, at, SoundEvents.ROOTED_DIRT_BREAK, 0.3f + 0.3f * big, 1.2f * r);
			case ICE -> play(level, at, SoundEvents.GLASS_BREAK, 0.15f + 0.2f * big, 1.8f * r);
			case METAL -> play(level, at, SoundEvents.CHAIN_BREAK, 0.25f + 0.3f * big, 1.4f * r);
			default -> {
			}
		}
	}

	/** A group of {@code pieces} lets go and starts to fall. */
	public static void fall(ServerLevel level, Vec3 at, BlockState real, int pieces) {
		SoundType t = real.getSoundType();
		float big = (float) Math.min(1, Math.sqrt(pieces) / 5);
		float r = jitter(level);
		play(level, at, t.getBreakSound(), 0.6f + 0.6f * big, (0.75f - 0.2f * big) * r);
		switch (BlockKind.of(real)) {
			case STONE -> {
				play(level, at, SoundEvents.DRIPSTONE_BLOCK_BREAK, 0.6f + 0.5f * big, 0.6f * r);
				play(level, at, SoundEvents.GRAVEL_FALL, 0.7f + 0.5f * big, 0.55f * r);
			}
			case WOOD -> play(level, at, SoundEvents.WOOD_BREAK, 0.7f + 0.5f * big, 0.5f * r);
			case DIRT, SAND -> play(level, at, SoundEvents.GRAVEL_FALL, 0.6f + 0.5f * big, 0.7f * r);
			case ICE -> play(level, at, SoundEvents.GLASS_BREAK, 0.4f + 0.4f * big, 0.6f * r);
			case METAL -> play(level, at, SoundEvents.ANVIL_PLACE, 0.25f + 0.3f * big, 0.6f * r);
			default -> play(level, at, t.getFallSound(), 0.6f, 0.8f * r);
		}
	}

	/** A falling piece lands: {@code share} of a block, from {@code fell} blocks up. */
	public static void land(ServerLevel level, Vec3 at, BlockState real, double share, double fell) {
		SoundType t = real.getSoundType();
		float hard = (float) Math.min(1, share * Math.min(1, (fell + 0.5) / 4));
		float r = jitter(level);
		play(level, at, t.getPlaceSound(), 0.5f + 0.6f * hard, (1.1f - 0.45f * hard) * r);
		play(level, at, t.getFallSound(), 0.5f + 0.5f * hard, (0.9f - 0.3f * hard) * r);
		if (hard > 0.4) switch (BlockKind.of(real)) {
			case STONE -> play(level, at, SoundEvents.DRIPSTONE_BLOCK_FALL, 0.5f * hard, 0.55f * r);
			case WOOD -> play(level, at, SoundEvents.WOOD_FALL, 0.8f * hard, 0.5f * r);
			case METAL -> play(level, at, SoundEvents.ANVIL_LAND, 0.3f * hard, 0.7f * r);
			case ICE -> play(level, at, SoundEvents.GLASS_BREAK, 0.4f * hard, 0.8f * r);
			default -> play(level, at, SoundEvents.GRAVEL_FALL, 0.5f * hard, 0.6f * r);
		}
	}

	/** A thrown chunk of {@code size} sixteenths knocks into something at {@code speed}. */
	public static void chunkLand(ServerLevel level, Vec3 at, BlockState real, int size, double speed) {
		SoundType t = real.getSoundType();
		float hard = (float) Math.min(1, speed * 2.2);
		float small = 1 - Math.min(1, size / 8f);
		play(level, at, t.getHitSound(), 0.15f + 0.35f * hard, (1.2f + 0.7f * small) * jitter(level));
		if (BlockKind.of(real) == BlockKind.STONE && hard > 0.5) play(level, at, SoundEvents.POINTED_DRIPSTONE_LAND, 0.2f * hard, (1.4f + 0.5f * small) * jitter(level));
	}
}
