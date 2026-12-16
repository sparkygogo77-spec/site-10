package com.sparky.lanternring.boss;

import com.sparky.lanternring.ally.DragonConstruct;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * ⚔ BOSSCOOP: a wild Dragon Construct (no owner, tagged {@link #TAG}) as a boss for two.
 * <ol>
 * <li><b>The skies</b> (100 to 60%): its breath on the ground where you stand (marked while it draws breath), its dive on
 * whoever holds its eye.
 * <li><b>The storm</b> (60 to 30%): it adds the wing gust (everyone thrown back) and the talon grab: it carries whoever
 * holds its eye, and a teammate must strike it or pull him free.
 * <li><b>The fall</b> (30 to 0%): it calls phantoms out of the sky.
 * </ol>
 * While it winds up it hangs in the air: the one it does not watch strikes its back.
 */
public final class DragonPlan extends BossPlan {
	public static final String TAG = "lanternring_boss";
	static final int BREATH = 0, DIVE = 1, WINGS = 2;
	private static final List<Phase> PHASES = List.of(
			new Phase("skies", 0.6, Lock.NONE),
			new Phase("storm", 0.3, Lock.NONE),
			new Phase("fall", 0, Lock.NONE));
	private final List<Move> moves = List.of(
			// the breath: it rears its head and draws breath; the ground under each fighter is marked, then burns
			new Move("breath", 1, 22, BREATH, SoundEvents.ENDER_DRAGON_GROWL, 1.2f, 0xB04DFF, false, (f, level) -> {
				for (Vec3 at : f.marks) {
					level.sendParticles(net.minecraft.core.particles.PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1f), at.x, at.y + 0.3, at.z, 80, 2, 0.3, 2, 0.02);
					f.blast(level, at, 3.5, f.damage("breath"), 0.4, 0.3);
				}
				level.playSound(null, f.boss.getX(), f.boss.getY(), f.boss.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 4f, 0.8f);
			}),
			// the dive: it climbs and screeches; it falls on whoever holds its eye
			new Move("dive", 1, 26, DIVE, SoundEvents.PHANTOM_SWOOP, 0.6f, 0xFF4DA6, false, (f, level) -> {
				if (f.marks.isEmpty()) return;
				Vec3 at = f.marks.get(0);
				f.boss.teleportTo(at.x, at.y + 1, at.z);
				f.blast(level, at, 5, f.damage("dive"), 1.6, 0.8);
				level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 10, 2.5, 0.3, 2.5, 0);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3f, 0.7f);
			}),
			// the gust: its wings spread wide and beat once; everyone is thrown back
			new Move("gust", 2, 18, WINGS, SoundEvents.ENDER_DRAGON_FLAP, 0.5f, 0xE0E0FF, false, (f, level) -> {
				for (ServerPlayer p : f.standing(level)) {
					if (p.distanceToSqr(f.boss) > 18 * 18) continue;
					f.hit(level, p, f.damage("gust"), p.position().subtract(f.boss.position()), 2.4, 0.7);
				}
				level.sendParticles(ParticleTypes.CLOUD, f.boss.getX(), f.boss.getY(), f.boss.getZ(), 120, 6, 1, 6, 0.4);
			}),
			// the talon grab: it fixes on whoever holds its eye and swoops; a teammate must free him
			new Move("talons", 2, 24, DIVE, SoundEvents.PHANTOM_AMBIENT, 0.5f, 0xFFB04D, true, (f, level) -> {
				ServerPlayer h = f.holderPlayer(level);
				if (h == null || h.distanceToSqr(f.boss) > 20 * 20) return;
				f.boss.teleportTo(h.getX(), h.getY() + 3, h.getZ());
				f.grab(level, h);
			}),
			// the fall: it calls to the sky; phantoms come down on the fighters
			new Move("phantoms", 3, 24, WINGS, SoundEvents.ENDER_DRAGON_AMBIENT, 0.6f, 0x4D6BFF, false, (f, level) -> {
				List<ServerPlayer> them = f.standing(level);
				for (int i = 0; i < f.players() + 1 && !them.isEmpty(); i++) {
					ServerPlayer near = them.get(i % them.size());
					var m = EntityTypes.PHANTOM.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (m == null) continue;
					m.snapTo(near.getX() + f.boss.getRandom().nextGaussian() * 4, near.getY() + 12, near.getZ() + f.boss.getRandom().nextGaussian() * 4, 0, 0);
					m.setTarget(near);
					level.addFreshEntity(m);
					f.minion(m);
				}
			}));

	@Override
	public String id() {
		return "dragon";
	}

	@Override
	public String key() {
		return "dragon";
	}

	@Override
	public boolean applies(LivingEntity e) {
		return e instanceof DragonConstruct d && d.entityTags().contains(TAG) && d.owner() == null;
	}

	@Override
	public List<Phase> phases() {
		return PHASES;
	}

	@Override
	public List<Move> moves() {
		return moves;
	}

	@Override
	public BlockState pillar(int phase) {
		return (phase <= 1 ? Blocks.END_STONE_BRICKS : phase == 2 ? Blocks.PURPUR_BLOCK : Blocks.OBSIDIAN).defaultBlockState();
	}

	@Override
	public BlockState cap(int phase) {
		return (phase <= 2 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.CRYING_OBSIDIAN).defaultBlockState();
	}

	@Override
	public int colour() {
		return 0xB04DFF;
	}

	@Override
	public void pose(BossFight f, Move m, boolean on) {
		if (!on) return;
		f.marks.clear();
		if (!(f.boss.level() instanceof ServerLevel level)) return;
		switch (m.pose()) {
			case BREATH -> {
				for (ServerPlayer p : f.standing(level)) f.marks.add(p.position());
			}
			case DIVE -> {
				ServerPlayer h = f.holderPlayer(level);
				if (h != null) f.marks.add(h.position());
			}
			default -> {
			}
		}
	}

	@Override
	public void phase(BossFight f, ServerLevel level, int phase, boolean wardBroken) {
		if (wardBroken) return;
		level.playSound(null, f.boss.getX(), f.boss.getY(), f.boss.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5f, phase == 1 ? 1f : 0.7f);
		if (phase == 3) {
			var speed = f.boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FLYING_SPEED);
			if (speed != null) speed.setBaseValue(speed.getBaseValue() * 1.3);
		}
	}

	@Override
	public Vec3 grabPoint(BossFight f) {
		return f.boss.position().add(0, -1.8, 0);
	}

	@Override
	public List<ItemStack> reward() {
		return List.of(new ItemStack(Items.DRAGON_BREATH, 4), new ItemStack(Items.ENDER_PEARL, 8), new ItemStack(Items.PHANTOM_MEMBRANE, 6),
				new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.EXPERIENCE_BOTTLE, 8));
	}

	@Override
	public void tick(BossFight f, ServerLevel level) {
		// it hangs in the air while it winds up: the moment to strike its back
		if (f.tell != null) f.boss.setDeltaMovement(f.boss.getDeltaMovement().scale(0.3));
	}
}
