package com.sparky.lanternring.zombies;

import com.sparky.lanternring.ModComponents;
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
 * <p>Outside a game the same guns fire in any world: the reserve never runs out and mobs take a fifth of the damage number
 * (the 1911's 40 is its old 8). The 1911 outside a game keeps its own code ({@code Pistol1911Item}).
 */
public final class ZombieGun {
	/** What the client's keys say: {@link com.sparky.lanternring.net.GunInputPayload}. */
	public static final int UP = 0, DOWN = 1, RELOAD = 2, INSPECT = 3;
	private static final double RANGE = 140;
	private static final DustParticleOptions TRACE = new DustParticleOptions(0xFFE9A0, 0.45f), TRACE_UP = new DustParticleOptions(0xC060FF, 0.6f);

	/** Magazine, reserve and reload of one gun of one player. */
	public static final class GunState {
		public final String id;
		public int mag, reserve, refire, reloadLeft, reloadTotal, shots;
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
		ItemStack stack = p.getMainHandItem();
		GunSpec s = Guns.of(stack);
		if (what == UP || s == null) {
			FINGERS.remove(p.getUUID());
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
			if (st.reloadLeft == 0 && st.refire == 0) anim(stack, p.level(), GunAnim.INSPECT, 64);
		}
	}

	/** R: reloads the gun in hand, in a game or out of one. False when no gun is held. */
	public static boolean reloadHeld(ServerPlayer p) {
		ItemStack stack = p.getMainHandItem();
		GunSpec s = Guns.of(stack);
		if (s == null) return false;
		ZombieGame g = ZombieGame.of(p);
		if (g == null && s.id.equals(Guns.M1911)) return false;
		startReload(g, g == null ? free(p, s, stack) : g.gamer(p).gun(s.id), s, p, stack);
		return true;
	}

	/** Every server tick: held triggers and the guns outside a game. */
	static void tickServer(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			ItemStack stack = p.getMainHandItem();
			GunSpec s = Guns.of(stack);
			ZombieGame g = ZombieGame.of(p);
			if (g == null && s != null && FREE.containsKey(p.getUUID())) step(null, FREE.get(p.getUUID()).get(s.id), s, p, stack);
			Finger f = FINGERS.get(p.getUUID());
			if (f == null) continue;
			if (s == null || !p.isAlive()) {
				FINGERS.remove(p.getUUID());
				continue;
			}
			if (f.down && (f.fresh || s.auto)) {
				if (pull(p, stack, InteractionHand.MAIN_HAND, f.fresh)) f.fresh = false;
			}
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
		GunSpec s = Guns.of(stack);
		if (s == null) return true;
		ZombieGame g = ZombieGame.of(p);
		if (g == null && s.id.equals(Guns.M1911)) {
			com.sparky.lanternring.item.Pistol1911Item.pull(p, stack, hand);
			return true;
		}
		ZombieGame.Gamer m = g == null ? null : g.gamer(p);
		if (g != null && (g.over() || m.ps.down)) return true;
		GunState st = g == null ? free(p, s, stack) : m.gun(s.id);
		if (st.reloadLeft > 0) return true;
		if (st.refire > 0) return false;
		if (st.mag <= 0) {
			if (!fresh) return true;
			// An empty pull clicks, then reloads.
			p.level().playSound(null, p.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.8f);
			anim(stack, p.level(), GunAnim.DRY, 6);
			startReload(g, st, s, p, stack);
			return true;
		}
		fire(g, m, st, s, p, stack);
		return true;
	}

	private static void fire(ZombieGame g, ZombieGame.Gamer m, GunState st, GunSpec s, ServerPlayer p, ItemStack stack) {
		ServerLevel level = p.level();
		st.mag--;
		st.shots++;
		st.refire = Math.max(1, (int) Math.round(s.refireTicks() * (m != null && m.has(Perk.TWIN_SHOT) ? 0.75 : 1)));
		if (st.mag == 0) {
			st.slideLocked = true;
			level.playSound(null, p.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.5f, 2.0f);
		}
		anim(stack, level, st.mag == 0 ? GunAnim.FIRE_LAST : GunAnim.FIRE, Math.min(s.refireTicks() + 4, 40));
		sync(stack, st);
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		Vec3 end = wall(level, p, eye, eye.add(look.scale(RANGE)));
		double reach = eye.distanceTo(end);
		// Everything along the line, nearest first, as far as the round goes through.
		record Hit(Entity e, Vec3 at, double d) {
		}
		List<Hit> hits = new ArrayList<>();
		for (Entity e : level.getEntities(p, new AABB(eye, end).inflate(1), x -> x instanceof LivingEntity l && l.isAlive() && !x.isSpectator())) {
			if (g != null && e instanceof ServerPlayer) continue;
			var at = e.getBoundingBox().inflate(0.08).clip(eye, end);
			if (at.isPresent()) hits.add(new Hit(e, at.get(), eye.distanceTo(at.get())));
		}
		hits.sort(Comparator.comparingDouble(Hit::d));
		double x = (st.upgraded ? Guns.upgrade().damage_x : 1) * (m != null && m.has(Perk.TWIN_SHOT) ? 1.5 : 1);
		int left = Math.max(1, s.pierce);
		for (Hit h : hits) {
			if (left-- <= 0) break;
			if (g != null && h.e instanceof Rotwalker z && z.game() == g) hit(g, p, z, h.at, s, x);
			else if (!(h.e instanceof Rotwalker)) {
				((LivingEntity) h.e).hurtServer(level, level.damageSources().playerAttack(p), (float) (ZombieRules.damageAt(h.d, s, false) * x / 5));
				level.sendParticles(ParticleTypes.CRIT, h.at.x, h.at.y, h.at.z, 6, 0.1, 0.1, 0.1, 0.2);
			}
			if (left <= 0) end = h.at;
		}
		effects(level, p, s, st, eye, look, end, reach);
		if (g != null) {
			g.noise(p.position(), s.sound_range_blocks);
			g.hud(p, m);
		}
	}

	/** Where the round stops: the first solid block, but it goes between window boards and bars. */
	private static Vec3 wall(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
		Vec3 dir = to.subtract(from).normalize(), at = from;
		for (int i = 0; i < 12; i++) {
			BlockHitResult h = level.clip(new ClipContext(at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (h.getType() != HitResult.Type.BLOCK) return to;
			BlockState b = level.getBlockState(h.getBlockPos());
			if (!ZmWindowBlock.is(b) && !(b.getBlock() instanceof IronBarsBlock)) return h.getLocation();
			at = h.getLocation().add(dir.scale(0.55));
			if (at.distanceToSqr(from) >= to.distanceToSqr(from)) return to;
		}
		return at;
	}

	/** The shot seen and heard: smoke at the muzzle (the flash is the model's own), the round's trail, the wall it hits. */
	private static void effects(ServerLevel level, ServerPlayer p, GunSpec s, GunState st, Vec3 eye, Vec3 look, Vec3 end, double reach) {
		Vec3 side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-4 ? Vec3.ZERO : side.normalize();
		Vec3 muzzle = eye.add(look.scale(1.1)).add(side.scale(p.isUsingItem() ? 0.02 : 0.28)).add(0, p.isUsingItem() ? -0.08 : -0.2, 0);
		level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, s.sound.startsWith("silenced") ? 1 : 3, 0.02, 0.02, 0.02, 0.01);
		if (!s.sound.startsWith("silenced")) level.sendParticles(ParticleTypes.SMALL_FLAME, muzzle.x, muzzle.y, muzzle.z, 1, 0.01, 0.01, 0.01, 0.01);
		Vec3 path = end.subtract(muzzle);
		int steps = Math.min(22, 2 + (int) (path.length() * 0.8));
		for (int i = 2; i < steps; i++) {
			Vec3 q = muzzle.add(path.scale(i / (double) steps));
			level.sendParticles(st.upgraded ? TRACE_UP : TRACE, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
		if (eye.distanceTo(end) >= reach - 0.2 && reach < RANGE - 1) {
			BlockState b = level.getBlockState(net.minecraft.core.BlockPos.containing(end.add(look.scale(0.06))));
			if (!b.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, b), end.x, end.y, end.z, 8, 0.05, 0.05, 0.05, 0.1);
			level.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 2, 0.03, 0.03, 0.03, 0.02);
		}
		float v = (float) s.sound_volume;
		switch (s.sound) {
			case "silenced" -> {
				shot(level, p, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.5f, 1.9f);
				shot(level, p, SoundEvents.IRON_TRAPDOOR_CLOSE, 0.35f, 2.0f);
			}
			case "silenced_heavy" -> {
				shot(level, p, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.9f, 0.8f);
				shot(level, p, SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.35f, 2.0f);
				shot(level, p, SoundEvents.GENERIC_EXPLODE.value(), 0.18f, 1.4f);
			}
			case "rifle" -> {
				shot(level, p, SoundEvents.GENERIC_EXPLODE.value(), 0.4f * v, 1.9f);
				shot(level, p, SoundEvents.FIREWORK_ROCKET_BLAST, 1.1f * v, 1.0f);
			}
			case "boom" -> {
				shot(level, p, SoundEvents.GENERIC_EXPLODE.value(), 0.7f * v, 1.5f);
				shot(level, p, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.2f * v, 0.8f);
			}
			case "sniper" -> {
				shot(level, p, SoundEvents.GENERIC_EXPLODE.value(), 1.0f * v, 1.2f);
				shot(level, p, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.8f * v, 1.5f);
				shot(level, p, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, 1.4f * v, 0.6f);
			}
			default -> {
				shot(level, p, SoundEvents.GENERIC_EXPLODE.value(), 0.45f * v, 2.0f);
				shot(level, p, SoundEvents.FIREWORK_ROCKET_BLAST, 1.0f * v, 0.8f);
			}
		}
		if (st.upgraded) shot(level, p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 1.8f);
	}

	private static void shot(ServerLevel level, ServerPlayer p, SoundEvent e, float volume, float pitch) {
		level.playSound(null, p.blockPosition(), e, SoundSource.PLAYERS, volume, pitch * (0.97f + level.getRandom().nextFloat() * 0.06f));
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
		double seconds = (st.slideLocked ? s.reload_empty_s : s.reload_s) * (m != null && m.has(Perk.QUICK_HANDS) ? 0.5 : 1);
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
			GunSpec s = Guns.byId(st.id);
			// Another gun in hand: this one's reload is dropped (the stand-in of a test may hold none at all).
			if (st.reloadLeft > 0 && held != null && !held.id.equals(st.id)) {
				st.reloadLeft = 0;
				continue;
			}
			step(g, st, s, p, held == s ? stack : ItemStack.EMPTY);
		}
	}

	private static void step(ZombieGame g, GunState st, GunSpec s, ServerPlayer p, ItemStack stack) {
		if (st == null) return;
		if (st.refire > 0) st.refire--;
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
