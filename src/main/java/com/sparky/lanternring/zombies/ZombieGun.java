package com.sparky.lanternring.zombies;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.HitSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEMOD, KINO: every gun of the zombies mode: the 1911 with 🔫 GUN1911's card numbers ({@code start_gun} in
 * zombies.json) and J's rated guns (guns.json). A shot is at most one per refire, its damage falls off with distance and
 * doubles or more on the head ({@link ZombieRules#damageAt}, {@link ZombieRules#partAt}), it goes on through as many zombies
 * as the gun pierces, and every zombie inside its sound range hears it. The slide locks back on the last round; a reload
 * plays its clips in order, each with its own sound, and fills from the reserve when it ends; changing guns drops it.
 *
 * <p>Outside a game the same guns fire in any world and the reserve never runs out. The round itself, what it hits and what
 * that does is 🩸 BULLETWOUND's: {@link Ballistics}.
 */
public final class ZombieGun {
	/** What the client's keys say: {@link com.sparky.lanternring.net.GunInputPayload}. */
	public static final int UP = 0, DOWN = 1, RELOAD = 2, INSPECT = 3;
	/** 🎯 GUNFEEL: the ring's Shift key went down or up ({@link com.sparky.lanternring.ShiftKey}). */
	public static final int SHIFT_DOWN = 4, SHIFT_UP = 5;
	private static final double RANGE = 140;
	private static final DustParticleOptions TRACE = new DustParticleOptions(0xFFE9A0, 0.45f), TRACE_UP = new DustParticleOptions(0xC060FF, 0.6f);

	/** Magazine, reserve and reload of one gun of one player. */
	public static final class GunState {
		public final String id;
		public int mag, reserve, reloadLeft, reloadTotal, shots;
		/** Ticks until it can fire again, fractions kept, so 900 a minute is 900 a minute. */
		public double refire;
		/** 🔧 GUNBENCH: shots still felt from just before: each opens the spread until the gun settles. */
		public double heat;
		public boolean slideLocked, upgraded;
		public List<String> plan = new ArrayList<>();
		public final List<String> clipsPlayed = new ArrayList<>();

		GunState(GunSpec s) {
			id = s.id;
			mag = (int) s.magazine;
			reserve = (int) s.reserve;
		}

		void fill(GunSpec s) {
			mag = s.magazine(upgraded);
			reserve = s.reserve(upgraded);
			slideLocked = false;
			reloadLeft = 0;
		}
	}

	private static final class Finger {
		boolean down, fresh;
		/** Rounds of a burst still to come; they fire even when the finger is off again. */
		int burst;
	}

	private static final Map<UUID, Finger> FINGERS = new HashMap<>();
	private static final Map<UUID, Map<String, GunState>> FREE = new HashMap<>();

	private ZombieGun() {
	}

	private static GunState free(ServerPlayer p, GunSpec s, ItemStack stack) {
		GunState st = FREE.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).computeIfAbsent(s.id, k -> new GunState(s));
		st.upgraded = stack.getOrDefault(ModComponents.UPGRADED, false);
		if (st.reloadLeft == 0) st.mag = Math.min(s.magazine(st.upgraded), stack.getOrDefault(ModComponents.ROUNDS, s.magazine(st.upgraded)));
		st.reserve = 9999;
		return st;
	}

	/* ---------------- keys ---------------- */

	/** The trigger goes down or up, R, or inspect. */
	public static void input(ServerPlayer p, int what) {
		if (what == SHIFT_DOWN || what == SHIFT_UP) {
			com.sparky.lanternring.ShiftKey.set(p, what == SHIFT_DOWN);
			return;
		}
		ItemStack stack = p.getMainHandItem();
		GunSpec s = GunTuner.of(stack);
		if (what == UP || s == null) {
			Finger f = FINGERS.get(p.getUUID());
			if (f != null) f.down = false;
			return;
		}
		if (p.isSpectator()) return;
		if (what == DOWN) {
			Finger f = FINGERS.computeIfAbsent(p.getUUID(), k -> new Finger());
			f.down = f.fresh = true;
			return;
		}
		ZombieGame g = ZombieGame.of(p);
		if (what == RELOAD) reloadHeld(p);
		else if (what == INSPECT) {
			GunState st = g == null ? free(p, s, stack) : g.gamer(p).gun(s.id);
			if (st.reloadLeft == 0 && st.refire <= 0) anim(stack, p.level(), GunAnim.INSPECT, 64);
		}
	}

	/** R: reloads the gun in hand, in a game or out of one. False when no gun is held. */
	public static boolean reloadHeld(ServerPlayer p) {
		ItemStack stack = p.getMainHandItem();
		GunSpec s = GunTuner.of(stack);
		if (s == null) return false;
		ZombieGame g = ZombieGame.of(p);
		startReload(g, g == null ? free(p, s, stack) : g.gamer(p).gun(s.id), s, p, stack);
		return true;
	}

	/** Every server tick: held triggers and the guns outside a game. */
	static void tickServer(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			ItemStack stack = p.getMainHandItem();
			GunSpec s = GunTuner.of(stack);
			ZombieGame g = ZombieGame.of(p);
			if (g == null && s != null && FREE.containsKey(p.getUUID())) step(null, FREE.get(p.getUUID()).get(s.id), s, p, stack);
			Finger f = FINGERS.get(p.getUUID());
			if (f == null) continue;
			if (s == null || !p.isAlive()) {
				FINGERS.remove(p.getUUID());
				continue;
			}
			// 🩸 One shot a pull, a burst a pull, or as long as it is held: as J set this gun (HitSettings.rate).
			int mode = s.mode;
			if (f.fresh && mode == HitSettings.BURST && f.burst == 0) f.burst = s.burst;
			boolean burst = mode == HitSettings.BURST && f.burst > 0;
			if (f.fresh || burst || f.down && mode == HitSettings.AUTO) {
				for (int i = 0; i < 2; i++) {
					GunState st = g == null ? null : g.gamer(p).gun(s.id);
					int before = st == null ? stack.getOrDefault(ModComponents.ROUNDS, 0) : st.mag;
					if (!pull(p, stack, InteractionHand.MAIN_HAND, f.fresh)) break;
					f.fresh = false;
					int after = st == null ? stack.getOrDefault(ModComponents.ROUNDS, 0) : st.mag;
					if (f.burst > 0) f.burst = after <= 0 || after == before ? 0 : f.burst - 1;
					// Over 1200 a minute never happens, but at 900 every third tick owes two.
					if (mode == HitSettings.SINGLE || mode == HitSettings.BURST && f.burst == 0 || after == before) break;
				}
			}
			if (!f.down && !f.fresh && f.burst == 0) FINGERS.remove(p.getUUID());
		}
		if (server.getTickCount() % 1200 == 0) FREE.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	/** One pull of the trigger by code (a test's). True when a zombies game took it. */
	public static boolean use(ServerPlayer p, ItemStack stack, InteractionHand hand) {
		if (ZombieGame.of(p) == null) return false;
		pull(p, stack, hand, true);
		return true;
	}

	/** Pulls the trigger; true when the pull was spent (a shot still cooling down keeps it for the next tick). */
	private static boolean pull(ServerPlayer p, ItemStack stack, InteractionHand hand, boolean fresh) {
		GunSpec s = GunTuner.of(stack);
		if (s == null) return true;
		ZombieGame g = ZombieGame.of(p);
		ZombieGame.Gamer m = g == null ? null : g.gamer(p);
		if (g != null && (g.over() || m.ps.down)) return true;
		GunState st = g == null ? free(p, s, stack) : m.gun(s.id);
		if (st.reloadLeft > 0) return true;
		// 🎯 GUNFEEL (J, 16 Dec): a click while the gun cannot fire yet does nothing; no shot is kept for later. Each shot
		// needs its own click at the fire rate. A held automatic still waits its turn.
		if (st.refire > 0) return fresh;
		// A smaller magazine was put in.
		st.mag = Math.min(st.mag, s.magazine(st.upgraded));
		if (st.mag <= 0) {
			if (!fresh) return true;
			// An empty pull clicks, then reloads.
			p.level().playSound(null, p.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.8f);
			anim(stack, p.level(), GunAnim.DRY, 6);
			startReload(g, st, s, p, stack);
			return true;
		}
		fire(g, m, st, s, p, stack, fresh);
		return true;
	}

	private static void fire(ZombieGame g, ZombieGame.Gamer m, GunState st, GunSpec s, ServerPlayer p, ItemStack stack, boolean fresh) {
		ServerLevel level = p.level();
		st.mag--;
		st.shots++;
		// 🎯 GUNFEEL: a pulled shot waits the whole interval before the next (no credit from resting); a held one keeps its fractions.
		st.refire = (fresh ? 0 : Math.max(st.refire, -1)) + GunTuner.refire(s) * (m != null && m.has(Perk.TWIN_SHOT) ? 0.75 : 1);
		if (st.mag == 0) {
			st.slideLocked = true;
			level.playSound(null, p.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.5f, 2.0f);
		}
		anim(stack, level, st.mag == 0 ? GunAnim.FIRE_LAST : GunAnim.FIRE, Math.min(s.refireTicks() + 8, 40));
		sync(stack, st);
		double x = (st.upgraded ? Guns.upgrade().damage_x : 1) * (m != null && m.has(Perk.TWIN_SHOT) ? 1.5 : 1);
		if (s.special != null) {
			// 🎯 GUNPLAY: the lift gun, pup ray, vacuum and rift cannon do their own thing; the kick is the client's as for any gun.
			st.mag = Math.min(s.magazine(st.upgraded), st.mag + com.sparky.lanternring.gunplay.SpecialGuns.fire(p, s, stack, fresh));
			sync(stack, st);
			com.sparky.lanternring.gunplay.GunplayNet.kick(p, s);
		} else
		// 🩸 The round leaves the barrel and flies; its flash, smoke, case, sound and kick are the client's (client wound/ShotFx).
		Ballistics.fire(p, s, st.upgraded, x, GunTuner.spread(p, s, GunTuner.aimed(p, s), st.heat));
		st.heat = Math.min(GunTuner.HOT, st.heat + 1);
		if (g != null) {
			g.noise(p.position(), s.sound_range_blocks);
			g.hud(p, m);
		} else Noise.alert(level, p, s.sound_range_blocks); // 🎯 GUNFEEL: out in the world, monsters hear it as far as the gun is loud
	}

	/** A 1911 round landing on a zombie at {@code at} (the tests' word): its part, its damage at that distance, the rules. */
	public static void hit(ZombieGame g, ServerPlayer p, Rotwalker z, Vec3 at) {
		hit(g, p, z, at, g.n.start_gun, 1);
	}

	private static void hit(ZombieGame g, ServerPlayer p, Rotwalker z, Vec3 at, ZombieNumbers.Weapon w, double x) {
		double share = (at.y - z.getY()) / Math.max(0.1, z.getBbHeight());
		if (z.crawling()) share = share > 0.55 ? 1 : 0.5;
		Vec3 right = Vec3.directionFromRotation(0, z.yBodyRot + 90);
		double side = -at.subtract(z.position()).dot(right);
		String part = ZombieRules.partAt(share, side, g.n);
		g.shot(z, p, part, ZombieRules.damageAt(p.getEyePosition().distanceTo(at), w, part.equals("head")) * x, false);
	}

	/* ---------------- reloading ---------------- */

	/** The tests' word: reloads the 1911. */
	public static void reload(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p) {
		startReload(g, m.start, Guns.byId(Guns.M1911), p, p.getMainHandItem());
	}

	/** Starts a reload: nothing if one runs, the magazine is full or the reserve is empty. */
	private static void startReload(ZombieGame g, GunState st, GunSpec s, ServerPlayer p, ItemStack stack) {
		int size = s.magazine(st.upgraded);
		if (st.reloadLeft > 0 || st.mag >= size || st.reserve <= 0) return;
		ZombieGame.Gamer m = g == null ? null : g.gamer(p);
		st.plan = ZombieRules.reloadClips(st.slideLocked, ZombieNumbers.get());
		double seconds = (g == null && s.id.equals(Guns.M1911) ? com.sparky.lanternring.RingTuning.PISTOL_RELOAD.ticks() / 20.0 * (st.slideLocked ? s.reload_empty_s / Guns.byId(s.id).reload_empty_s : s.reload_s / Guns.byId(s.id).reload_s) : st.slideLocked ? s.reload_empty_s : s.reload_s) * (m != null && m.has(Perk.QUICK_HANDS) ? 0.5 : 1);
		st.reloadTotal = Math.max(1, (int) Math.round(seconds * 20));
		st.reloadLeft = st.reloadTotal;
		st.clipsPlayed.clear();
		anim(stack, p.level(), st.slideLocked ? GunAnim.RELOAD_EMPTY : GunAnim.RELOAD, st.reloadTotal);
		play(st, p, 0);
	}

	/** Each game tick: the refire clock, and the reload's clips at their share of its time; it fills at the end. */
	static void tick(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p) {
		ItemStack stack = p.getMainHandItem();
		GunSpec held = Guns.of(stack);
		for (GunState st : m.guns()) {
			GunSpec s = held != null && held.id.equals(st.id) ? GunTuner.of(stack) : Guns.byId(st.id);
			// Another gun in hand: this one's reload is dropped (the stand-in of a test may hold none at all).
			if (st.reloadLeft > 0 && held != null && !held.id.equals(st.id)) {
				st.reloadLeft = 0;
				continue;
			}
			step(g, st, s, p, held != null && held.id.equals(st.id) ? stack : ItemStack.EMPTY);
		}
	}

	private static void step(ZombieGame g, GunState st, GunSpec s, ServerPlayer p, ItemStack stack) {
		if (st == null) return;
		if (st.refire > -1) st.refire--;
		st.heat = GunTuner.cool(s, st.heat);
		if (st.reloadLeft <= 0) return;
		st.reloadLeft--;
		int done = st.reloadTotal - st.reloadLeft, next = st.clipsPlayed.size();
		if (next < st.plan.size() && done >= st.reloadTotal * next / st.plan.size()) play(st, p, next);
		if (st.reloadLeft == 0) {
			while (st.clipsPlayed.size() < st.plan.size()) play(st, p, st.clipsPlayed.size());
			int[] r = ZombieRules.reloadInto(st.mag, st.reserve, s.magazine(st.upgraded));
			st.mag = r[0];
			st.reserve = r[1];
			st.slideLocked = false;
			if (!stack.isEmpty()) sync(stack, st);
			if (g != null) g.hud(p, g.gamer(p));
		}
	}

	private static void play(GunState st, ServerPlayer p, int i) {
		String clip = st.plan.get(i);
		st.clipsPlayed.add(clip);
		SoundEvent s = switch (clip) {
			case "mag_release" -> SoundEvents.IRON_TRAPDOOR_OPEN;
			case "mag_out" -> SoundEvents.CROSSBOW_LOADING_START.value();
			case "mag_in" -> SoundEvents.CROSSBOW_LOADING_END.value();
			case "slide_release" -> SoundEvents.IRON_DOOR_CLOSE;
			default -> SoundEvents.LEVER_CLICK;
		};
		p.level().playSound(null, p.blockPosition(), s, SoundSource.PLAYERS, 0.6f, clip.equals("slide_release") ? 1.9f : 1.6f);
	}

	/* ---------------- the stack ---------------- */

	/** The held gun shows its magazine as its bar and its reserve in the corner. */
	static void sync(ItemStack stack, GunState st) {
		stack.set(ModComponents.ROUNDS, st.mag);
		stack.set(ModComponents.RESERVE, Math.min(st.reserve, 9999));
		if (st.upgraded) stack.set(ModComponents.UPGRADED, true);
		else stack.remove(ModComponents.UPGRADED);
	}

	/** Plays one of the gun's clips over {@code ticks} from now, for everyone who sees it. */
	public static void anim(ItemStack stack, ServerLevel level, int clip, int ticks) {
		if (Guns.of(stack) != null) stack.set(ModComponents.GUN_ANIM, new GunAnim(clip, level.getGameTime(), ticks));
	}
}
