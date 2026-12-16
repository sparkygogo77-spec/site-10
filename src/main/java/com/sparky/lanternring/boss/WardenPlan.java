package com.sparky.lanternring.boss;

import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.RedSanctuary;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * ⚔ BOSSCOOP: the Rage Warden, the Red sanctuary's guardian, as a boss for two.
 * <ol>
 * <li><b>It hunts</b> (100 to 60%): the sonic boom on whoever holds its rage (its chest glows, the charge whines), the
 * roar quake round its feet (it rears and roars).
 * <li><b>The seals</b> (60 to 30%): it walls itself in sculk; two players must stand on the two seals at once to break the
 * ward. It adds the crush: it grips whoever holds its rage, and a teammate breaks the grip.
 * <li><b>Rage</b> (30 to 0%): faster, stronger, and darkness on every fighter.
 * </ol>
 * Its rage is the aggro: whoever holds it is hunted, and the other strikes its back. It lets red ring bearers be.
 */
public final class WardenPlan extends BossPlan {
	static final int CHARGE = 0, ROAR = 1, GRIP = 2;
	/** The vanilla warden's sonic boom animation (entity event 62). */
	static final byte SONIC_BOOM = 62;
	private static final List<Phase> PHASES = List.of(
			new Phase("hunts", 0.6, Lock.NONE),
			new Phase("seals", 0.3, Lock.SEALS),
			new Phase("rage", 0, Lock.NONE));
	private final List<Move> moves = List.of(
			// the sonic boom: its chest lights, the charge whines; a beam to whoever holds its rage
			new Move("boom", 1, 24, CHARGE, SoundEvents.WARDEN_SONIC_CHARGE, 0.9f, 0x2FB6D6, false, (f, level) -> {
				ServerPlayer h = f.holderPlayer(level);
				List<ServerPlayer> them = h != null ? List.of(h) : f.standing(level);
				Vec3 from = f.boss.position().add(0, 1.6, 0);
				for (ServerPlayer p : them) {
					if (p.distanceToSqr(f.boss) > Math.pow(f.plan.radius() + 4, 2)) continue;
					Vec3 to = p.position().add(0, p.getBbHeight() * 0.5, 0);
					Vec3 d = to.subtract(from);
					int steps = Math.max(1, (int) d.length());
					for (int i = 1; i <= steps; i++) {
						Vec3 at = from.add(d.scale(i / (double) steps));
						level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
					}
					f.hit(level, p, f.damage("boom"), d, 2.5, 0.5);
				}
				level.playSound(null, f.boss.getX(), f.boss.getY(), f.boss.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3f, 1f);
			}),
			// the roar quake: it rears and roars; the ground round it jumps
			new Move("quake", 1, 26, ROAR, SoundEvents.WARDEN_ROAR, 0.8f, 0xD62F2F, false, (f, level) -> {
				Vec3 at = f.boss.position();
				f.blast(level, at, 9, f.damage("quake"), 1.4, 0.9);
				level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y + 0.3, at.z, 60, 6, 0.2, 6, 0.05);
				level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 12, 5, 0.3, 5, 0);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 4f, 0.6f);
			}),
			// the crush: it sniffs him out, then its fist closes round whoever holds its rage
			new Move("crush", 2, 22, GRIP, SoundEvents.WARDEN_SNIFF, 0.7f, 0xB0FF4A, true, (f, level) -> {
				ServerPlayer h = f.holderPlayer(level);
				if (h != null && h.distanceToSqr(f.boss) < 36) f.grab(level, h);
			}));

	@Override
	public String id() {
		return "warden";
	}

	@Override
	public String key() {
		return "warden";
	}

	@Override
	public boolean applies(LivingEntity e) {
		return e.getType() == CorpsMobs.RAGE_WARDEN;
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
		return (phase <= 1 ? Blocks.DEEPSLATE_BRICKS : phase == 2 ? Blocks.SCULK : Blocks.NETHER_BRICKS).defaultBlockState();
	}

	@Override
	public BlockState cap(int phase) {
		return (phase <= 1 ? Blocks.SHROOMLIGHT : phase == 2 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.GLOWSTONE).defaultBlockState();
	}

	@Override
	public int colour() {
		return 0xD62F2F;
	}

	@Override
	public void pose(BossFight f, Move m, boolean on) {
		if (!on) {
			if (f.boss.getPose() != Pose.DYING) f.boss.setPose(Pose.STANDING);
			return;
		}
		switch (m.pose()) {
			case CHARGE -> f.boss.level().broadcastEntityEvent(f.boss, SONIC_BOOM);
			case ROAR -> f.boss.setPose(Pose.ROARING);
			default -> f.boss.setPose(Pose.SNIFFING);
		}
	}

	@Override
	public void phase(BossFight f, ServerLevel level, int phase, boolean wardBroken) {
		if (wardBroken) {
			level.sendParticles(ParticleTypes.SCULK_SOUL, f.boss.getX(), f.boss.getY() + 1.5, f.boss.getZ(), 80, 1.5, 1.5, 1.5, 0.1);
			return;
		}
		switch (phase) {
			case 1 -> level.playSound(null, f.boss.getX(), f.boss.getEyeY(), f.boss.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 4f, 0.8f);
			case 2 -> {
				Warden.applyDarknessAround(level, f.boss.position(), f.boss, (int) f.plan.radius() + 8);
				for (ServerPlayer p : f.fighters(level)) p.sendOverlayMessage(Component.translatable("boss.lanternring.warden.seals.how"));
			}
			case 3 -> {
				var speed = f.boss.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed != null) speed.setBaseValue(speed.getBaseValue() * 1.3);
				f.boss.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20 * 600, 0));
				for (ServerPlayer p : f.fighters(level)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 120, 0));
				level.playSound(null, f.boss.getX(), f.boss.getEyeY(), f.boss.getZ(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 4f, 0.6f);
			}
			default -> {
			}
		}
	}

	@Override
	public Vec3 grabPoint(BossFight f) {
		Vec3 fwd = Vec3.directionFromRotation(0, f.boss.getYRot());
		return f.boss.position().add(fwd.scale(1.3)).add(0, 1.6, 0);
	}

	@Override
	public List<ItemStack> reward() {
		return List.of(new ItemStack(Items.ECHO_SHARD, 6), new ItemStack(Items.SCULK_CATALYST), new ItemStack(Items.DIAMOND, 3),
				new ItemStack(Items.EXPERIENCE_BOTTLE, 8));
	}

	@Override
	public boolean engages(LivingEntity boss, Player p) {
		return !RedSanctuary.friend(p);
	}

	@Override
	public void aggro(BossFight f, Player holder) {
		if (f.boss instanceof Warden w) {
			w.increaseAngerAt(holder, 150, false);
			w.setAttackTarget(holder);
		}
	}
}
