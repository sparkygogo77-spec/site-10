package com.sparky.lanternring.gunplay;

import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGame;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY (J, 16 Dec: "create grenades for me and sticky bombs"): a thrown frag, smoke, flash or sticky bomb. The server moves
 * it (gravity, air, bounces that lose speed, a roll that stops) and every client draws it where the server says, spinning as it
 * flies. A frag's fuse starts when its pin is pulled in the hand (cooking: {@link GrenadeItem}); the others start on the throw; a
 * sticky bomb sticks to the first block or body it meets, rides with it, beeps faster, then goes off.
 * <ul>
 * <li>Frag: a blast that throws bodies (no crater), and 36 pieces of shrapnel that fly as real rounds: they wound what they hit
 * and cut holes in blocks (🩸 BULLETWOUND, 🕳 BLOCKHOLES).</li>
 * <li>Sticky: a bigger blast that breaks blocks (not in a zombies game), plus 24 pieces.</li>
 * <li>Smoke: a cloud that grows to 5 blocks for 20 s; mobs lose anyone inside it.</li>
 * <li>Flash: a bang and a white flash: everyone looking its way is blinded for up to 3 s (their screen), mobs near are dazed.</li>
 * </ul>
 */
public class Grenade extends Entity {
	public static final int FRAG = 0, SMOKE = 1, FLASH = 2, STICKY = 3;
	public static final String[] KINDS = {"frag", "smoke", "flash", "sticky"};
	/** Ticks a fuse lasts from the pin (frag, flash, smoke) or from sticking (sticky). */
	public static final int[] FUSE = {70, 40, 36, 50};
	private static final double GRAVITY = 0.05, DRAG = 0.99;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Grenade.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> LEFT = SynchedEntityData.defineId(Grenade.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> STUCK = SynchedEntityData.defineId(Grenade.class, EntityDataSerializers.BOOLEAN);

	private UUID owner;
	private Entity on;
	private Vec3 onOffset = Vec3.ZERO;
	private int still;
	/** Client: how far it has turned, for the spin. */
	public float spin, spinO;

	public Grenade(EntityType<? extends Grenade> type, Level level) {
		super(type, level);
	}

	public static Grenade thrown(ServerPlayer by, int kind, int fuse, double power) {
		Grenade g = new Grenade(Gunplay.GRENADE, by.level());
		Vec3 look = by.getLookAngle();
		Vec3 at = by.getEyePosition().add(look.scale(0.4)).add(0, -0.15, 0);
		g.setPos(at.x, at.y, at.z);
		g.setDeltaMovement(throwVelocity(look, by.getDeltaMovement(), power));
		g.kind(kind);
		g.entityData.set(LEFT, fuse);
		g.owner = by.getUUID();
		return g;
	}

	/** How it leaves the hand: along the look, a little up, plus how you move (the client's arc uses the same). */
	public static Vec3 throwVelocity(Vec3 look, Vec3 moving, double power) {
		return look.scale(power).add(0, 0.12, 0).add(moving.x, Math.max(0, moving.y) * 0.5, moving.z);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(KIND, FRAG);
		b.define(LEFT, 60);
		b.define(STUCK, false);
	}

	public int kind() {
		return entityData.get(KIND);
	}

	public void kind(int k) {
		entityData.set(KIND, k);
	}

	public int left() {
		return entityData.get(LEFT);
	}

	public boolean stuck() {
		return entityData.get(STUCK);
	}

	private ServerPlayer owner() {
		return owner != null && level() instanceof ServerLevel l && l.getPlayerByUUID(owner) instanceof ServerPlayer p ? p : null;
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			spinO = spin;
			double v = getDeltaMovement().length();
			if (!stuck() && v > 0.02) spin += (float) (v * 90);
			// A sticky bomb's light and the frag's fizz are drawn by the renderer; a trail here.
			if (kind() == SMOKE && left() < 0 && tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.1, getZ(), 0, 0.05, 0);
			return;
		}
		ServerLevel level = (ServerLevel) level();
		int left = left() - 1;
		if (kind() != STICKY || stuck()) entityData.set(LEFT, left);
		if (kind() == STICKY && stuck() && left > 0 && left % Math.max(2, left / 5) == 0) sound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, 1.6f + (FUSE[STICKY] - left) / 60f);
		if (kind() == FRAG && left > 0 && left % 20 == 0) sound(SoundEvents.STONE_BUTTON_CLICK_ON, 0.3f, 2f);
		if (left <= 0 && kind() != SMOKE) {
			go(level);
			return;
		}
		if (kind() == SMOKE && left == 0) {
			Clouds.smoke(level, position());
			sound(SoundEvents.FIRE_EXTINGUISH, 1.2f, 0.6f);
		}
		if (kind() == SMOKE && left < -400) {
			discard();
			return;
		}
		if (on != null) {
			if (on.isRemoved() || !on.isAlive()) {
				// What it was on is gone: it falls.
				on = null;
				entityData.set(STUCK, false);
			} else {
				Vec3 at = on.position().add(onOffset);
				setPos(at.x, at.y, at.z);
				setDeltaMovement(Vec3.ZERO);
				return;
			}
		}
		if (stuck()) return;
		fly(level);
	}

	private void fly(ServerLevel level) {
		Vec3 v = getDeltaMovement().add(0, -GRAVITY, 0).scale(isInWater() ? 0.8 : DRAG);
		Vec3 from = position(), to = from.add(v);
		// A body first: a sticky bomb sticks to it, the others bounce off.
		Entity body = null;
		double best = Double.MAX_VALUE;
		Vec3 bodyAt = null;
		for (Entity e : level.getEntities(this, new AABB(from, to).inflate(0.3), x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator() && (tickCount > 4 || !x.getUUID().equals(owner)))) {
			var hit = e.getBoundingBox().inflate(0.12).clip(from, to);
			if (hit.isPresent() && hit.get().distanceTo(from) < best) {
				best = hit.get().distanceTo(from);
				body = e;
				bodyAt = hit.get();
			}
		}
		BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		boolean solid = wall.getType() == HitResult.Type.BLOCK;
		if (body != null && (!solid || best < wall.getLocation().distanceTo(from))) {
			if (kind() == STICKY) {
				stick(bodyAt, body);
				return;
			}
			body.hurtServer(level, level.damageSources().thrown(this, owner()), 1);
			sound(SoundEvents.ARMADILLO_SCUTE_DROP, 0.8f, 1.4f);
			setPos(bodyAt.x, bodyAt.y, bodyAt.z);
			setDeltaMovement(v.scale(-0.25).add(0, 0.1, 0));
			needsSync = true;
			return;
		}
		if (solid) {
			Vec3 at = wall.getLocation();
			Direction face = wall.getDirection();
			if (kind() == STICKY) {
				stick(at.add(face.getStepX() * 0.06, face.getStepY() * 0.06, face.getStepZ() * 0.06), null);
				return;
			}
			// Bounce: what goes into the face comes back at 35%, what slides along it keeps 70%.
			Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
			double into = v.dot(n);
			Vec3 along = v.subtract(n.scale(into));
			Vec3 out = along.scale(0.7).subtract(n.scale(into * 0.35));
			if (Math.abs(into) > 0.08) sound(kind() == FRAG ? SoundEvents.CHAIN_PLACE : SoundEvents.LANTERN_PLACE, (float) Math.min(1, Math.abs(into) * 2), kind() == FRAG ? 1.5f : 1.8f);
			Vec3 rest = at.add(n.scale(0.06));
			setPos(rest.x, rest.y, rest.z);
			if (face == Direction.UP && out.lengthSqr() < 0.004) {
				out = Vec3.ZERO;
				still++;
			}
			setDeltaMovement(out);
			needsSync = true;
			return;
		}
		setPos(to.x, to.y, to.z);
		setDeltaMovement(v);
	}

	private void stick(Vec3 at, Entity e) {
		setPos(at.x, at.y, at.z);
		setDeltaMovement(Vec3.ZERO);
		entityData.set(STUCK, true);
		entityData.set(LEFT, FUSE[STICKY]);
		on = e;
		if (e != null) onOffset = at.subtract(e.position());
		sound(SoundEvents.SLIME_BLOCK_PLACE, 1f, 1.2f);
		sound(SoundEvents.HONEY_BLOCK_SLIDE, 0.8f, 1.5f);
		needsSync = true;
	}

	private void sound(SoundEvent e, float v, float pitch) {
		level().playSound(null, getX(), getY(), getZ(), e, SoundSource.PLAYERS, v, pitch);
	}

	/** It goes off. */
	void go(ServerLevel level) {
		Vec3 at = position().add(0, 0.15, 0);
		ServerPlayer by = owner();
		boolean game = by != null && ZombieGame.of(by) != null;
		switch (kind()) {
			case FRAG -> {
				level.explode(this, level.damageSources().explosion(this, by), null, at, 2.6f, false, Level.ExplosionInteraction.NONE);
				shrapnel(level, by, at, 36);
			}
			case STICKY -> {
				level.explode(this, level.damageSources().explosion(this, by), null, at, 3.2f, false, game ? Level.ExplosionInteraction.NONE : Level.ExplosionInteraction.TNT);
				shrapnel(level, by, at, 24);
			}
			case FLASH -> flash(level, at);
			default -> {
			}
		}
		discard();
	}

	/** Pieces flying out as real rounds: what they hit is wounded, blocks get holes. */
	public static void shrapnel(ServerLevel level, ServerPlayer by, Vec3 at, int n) {
		GunSpec piece = Guns.byId("five_seven").copy();
		piece.id = "shrapnel";
		piece.speed = 260;
		piece.punch = 0.55;
		piece.damage = 34;
		piece.damage_min = 10;
		piece.falloff_start_blocks = 2;
		piece.falloff_end_blocks = 10;
		piece.pierce = 1;
		var r = level.getRandom();
		for (int i = 0; i < n; i++) {
			// Evenly round the ball, a little more along the ground than up.
			double y = -0.6 + 1.4 * (i + 0.5) / n, a = i * 2.39996;
			double rr = Math.sqrt(Math.max(0, 1 - y * y));
			Vec3 dir = new Vec3(Math.cos(a) * rr, y * 0.7, Math.sin(a) * rr).add((r.nextDouble() - 0.5) * 0.15, 0, (r.nextDouble() - 0.5) * 0.15);
			Ballistics.fire(level, by, piece, false, 1, at, dir);
		}
	}

	private void flash(ServerLevel level, Vec3 at) {
		level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), at.x, at.y, at.z, 3, 0.1, 0.1, 0.1, 0);
		level.sendParticles(new DustParticleOptions(0xFFFFFF, 2f), at.x, at.y, at.z, 40, 0.6, 0.6, 0.6, 0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 2.5f, 1.8f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 2f, 1.2f);
		for (Player p : level.players()) {
			double d = p.getEyePosition().distanceTo(at);
			if (d > 24 || p.isSpectator() || !sees(level, p, at)) continue;
			Vec3 to = at.subtract(p.getEyePosition()).normalize();
			double facing = Math.max(0.15, p.getLookAngle().dot(to)), near = 1 - d / 24;
			float s = (float) Math.min(1, near * (0.35 + 0.9 * facing) * 1.3);
			if (p instanceof ServerPlayer sp) GunplayNet.flash(sp, s);
		}
		for (Entity e : level.getEntities(this, new AABB(at, at).inflate(14), x -> x instanceof Mob)) {
			if (!sees(level, e, at)) continue;
			Mob m = (Mob) e;
			m.setTarget(null);
			m.getNavigation().stop();
			m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 70, 4));
			m.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 70, 0));
		}
	}

	private static boolean sees(ServerLevel level, Entity e, Vec3 at) {
		return level.clip(new ClipContext(e.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 64 * 64;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		kind(in.getIntOr("kind", FRAG));
		entityData.set(LEFT, in.getIntOr("left", 40));
		entityData.set(STUCK, in.getBooleanOr("stuck", false));
		owner = in.getString("owner").map(UUID::fromString).orElse(null);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putInt("kind", kind());
		out.putInt("left", left());
		out.putBoolean("stuck", stuck());
		if (owner != null) out.putString("owner", owner.toString());
	}

	/* ---------------- smoke clouds ---------------- */

	/** The smoke grenades' clouds: server particles everyone sees, and mobs lose whoever is inside. */
	public static final class Clouds {
		private record Cloud(ServerLevel level, Vec3 at, long born) {
		}

		private static final List<Cloud> ALL = new ArrayList<>();

		private Clouds() {
		}

		static void smoke(ServerLevel level, Vec3 at) {
			ALL.add(new Cloud(level, at, level.getGameTime()));
		}

		/** Whether a point is inside any smoke now (the tests' word too). */
		public static boolean inSmoke(Level level, Vec3 p) {
			for (Cloud c : ALL) if (c.level == level && p.distanceTo(c.at) < radius(c)) return true;
			return false;
		}

		private static double radius(Cloud c) {
			double age = c.level.getGameTime() - c.born;
			return Math.min(5, 1 + age / 8.0);
		}

		static void tick(MinecraftServer server) {
			for (Iterator<Cloud> it = ALL.iterator(); it.hasNext(); ) {
				Cloud c = it.next();
				long age = c.level.getGameTime() - c.born;
				if (age > 400) {
					it.remove();
					continue;
				}
				double r = radius(c);
				var rnd = c.level.getRandom();
				int n = age < 300 ? 6 : 2;
				for (int i = 0; i < n; i++) {
					double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * r;
					c.level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, c.at.x + Math.cos(a) * d, c.at.y + rnd.nextDouble() * r * 0.8, c.at.z + Math.sin(a) * d, 0, 0, 0.01, 0, 1);
				}
				if (age % 6 == 0) c.level.sendParticles(ParticleTypes.WHITE_SMOKE, c.at.x, c.at.y + 0.5, c.at.z, 12, r * 0.5, r * 0.4, r * 0.5, 0.01);
				if (age % 30 == 0 && age < 120) c.level.playSound(null, c.at.x, c.at.y, c.at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.5f);
				for (Entity e : c.level.getEntities((Entity) null, new AABB(c.at, c.at).inflate(24), x -> x instanceof Mob)) {
					Mob m = (Mob) e;
					LivingEntity t = m.getTarget();
					if (t != null && t.getEyePosition().distanceTo(c.at) < r && m.position().distanceTo(c.at) > 1.5) m.setTarget(null);
				}
			}
		}
	}
}
