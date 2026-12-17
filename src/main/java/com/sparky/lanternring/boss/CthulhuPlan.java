package com.sparky.lanternring.boss;

import com.sparky.lanternring.mob.Beast;
import com.sparky.lanternring.mob.Beasts;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * ⚔ BOSSCOOP: Cthulhu to CTHULHU's fight plan (handovers/open/cthulhu-fight.md), in four parts.
 * <ol>
 * <li><b>It wakes</b> (100 to 75%): on foot; the swat, the stomp and the wave (the sea).
 * <li><b>The deep answers</b> (75 to 50%): the storm comes; it adds the whisper (the mind: the view bends, the light goes),
 * its drowned children (minions) and the feed (it grabs whoever holds its eye; a teammate breaks him free).
 * <li><b>The ship</b> (at 50%): it walls itself in the deep's ward; only two players at full ring standing near it together
 * break it (solo: one). The ward bursts and the head with it.
 * <li><b>The stars are right</b> (50 to 0%): the sky: lightning on everyone and the sky falling where they stand, marked
 * on the ground in the tell.
 * </ol>
 * Its gaze (MODPOLISH) is the aggro: whoever holds its eye barely hurts it while a friend is near, so one draws it and the
 * other strikes the open back.
 */
public final class CthulhuPlan extends BossPlan {
	static final int SWAT = Beast.S_ATTACK, SCREAM = Beast.S_SPECIAL;
	private static final List<Phase> PHASES = List.of(
			new Phase("wakes", 0.75, Lock.NONE),
			new Phase("deep", 0.5, Lock.NONE),
			new Phase("ship", 1.0, Lock.RINGS),
			new Phase("stars", 0, Lock.NONE));
	private final List<Move> moves = List.of(
			// the swat: its arm draws back (the attack clip) with a roar; it lands in front of it
			new Move("swat", 1, 20, SWAT, SoundEvents.RAVAGER_ROAR, 0.4f, 0x2FD6B0, false, (f, level) -> {
				Vec3 fwd = Vec3.directionFromRotation(0, f.boss.getYRot());
				double reach = f.boss.getBbWidth() * 0.5 + 22;
				for (ServerPlayer p : f.standing(level)) {
					Vec3 to = p.position().subtract(f.boss.position()).multiply(1, 0, 1);
					if (to.length() > reach || to.normalize().dot(fwd) < 0.2) continue;
					f.hit(level, p, f.damage("swat"), to, 1.6, 0.6);
				}
				level.playSound(null, f.boss.getX(), f.boss.getY(), f.boss.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 6f, 0.4f);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, f.boss.getX() + fwd.x * 14, f.boss.getY() + 3, f.boss.getZ() + fwd.z * 14, 20, 8, 2, 8, 0);
			}),
			// the stomp: it rears (the attack clip), a deep rumble; the ground round its feet jumps
			new Move("stomp", 1, 26, SWAT, SoundEvents.WARDEN_EMERGE, 0.5f, 0x6FE0C8, false, (f, level) -> {
				Vec3 at = f.boss.position();
				f.blast(level, at, f.boss.getBbWidth() * 0.5 + 12, f.damage("stomp"), 1.2, 1.1);
				level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 30, 12, 0.5, 12, 0);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 6f, 0.4f);
			}),
			// the sea: it screams (the special clip) and the water rises; a wave throws everyone off their feet
			new Move("wave", 1, 28, SCREAM, SoundEvents.ELDER_GUARDIAN_CURSE, 0.5f, 0x2E7BFF, false, (f, level) -> {
				for (ServerPlayer p : f.standing(level)) {
					Vec3 away = p.position().subtract(f.boss.position());
					f.hit(level, p, f.damage("wave"), away, 2.2, 1.1);
				}
				level.sendParticles(ParticleTypes.SPLASH, f.boss.getX(), f.boss.getY() + 2, f.boss.getZ(), 600, 24, 2, 24, 0.6);
				level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, f.boss.getX(), f.boss.getY() + 1, f.boss.getZ(), 200, 20, 1, 20, 0.3);
				level.playSound(null, f.boss.getX(), f.boss.getY(), f.boss.getZ(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 6f, 0.4f);
			}),
			// the mind: a whisper everyone hears, its eyes burn violet; then the view bends and the light goes
			new Move("whisper", 2, 22, SCREAM, SoundEvents.WARDEN_NEARBY_CLOSEST, 0.5f, 0x9B4DFF, false, (f, level) -> {
				for (ServerPlayer p : f.standing(level)) {
					p.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 200, 0));
					p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0));
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.5f, 0.4f);
				}
			}),
			// its children: it calls to the deep; drowned climb up round the fighters
			new Move("call", 2, 24, SCREAM, SoundEvents.ELDER_GUARDIAN_AMBIENT, 0.4f, 0x3BAF7A, false, (f, level) -> {
				int n = (int) BossSettings.get("cthulhu.minions") + f.players();
				List<ServerPlayer> them = f.standing(level);
				for (int i = 0; i < n && !them.isEmpty(); i++) {
					ServerPlayer near = them.get(i % them.size());
					var m = EntityTypes.DROWNED.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (m == null) continue;
					double a = f.boss.getRandom().nextDouble() * Math.PI * 2, r = 5 + f.boss.getRandom().nextDouble() * 5;
					double x = near.getX() + Math.cos(a) * r, z = near.getZ() + Math.sin(a) * r;
					m.snapTo(x, Arena.ground(level, (int) Math.floor(x), (int) Math.floor(z), (int) near.getY()), z, f.boss.getRandom().nextFloat() * 360, 0);
					m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
					m.setTarget(near);
					level.addFreshEntity(m);
					f.minion(m);
					level.sendParticles(ParticleTypes.BUBBLE_POP, m.getX(), m.getY() + 1, m.getZ(), 30, 0.5, 1, 0.5, 0.1);
				}
			}),
			// the feed: its feelers open toward whoever holds its eye; it lifts him to its beak
			new Move("feed", 2, 26, SWAT, SoundEvents.WARDEN_SNIFF, 0.4f, 0xC0FF5A, true, (f, level) -> {
				ServerPlayer h = f.holderPlayer(level);
				if (h != null && h.distanceToSqr(f.boss) < Math.pow(f.boss.getBbWidth() + 30, 2)) f.grab(level, h);
			}),
			// the sky: lightning on everyone; the spots are lit on the ground while it raises its arms
			new Move("lightning", 4, 20, SCREAM, SoundEvents.BEACON_POWER_SELECT, 0.5f, 0xE8F0FF, false, (f, level) -> {
				for (Vec3 at : f.marks) {
					var bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
					if (bolt == null) continue;
					bolt.snapTo(at.x, at.y, at.z);
					level.addFreshEntity(bolt);
				}
			}),
			// the sky falls: burning lumps out of the storm on the marked spots
			new Move("skyfall", 4, 30, SCREAM, SoundEvents.BEACON_ACTIVATE, 0.4f, 0xFF7A2E, false, (f, level) -> {
				for (Vec3 at : f.marks) {
					level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
					level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.5, at.z, 40, 2, 0.5, 2, 0.2);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 5f, 0.6f);
					f.blast(level, at, 4.5, f.damage("star"), 1.4, 0.9);
				}
			}));

	@Override
	public String id() {
		return "cthulhu";
	}

	@Override
	public String key() {
		return "cthulhu";
	}

	@Override
	public boolean applies(LivingEntity e) {
		return e instanceof Beast b && b.kind.boss && b.getType() == Beasts.TYPES.get("cthulhu");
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
		return (phase <= 1 ? Blocks.PRISMARINE_BRICKS : phase == 2 ? Blocks.DARK_PRISMARINE : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
	}

	@Override
	public BlockState cap(int phase) {
		return (phase <= 2 ? Blocks.SEA_LANTERN : Blocks.CRYING_OBSIDIAN).defaultBlockState();
	}

	@Override
	public int colour() {
		return 0x2FD6B0;
	}

	@Override
	public void pose(BossFight f, Move m, boolean on) {
		if (!(f.boss instanceof Beast b)) return;
		b.show(on ? m.pose() : -1);
		if (!on) return;
		if (m.id().equals("lightning") || m.id().equals("skyfall")) {
			// mark where it will land: on each fighter now (it is the tell, read it and move)
			f.marks.clear();
			for (ServerPlayer p : f.standing((ServerLevel) b.level())) f.marks.add(p.position());
		}
	}

	@Override
	public void phase(BossFight f, ServerLevel level, int phase, boolean wardBroken) {
		if (wardBroken) {
			// the ship: the ward bursts and the head with it; a great bite of its life goes
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, f.boss.getX(), f.boss.getEyeY(), f.boss.getZ(), 8, f.boss.getBbWidth() * 0.3, 4, f.boss.getBbWidth() * 0.3, 0);
			level.playSound(null, f.boss.getX(), f.boss.getEyeY(), f.boss.getZ(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 8f, 0.4f);
			f.boss.setHealth(Math.max(1, f.boss.getHealth() - f.boss.getMaxHealth() * 0.08f));
			return;
		}
		switch (phase) {
			case 1 -> {
				if (f.boss instanceof Beast b) b.show(Beast.S_SPECIAL);
				level.playSound(null, f.boss.getX(), f.boss.getEyeY(), f.boss.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 8f, 0.4f);
				if (f.boss instanceof Beast b) b.show(-1);
			}
			case 2 -> Beast.storm(level, true);
			case 3 -> {
				for (ServerPlayer p : f.fighters(level)) {
					p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0));
					p.sendOverlayMessage(Component.translatable("boss.lanternring.cthulhu.ship.how"));
				}
				level.sendParticles(new DustParticleOptions(0x55FF77, 3f), f.boss.getX(), f.boss.getY() + f.boss.getBbHeight() * 0.5, f.boss.getZ(), 300, f.boss.getBbWidth() * 0.6, f.boss.getBbHeight() * 0.4, f.boss.getBbWidth() * 0.6, 0);
			}
			case 4 -> {
				Beast.storm(level, true);
				var speed = f.boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
				if (speed != null && f.boss instanceof Beast b) speed.setBaseValue(b.kind.speed * 1.35);
			}
			default -> {
			}
		}
	}

	@Override
	public Vec3 grabPoint(BossFight f) {
		// held before its beak, high up
		Vec3 fwd = Vec3.directionFromRotation(0, f.boss.getYRot());
		return f.boss.position().add(fwd.scale(f.boss.getBbWidth() * 0.55)).add(0, f.boss.getBbHeight() * 0.72, 0);
	}

	@Override
	public List<ItemStack> reward() {
		return List.of(new ItemStack(Items.NETHER_STAR), new ItemStack(Items.HEART_OF_THE_SEA, 2), new ItemStack(Items.ECHO_SHARD, 8),
				new ItemStack(Items.NAUTILUS_SHELL, 4), new ItemStack(Items.TRIDENT));
	}

	@Override
	public boolean weakensHolder() {
		return false;
	}

	@Override
	public void aggro(BossFight f, Player holder) {
		if (f.boss instanceof Beast b && holder instanceof ServerPlayer sp) b.gaze(sp);
	}

	@Override
	public void end(BossFight f, ServerLevel level, boolean won) {
		Beast.storm(level, false);
	}
}
