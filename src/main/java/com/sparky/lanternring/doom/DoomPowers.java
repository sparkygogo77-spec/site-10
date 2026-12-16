package com.sparky.lanternring.doom;

import com.sparky.lanternring.WhatsNew;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🎭 DOOMGAME: Doom's four powers, the same as in the sandbox (DOOMTEN, DOOMBEAM), held by the server for every caster
 * (a player in the suit, or the Doom boss), and drawn by every client from the Cast and Fx messages:
 * <ul>
 * <li>Gauntlet: one green beam from the right hand; where it lands the ground is cut into a ravine (DoomCut).</li>
 * <li>Twin: a beam from each hand. J, 16 Dec: "slightly offset but always landing right next to eachother", so they
 * never meet in one point: each is aimed TWIN_GAP apart across the aim, and the ravine is wider and deeper.</li>
 * <li>Sphere: hold to grow a ball of energy between the hands, let go to throw it; it bursts into a crater.</li>
 * <li>Nova: hold to gather, let go: a ring of force round him that throws everything back and bowls the ground.</li>
 * </ul>
 * While any of them is held the rune circles turn at his hands and lightning jumps from them to what is near.
 * Light blocks follow the beam's landing point and his hands, so the world around it is lit for everyone.
 */
public final class DoomPowers {
	public enum Power {
		GAUNTLET, TWIN, SPHERE, NOVA;

		public Power next() {
			return values()[(ordinal() + 1) % values().length];
		}

		public boolean beam() {
			return this == GAUNTLET || this == TWIN;
		}
	}

	/** Ticks of the runes opening before a beam fires (the tell, for players a short one). */
	public static final int SPIN_UP = 6;

	public static final class Cast {
		final LivingEntity who;
		final Power power;
		final boolean cuts;
		final @Nullable Supplier<Vec3> aim;
		int held;
		boolean released;
		float charge;
		long nextBolt;
		@Nullable BlockPos lightA, lightB, lightHand;
		Vec3 a = Vec3.ZERO, b = Vec3.ZERO;

		Cast(LivingEntity who, Power power, boolean cuts, @Nullable Supplier<Vec3> aim) {
			this.who = who;
			this.power = power;
			this.cuts = cuts;
			this.aim = aim;
		}
	}

	private static final class Sphere {
		final ServerLevel level;
		final LivingEntity owner;
		final float scale;
		final boolean cuts;
		Vec3 pos, vel;
		int age;

		Sphere(ServerLevel level, LivingEntity owner, Vec3 pos, Vec3 vel, float scale, boolean cuts) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.vel = vel;
			this.scale = scale;
			this.cuts = cuts;
		}
	}

	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	private static final Map<UUID, Power> CHOSEN = new HashMap<>();
	private static final List<Sphere> SPHERES = new ArrayList<>();

	private DoomPowers() {
	}

	public static int power(Player p) {
		return CHOSEN.getOrDefault(p.getUUID(), Power.GAUNTLET).ordinal();
	}

	public static Power chosen(Player p) {
		return CHOSEN.getOrDefault(p.getUUID(), Power.GAUNTLET);
	}

	public static void choose(Player p, Power power) {
		CHOSEN.put(p.getUUID(), power);
	}

	public static @Nullable Cast casting(LivingEntity e) {
		return CASTS.get(e.getUUID());
	}

	// ---- input ---------------------------------------------------------------------------------------------------------

	static void input(ServerPlayer p, DoomNet.Input in) {
		switch (in.action()) {
			case DoomNet.Input.MASK -> DoomSuit.toggle(p);
			case DoomNet.Input.NEXT -> {
				Power n = chosen(p).next();
				CHOSEN.put(p.getUUID(), n);
				p.sendOverlayMessage(Component.translatable("doom.lanternring.power", Component.translatable("doom.lanternring.power." + n.name().toLowerCase())));
				p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.5f, 1.4f + n.ordinal() * 0.15f);
				DoomNet.around(p.level(), p.position(), new DoomNet.Suit(p.getId(), DoomSuit.on(p), suitSince(p), n.ordinal()));
			}
			case DoomNet.Input.PRESS -> {
				if (!DoomSuit.ready(p)) {
					p.sendOverlayMessage(Component.translatable(DoomSuit.on(p) ? "doom.lanternring.spreading" : "doom.lanternring.no_suit"));
					return;
				}
				begin(p, chosen(p), true, null);
			}
			case DoomNet.Input.BEAM -> {
				if (DoomSuit.ready(p)) begin(p, Power.GAUNTLET, true, null);
			}
			case DoomNet.Input.RELEASE -> release(p);
			default -> {
			}
		}
	}

	private static long suitSince(ServerPlayer p) {
		return p.level().getGameTime() - DoomTuning.SPREAD.ticks() - 1;
	}

	/** Starts a power (a player's key, the boss's brain, a test). aim: where to look instead of the caster's view. */
	public static Cast begin(LivingEntity who, Power power, boolean cuts, @Nullable Supplier<Vec3> aim) {
		Cast old = CASTS.get(who.getUUID());
		// A sphere let go this tick is thrown before the next power takes the hands (the boss's volley).
		if (old != null && old.released && old.power == Power.SPHERE) sphereCharge(old);
		stopLights(old);
		Cast c = new Cast(who, power, cuts, aim);
		CASTS.put(who.getUUID(), c);
		ServerLevel level = (ServerLevel) who.level();
		Vec3 h = hand(who, true, look(c));
		play(level, h, power.beam() ? SoundEvents.BEACON_ACTIVATE : SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.4f, power.beam() ? 1.5f : 0.8f);
		play(level, h, SoundEvents.ILLUSIONER_PREPARE_MIRROR, 0.9f, 1.3f);
		if (who instanceof ServerPlayer sp) WhatsNew.done(sp, "doom." + power.name().toLowerCase());
		return c;
	}

	public static void release(LivingEntity who) {
		Cast c = CASTS.get(who.getUUID());
		if (c != null) c.released = true;
	}

	public static void stop(LivingEntity who) {
		Cast c = CASTS.remove(who.getUUID());
		if (c != null && c.released && c.power == Power.SPHERE) sphereCharge(c);
		if (c != null) end(c);
	}

	private static void end(Cast c) {
		stopLights(c);
		if (c.who.level() instanceof ServerLevel level) {
			DoomNet.around(level, c.who.position(), new DoomNet.Cast(c.who.getId(), c.power.ordinal(), 0, 0, c.a, c.b));
			if (c.power.beam()) play(level, c.who.getEyePosition(), SoundEvents.BEACON_DEACTIVATE, 1.1f, 1.4f);
		}
	}

	// ---- every tick ----------------------------------------------------------------------------------------------------

	static void tick(MinecraftServer server) {
		for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext(); ) {
			Cast c = it.next();
			if (!c.who.isAlive() || c.who.isRemoved() || (c.who instanceof Player p && !(DoomSuit.ready(p)))) {
				it.remove();
				end(c);
				continue;
			}
			c.held++;
			boolean done = switch (c.power) {
				case GAUNTLET, TWIN -> beam(c);
				case SPHERE -> sphereCharge(c);
				case NOVA -> novaCharge(c);
			};
			bolts(c);
			if (done) {
				it.remove();
				end(c);
			}
		}
		for (Iterator<Sphere> it = SPHERES.iterator(); it.hasNext(); ) if (fly(it.next())) it.remove();
		DoomHurl.tick();
	}

	/** The look a cast fires along. */
	static Vec3 look(Cast c) {
		if (c.aim != null) {
			Vec3 to = c.aim.get().subtract(c.who.getEyePosition());
			if (to.lengthSqr() > 1e-6) return to.normalize();
		}
		return c.who.getViewVector(1f);
	}

	/** Where a hand is, in the world: in front of the shoulder, a little low, the way he looks. */
	public static Vec3 hand(LivingEntity e, boolean right, Vec3 look) {
		Vec3 side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
		double scale = e.getBbHeight() / 1.8;
		return e.getEyePosition().add(look.scale(0.55 * scale)).add(side.scale((right ? 0.36 : -0.36) * scale)).add(0, -0.38 * scale, 0);
	}

	/** Where a ray from a point lands on a block, or its full reach. */
	static BlockHitResult ray(ServerLevel level, Entity who, Vec3 from, Vec3 dir, double reach) {
		return level.clip(new ClipContext(from, from.add(dir.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
	}

	/** The two landing points of the twin beams: TWIN_GAP apart across the aim, never one point (J, 16 Dec). */
	public static Vec3[] twinEnds(Vec3 hit, Vec3 look, double gap) {
		Vec3 side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
		return new Vec3[] {hit.add(side.scale(-gap / 2)), hit.add(side.scale(gap / 2))};
	}

	private static boolean beam(Cast c) {
		if (c.released) return true;
		ServerLevel level = (ServerLevel) c.who.level();
		Vec3 look = look(c);
		double reach = DoomTuning.RANGE.get();
		Vec3 eye = c.who.getEyePosition();
		BlockHitResult aim = ray(level, c.who, eye, look, reach);
		Vec3 hit = aim.getLocation();
		boolean landed = aim.getType() == HitResult.Type.BLOCK;
		boolean firing = c.held >= SPIN_UP;
		c.charge = Math.min(1f, c.held / (float) SPIN_UP);
		if (c.power == Power.TWIN) {
			Vec3[] ends = twinEnds(hit, look, DoomTuning.TWIN_GAP.get());
			Vec3 hl = hand(c.who, false, look), hr = hand(c.who, true, look);
			c.a = land(level, c.who, hl, ends[0], reach);
			c.b = land(level, c.who, hr, ends[1], reach);
		} else {
			c.a = hit;
			c.b = hit;
		}
		DoomNet.around(level, eye, new DoomNet.Cast(c.who.getId(), c.power.ordinal(), firing ? 2 : 1, c.charge, c.a, c.b));
		if (!firing) return false;
		if (c.held == SPIN_UP) {
			play(level, eye, SoundEvents.WARDEN_SONIC_BOOM, 0.7f, 1.7f);
			play(level, hit, SoundEvents.GENERIC_EXPLODE.value(), 0.6f, 1.6f);
		}
		if (c.held % 20 == 0) play(level, eye, SoundEvents.BEACON_AMBIENT, 2.0f, 1.8f);
		if (c.held % 7 == 0) play(level, hit, SoundEvents.FIRE_EXTINGUISH, 0.9f, 0.6f);
		if (landed && c.cuts) {
			int w = DoomTuning.CUT_WIDTH.i(), d = DoomTuning.CUT_DEPTH.i();
			if (c.power == Power.TWIN) {
				w += DoomTuning.TWIN_WIDER.i() + (int) Math.round(DoomTuning.TWIN_GAP.get());
				d = (int) Math.round(d * DoomTuning.TWIN_DEEPER.get());
			}
			DoomCut.cut(level, hit.subtract(look.scale(0.05)), look, w, d, c.who instanceof Player ? c.who : null);
		}
		if (landed) {
			BlockState at = level.getBlockState(aim.getBlockPos());
			if (!at.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, at), hit.x, hit.y, hit.z, 5, 0.4, 0.2, 0.4, 0.15);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, hit.x, hit.y + 0.3, hit.z, 2, 0.3, 0.2, 0.3, 0.03);
		}
		// The twin's first beam leaves the left hand, its second the right; the gauntlet is the right hand's.
		burnAlong(level, c, hand(c.who, c.power != Power.TWIN, look), c.a, look);
		if (c.power == Power.TWIN) burnAlong(level, c, hand(c.who, true, look), c.b, look);
		lights(level, c, look);
		return false;
	}

	/** Where a beam from a hand toward an end really lands (a wall in between stops it). */
	private static Vec3 land(ServerLevel level, Entity who, Vec3 from, Vec3 toward, double reach) {
		Vec3 d = toward.subtract(from);
		if (d.lengthSqr() < 1e-6) return toward;
		return ray(level, who, from, d.normalize(), reach + 2).getLocation();
	}

	/**
	 * What the beam meets, every tick (J, 16 Dec): while it is still forming the nearest thing on it is thrown along it
	 * (DoomHurl); a player flying is thrown at any time; a creature is cut in two; anything else burns (every fifth tick).
	 */
	private static void burnAlong(ServerLevel level, Cast c, Vec3 from, Vec3 to, Vec3 look) {
		double dmg = DoomTuning.BEAM_DAMAGE.get() * damageScale(c);
		boolean forming = c.held - SPIN_UP < DoomTuning.FORM.i();
		AABB box = new AABB(from, to).inflate(0.8);
		LivingEntity nearest = null;
		double near = Double.MAX_VALUE;
		List<LivingEntity> on = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != c.who && e.isAlive() && !e.isSpectator())) {
			if (e.getBoundingBox().inflate(0.4).clip(from, to).isEmpty() && !e.getBoundingBox().inflate(0.4).contains(to)) continue;
			if (c.who instanceof Player cp && e instanceof Player tp && !cp.canHarmPlayer(tp)) continue;
			if (e instanceof Player tp && (tp.isCreative() && !tp.getAbilities().flying)) continue;
			on.add(e);
			double d = e.position().distanceToSqr(from);
			if (d < near) {
				near = d;
				nearest = e;
			}
		}
		Vec3 dir = to.subtract(from);
		dir = dir.lengthSqr() < 1e-6 ? look : dir.normalize();
		for (LivingEntity e : on) {
			if (DoomHurl.flying(e) || forming && e == nearest || DoomHurl.airborne(e)) DoomHurl.hurl(level, c.who, e, dir);
			else if (DoomHurl.cuts(e)) DoomHurl.slice(level, c.who, e, dir);
			else if (c.held % 5 == 0) {
				e.hurtServer(level, source(level, c.who), (float) dmg);
				e.igniteForSeconds(3);
			}
		}
	}

	static double damageScale(Cast c) {
		return c.who instanceof DoomBoss ? DoomTuning.BOSS_DAMAGE.get() : 1;
	}

	static DamageSource source(ServerLevel level, LivingEntity who) {
		return who instanceof Player p ? level.damageSources().playerAttack(p) : level.damageSources().indirectMagic(who, who);
	}

	private static boolean sphereCharge(Cast c) {
		ServerLevel level = (ServerLevel) c.who.level();
		Vec3 look = look(c);
		c.charge = Math.min(1f, c.held / (float) DoomTuning.SPHERE_CHARGE.ticks());
		Vec3 mid = hand(c.who, true, look).add(hand(c.who, false, look)).scale(0.5).add(look.scale(0.25));
		c.a = mid;
		c.b = mid;
		DoomNet.around(level, mid, new DoomNet.Cast(c.who.getId(), c.power.ordinal(), 1, c.charge, mid, mid));
		if (c.held % 6 == 0) play(level, mid, SoundEvents.BEACON_AMBIENT, 0.8f, 0.8f + c.charge);
		if (!c.released) return false;
		if (c.charge >= 0.2f) {
			Vec3 v = look.scale(DoomTuning.SPHERE_SPEED.get());
			SPHERES.add(new Sphere(level, c.who, mid, v, 0.4f + 0.6f * c.charge, c.cuts));
			play(level, mid, SoundEvents.WARDEN_SONIC_BOOM, 0.8f, 1.9f);
			play(level, mid, SoundEvents.BLAZE_SHOOT, 1f, 0.6f);
		}
		return true;
	}

	/** One tick of a thrown sphere; true when it has burst. */
	private static boolean fly(Sphere s) {
		s.age++;
		Vec3 to = s.pos.add(s.vel);
		BlockHitResult hit = s.level.clip(new ClipContext(s.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, s.owner));
		Vec3 end = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : to;
		LivingEntity mob = null;
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(s.pos, end).inflate(0.6 * s.scale + 0.3), e -> e != s.owner && e.isAlive() && !e.isSpectator())) {
			if (e.getBoundingBox().inflate(0.6 * s.scale).clip(s.pos, end).isPresent()) {
				mob = e;
				break;
			}
		}
		s.pos = end;
		DoomNet.around(s.level, s.pos, new DoomNet.Fx(DoomNet.Fx.SPHERE, s.owner.getId(), s.pos, s.vel, s.scale));
		s.level.sendParticles(new DustParticleOptions(0x6CFF96, 1.4f), s.pos.x, s.pos.y, s.pos.z, 3, 0.2, 0.2, 0.2, 0);
		if (hit.getType() == HitResult.Type.BLOCK || mob != null || s.age > 100) {
			burst(s.level, s.owner, s.pos, DoomTuning.SPHERE_RADIUS.get() * s.scale, DoomTuning.SPHERE_DAMAGE.get() * s.scale, s.cuts, false);
			return true;
		}
		return false;
	}

	private static boolean novaCharge(Cast c) {
		ServerLevel level = (ServerLevel) c.who.level();
		c.charge = Math.min(1f, c.held / (float) DoomTuning.NOVA_CHARGE.ticks());
		Vec3 at = c.who.position().add(0, c.who.getBbHeight() * 0.55, 0);
		c.a = at;
		c.b = at;
		DoomNet.around(level, at, new DoomNet.Cast(c.who.getId(), c.power.ordinal(), 1, c.charge, at, at));
		if (c.held % 5 == 0) {
			play(level, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.7f, 0.6f + c.charge);
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 12, 2.5 * (1 - c.charge) + 0.4, 1, 2.5 * (1 - c.charge) + 0.4, 0.05);
		}
		if (!c.released) return false;
		if (c.charge >= 0.25f) {
			double r = DoomTuning.NOVA_RADIUS.get() * (0.5 + 0.5 * c.charge);
			nova(level, c.who, c.who.position(), r, DoomTuning.NOVA_DAMAGE.get() * c.charge * damageScale(c), c.cuts);
		}
		return true;
	}

	/** The nova: everything near is thrown back and hurt, a shallow bowl is torn out, loose blocks fly. */
	public static void nova(ServerLevel level, LivingEntity who, Vec3 at, double r, double dmg, boolean cuts) {
		DoomNet.around(level, at, new DoomNet.Fx(DoomNet.Fx.NOVA, who.getId(), at, at, (float) r));
		play(level, at, SoundEvents.WARDEN_SONIC_BOOM, 2.5f, 0.7f);
		play(level, at, SoundEvents.GENERIC_EXPLODE.value(), 2.5f, 0.6f);
		play(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.5f, 1.4f);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> e != who && e.isAlive() && !e.isSpectator())) {
			Vec3 d = e.position().subtract(at);
			double dist = d.length();
			if (dist > r) continue;
			double k = 1 - dist / r;
			Vec3 push = new Vec3(d.x, 0, d.z);
			push = push.lengthSqr() < 1e-4 ? new Vec3(0, 0, 0) : push.normalize().scale(DoomTuning.NOVA_PUSH.get() * k);
			e.hurtServer(level, source(level, who), (float) (dmg * (0.35 + 0.65 * k)));
			e.push(push.x, 0.5 + 0.6 * k, push.z);
			e.needsSync = true;
		}
		if (cuts) bowl(level, who, BlockPos.containing(at).below(), r * 0.6, 2.5, true);
	}

	/** The sphere's burst: a round crater, things near it hurt by how near. */
	public static void burst(ServerLevel level, LivingEntity owner, Vec3 at, double r, double dmg, boolean cuts, boolean quiet) {
		DoomNet.around(level, at, new DoomNet.Fx(DoomNet.Fx.SPHERE_BURST, owner.getId(), at, at, (float) r));
		play(level, at, SoundEvents.GENERIC_EXPLODE.value(), 3f, 0.7f);
		play(level, at, SoundEvents.WARDEN_SONIC_BOOM, 1.4f, 1.3f);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r * 1.5), e -> e != owner && e.isAlive() && !e.isSpectator())) {
			double k = 1 - Math.min(1, e.position().distanceTo(at) / (r * 1.5));
			if (k <= 0) continue;
			e.hurtServer(level, source(level, owner), (float) (dmg * k * (owner instanceof DoomBoss ? DoomTuning.BOSS_DAMAGE.get() : 1)));
			Vec3 d = e.position().subtract(at).normalize().scale(1.2 * k);
			e.push(d.x, 0.4 * k + 0.2, d.z);
			e.needsSync = true;
		}
		if (cuts) bowl(level, owner, BlockPos.containing(at), r, r, false);
	}

	/** Cuts a ball (or a flattened bowl) of blocks; one in five full blocks near the top is thrown out instead. */
	private static void bowl(ServerLevel level, LivingEntity owner, BlockPos c, double r, double depth, boolean flat) {
		int R = (int) Math.ceil(r);
		int flung = 0;
		Entity check = owner instanceof Player ? owner : null;
		for (int x = -R; x <= R; x++) {
			for (int z = -R; z <= R; z++) {
				for (int y = -(int) Math.ceil(depth); y <= R; y++) {
					double dy = flat ? y * (r / depth) : y;
					if (x * x + dy * dy + z * z > r * r) continue;
					BlockPos p = c.offset(x, y, z);
					BlockState s = level.getBlockState(p);
					if (!DoomCut.cuttable(level, p, s, check)) continue;
					if (flung < 40 && DoomTuning.LOOSE.on() && level.getRandom().nextInt(5) == 0 && s.isCollisionShapeFullBlock(level, p)
							&& level.getBlockState(p.above()).isAir()) {
						FallingBlockEntity f = FallingBlockEntity.fall(level, p, s);
						f.disableDrop();
						Vec3 out = new Vec3(x, 0, z);
						out = out.lengthSqr() < 1e-3 ? new Vec3(0, 0, 0) : out.normalize();
						f.setDeltaMovement(out.x * (0.4 + level.getRandom().nextDouble() * 0.5), 0.6 + level.getRandom().nextDouble() * 0.6, out.z * (0.4 + level.getRandom().nextDouble() * 0.5));
						f.needsSync = true;
						flung++;
						continue;
					}
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					DoomCut.cutCount++;
				}
			}
		}
	}

	/** Rune lightning: while a power is held, every so often a bolt from a hand to the nearest creature in reach. */
	/**
	 * Who the rune lightning goes for on its own: a player's strikes hostile creatures and whoever is fighting him, never
	 * a friend, a pet or a villager standing near; the boss's strikes players.
	 */
	static boolean boltMayStrike(LivingEntity caster, LivingEntity e) {
		if (caster instanceof Player me) {
			if (e instanceof Player other && !me.canHarmPlayer(other)) return false;
			return e instanceof net.minecraft.world.entity.monster.Enemy || e == me.getLastHurtByMob() || e == me.getLastHurtMob();
		}
		return e instanceof Player p && !p.isCreative();
	}

	private static void bolts(Cast c) {
		ServerLevel level = (ServerLevel) c.who.level();
		long now = level.getGameTime();
		if (now < c.nextBolt || c.held < 3) return;
		c.nextBolt = now + DoomTuning.BOLT_EVERY.ticks();
		Vec3 look = look(c);
		boolean right = level.getRandom().nextBoolean();
		Vec3 from = hand(c.who, right, look);
		double reach = DoomTuning.BOLT_REACH.get();
		LivingEntity best = null;
		double bd = reach * reach;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, c.who.getBoundingBox().inflate(reach), e -> e != c.who && e.isAlive() && !e.isSpectator())) {
			if (!boltMayStrike(c.who, e)) continue;
			double d = e.distanceToSqr(from);
			if (d < bd) {
				bd = d;
				best = e;
			}
		}
		Vec3 to;
		if (best != null) {
			to = best.position().add(0, best.getBbHeight() * 0.6, 0);
			best.hurtServer(level, level.damageSources().lightningBolt(), (float) (DoomTuning.BOLT_DAMAGE.get() * damageScale(c)));
		} else {
			// Nothing near: it strikes the ground somewhere in front.
			double a = level.getRandom().nextDouble() * Math.PI * 2;
			Vec3 probe = from.add(look.scale(3)).add(Math.cos(a) * 3, 0, Math.sin(a) * 3);
			to = ray(level, c.who, probe.add(0, 2, 0), new Vec3(0, -1, 0), 8).getLocation();
		}
		DoomNet.around(level, from, new DoomNet.Fx(DoomNet.Fx.BOLT, c.who.getId(), from, to, right ? 1 : 0));
		play(level, to, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.5f, 1.6f + level.getRandom().nextFloat() * 0.3f);
	}

	// ---- light that everyone sees: light blocks at the landing point and the hands -------------------------------------

	private static void lights(ServerLevel level, Cast c, Vec3 look) {
		int lv = DoomTuning.LIGHT.i();
		if (lv <= 0) return;
		c.lightA = move(level, c.lightA, BlockPos.containing(c.a.subtract(look.scale(0.7))), lv);
		if (c.power == Power.TWIN) c.lightB = move(level, c.lightB, BlockPos.containing(c.b.subtract(look.scale(0.7))), lv);
		c.lightHand = move(level, c.lightHand, BlockPos.containing(hand(c.who, true, look).add(look.scale(0.6))), Math.max(1, lv - 3));
	}

	private static @Nullable BlockPos move(ServerLevel level, @Nullable BlockPos old, BlockPos want, int lv) {
		if (want.equals(old)) return old;
		clearLight(level, old);
		BlockState s = level.getBlockState(want);
		if (!s.isAir()) return null;
		level.setBlock(want, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lv), Block.UPDATE_CLIENTS);
		return want.immutable();
	}

	private static void clearLight(ServerLevel level, @Nullable BlockPos p) {
		if (p != null && level.getBlockState(p).is(Blocks.LIGHT)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	private static void stopLights(@Nullable Cast c) {
		if (c == null || !(c.who.level() instanceof ServerLevel level)) return;
		clearLight(level, c.lightA);
		clearLight(level, c.lightB);
		clearLight(level, c.lightHand);
		c.lightA = c.lightB = c.lightHand = null;
	}

	static void play(ServerLevel level, Vec3 at, SoundEvent s, float vol, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, vol, pitch);
	}

	static void clear() {
		DoomHurl.clear();
		for (Cast c : CASTS.values()) stopLights(c);
		CASTS.clear();
		CHOSEN.clear();
		SPHERES.clear();
	}

	/** Whether the twin's two landing points are apart and side by side (the test's check, J's 16 Dec note). */
	public static double gap(Cast c) {
		return c.a.distanceTo(c.b);
	}

	public static Vec3 endA(Cast c) {
		return c.a;
	}

	public static Vec3 endB(Cast c) {
		return c.b;
	}

	public static int held(Cast c) {
		return c.held;
	}

	static float clampCharge(float f) {
		return Mth.clamp(f, 0f, 1f);
	}
}
