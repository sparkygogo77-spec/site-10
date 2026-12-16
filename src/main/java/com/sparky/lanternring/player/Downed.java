package com.sparky.lanternring.player;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.boss.BossFight;
import com.sparky.lanternring.boss.BossNet;
import com.sparky.lanternring.boss.BossSettings;
import com.sparky.lanternring.boss.Bosses;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ⚔ BOSSCOOP: getting downed and picked up. At zero hearts in a boss's arena a player does not die: he falls (a thud and
 * a cry), crawls (the swimming pose on dry ground, slow, no jumping, no blows, no items) and bleeds out over 30 s, his
 * heart loud in his ears; every hit on him takes seconds off. A teammate who holds use on him lifts him in 3 s, and he
 * gets up with a few hearts. Solo mode: with no one else standing, he gets up by himself after 10 s. If the boss falls,
 * everyone down gets up. All of it is on the server and sent to every client near.
 */
public final class Downed {
	private static final Identifier SLOW = LanternRing.id("downed_slow");
	private static final Identifier NO_JUMP = LanternRing.id("downed_no_jump");

	private static final class State {
		int bleed, total, lift, self;
		long lastUse = -100;
		@Nullable UUID lifter;
		boolean finishing;
	}

	private static final Map<UUID, State> DOWN = new ConcurrentHashMap<>();
	/** Bled out: the next death goes through. */
	private static final java.util.Set<UUID> FINISHING = ConcurrentHashMap.newKeySet();

	private Downed() {
	}

	public static boolean is(Player p) {
		return DOWN.containsKey(p.getUUID());
	}

	/** Bleed ticks left, or -1 when standing. */
	public static int bleed(Player p) {
		State s = DOWN.get(p.getUUID());
		return s == null ? -1 : s.bleed;
	}

	/** Lift progress in ticks, or 0. */
	public static int lift(Player p) {
		State s = DOWN.get(p.getUUID());
		return s == null ? 0 : s.lift;
	}

	// ---- from the damage events (Bosses wires them) ----

	/** Fatal damage: in a fight's arena he goes down instead (false = no death). */
	public static boolean allowDeath(ServerPlayer p, DamageSource source) {
		if (FINISHING.remove(p.getUUID())) return true;
		if (DOWN.containsKey(p.getUUID())) return false;
		BossFight f = Bosses.around(p);
		if (f == null) return true;
		down(p);
		return false;
	}

	/** A hit on a downed player takes seconds off his bleed instead of hearts. */
	public static boolean allowDamage(ServerPlayer p, DamageSource source, float amount) {
		State s = DOWN.get(p.getUUID());
		if (s == null || s.finishing) return true;
		s.bleed -= BossSettings.ticks("downedHitSeconds");
		if (p.level() instanceof ServerLevel level)
			level.sendParticles(new DustParticleOptions(0x8A0303, 1.4f), p.getX(), p.getY() + 0.3, p.getZ(), 12, 0.4, 0.1, 0.4, 0);
		send(p, s, false);
		return false;
	}

	public static void down(ServerPlayer p) {
		State s = new State();
		s.total = s.bleed = BossSettings.ticks("downedSeconds");
		DOWN.put(p.getUUID(), s);
		p.setHealth(1f);
		p.stopUsingItem();
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, BossSettings.get("downedSpeed") - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) jump.addOrUpdateTransientModifier(new AttributeModifier(NO_JUMP, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		p.setPose(Pose.SWIMMING);
		if (p.level() instanceof ServerLevel level) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.5f, 0.7f);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1.2f, 0.6f);
			for (ServerPlayer o : level.players())
				if (o != p && o.distanceToSqr(p) < 160 * 160) o.sendOverlayMessage(Component.translatable("downed.lanternring.other", p.getDisplayName()));
		}
		p.sendOverlayMessage(Component.translatable("downed.lanternring.you"));
		send(p, s, false);
	}

	/** Gets him up: lifted by a teammate ({@code by}), on his own, or because the boss fell (null). */
	public static void lift(ServerPlayer p, @Nullable ServerPlayer by) {
		State s = DOWN.remove(p.getUUID());
		if (s == null) return;
		clear(p);
		p.setHealth((float) Math.min(p.getMaxHealth(), BossSettings.get("reviveHealth")));
		p.setPose(Pose.STANDING);
		if (p.level() instanceof ServerLevel level) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 1.5f, 0.9f);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.5f, 0.8f);
			level.sendParticles(new DustParticleOptions(0xFFE08A, 1.2f), p.getX(), p.getY() + 1, p.getZ(), 30, 0.4, 0.8, 0.4, 0);
		}
		if (by != null) {
			p.sendOverlayMessage(Component.translatable("downed.lanternring.lifted", by.getDisplayName()));
			by.sendOverlayMessage(Component.translatable("downed.lanternring.you_lifted", p.getDisplayName()));
		}
		BossNet.downed(p, new BossNet.DownedState(p.getId(), false, 0, 1, 0, 1, by == null ? -1 : by.getId(), true));
	}

	private static void clear(ServerPlayer p) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(SLOW);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) jump.removeModifier(NO_JUMP);
	}

	/** A teammate's use (right click, held: it repeats every few ticks) on a downed player. */
	public static boolean use(ServerPlayer by, ServerPlayer down) {
		State s = DOWN.get(down.getUUID());
		if (s == null || is(by)) return false;
		long now = by.level().getGameTime();
		if (s.lifter != null && !s.lifter.equals(by.getUUID()) && now - s.lastUse < 8) return true;
		s.lifter = by.getUUID();
		s.lastUse = now;
		return true;
	}

	// ---- each tick ----

	public static void tick(ServerLevel level) {
		for (ServerPlayer p : level.players()) {
			State s = DOWN.get(p.getUUID());
			if (s == null) continue;
			if (!p.isAlive() || p.isSpectator()) {
				DOWN.remove(p.getUUID());
				clear(p);
				continue;
			}
			p.setPose(Pose.SWIMMING);
			p.setSprinting(false);
			long now = level.getGameTime();
			s.bleed--;
			// the lift: held use within the last few ticks moves it on; let go and it falls back
			ServerPlayer lifter = s.lifter == null ? null : level.getPlayerByUUID(s.lifter) instanceof ServerPlayer sp ? sp : null;
			boolean held = lifter != null && now - s.lastUse <= 6 && !is(lifter) && lifter.distanceToSqr(p) < 16;
			if (held) {
				s.lift++;
				if (s.lift % 10 == 1) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8f, 0.6f + s.lift * 0.01f);
				if (s.lift >= BossSettings.ticks("reviveSeconds")) {
					lift(p, lifter);
					continue;
				}
			} else {
				s.lift = Math.max(0, s.lift - 2);
				if (lifter == null || now - s.lastUse > 6) s.lifter = null;
			}
			// solo: no one else standing in the fight, he gets up alone
			BossFight f = Bosses.around(p);
			boolean alone = f == null || f.standing(level).stream().noneMatch(o -> o != p);
			if (BossSettings.solo() && alone) {
				if (++s.self >= BossSettings.ticks("soloSelfReviveSeconds")) {
					lift(p, null);
					continue;
				}
			} else s.self = 0;
			if (now % 20 == 0) {
				p.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, s.bleed < s.total / 3 ? 1.3f : 1f);
				level.sendParticles(new DustParticleOptions(0x7A0000, 1.1f), p.getX(), p.getY() + 0.15, p.getZ(), 6, 0.35, 0.02, 0.35, 0);
			}
			if (s.bleed <= 0) {
				bleedOut(level, p, s);
				continue;
			}
			if (now % 5 == 0) send(p, s, false);
		}
	}

	private static void bleedOut(ServerLevel level, ServerPlayer p, State s) {
		s.finishing = true;
		FINISHING.add(p.getUUID());
		DOWN.remove(p.getUUID());
		clear(p);
		send(p, s, false);
		BossNet.downed(p, new BossNet.DownedState(p.getId(), false, 0, 1, 0, 1, -1, false));
		p.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
	}

	private static void send(ServerPlayer p, State s, boolean up) {
		ServerPlayer lifter = s.lifter == null ? null : p.level().getPlayerByUUID(s.lifter) instanceof ServerPlayer sp ? sp : null;
		BossNet.downed(p, new BossNet.DownedState(p.getId(), !up && DOWN.containsKey(p.getUUID()), Math.max(0, s.bleed), s.total, s.lift,
				BossSettings.ticks("reviveSeconds"), lifter == null ? -1 : lifter.getId(), up));
	}

	/** Everyone down gets up (the boss fell). */
	public static void liftAll(ServerLevel level) {
		for (ServerPlayer p : level.players()) if (is(p)) lift(p, null);
	}

	public static void forget(Player p) {
		DOWN.remove(p.getUUID());
	}
}
