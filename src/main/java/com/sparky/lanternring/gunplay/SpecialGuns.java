package com.sparky.lanternring.gunplay;

import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.ZombieGame;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY (J, 16 Dec: "special gun variations ... each weapon should have dynamic systems and behaviors"): the four guns that
 * do something other than send a round. Each is a gun of guns.json with a {@code special} word, fired by {@link
 * com.sparky.lanternring.zombies.ZombieGun} like any other (trigger, magazine, reload, its clips), and the rest happens here on
 * the server, so every player sees it the same: entities move by the server's own sync, the beams and clouds are server
 * particles sent to everyone near.
 * <ul>
 * <li><b>Lift gun</b> ({@code lift}): what it hits floats up like a balloon, bobbing and turning, faster and faster, until it is
 * out of sight and pops. A block it hits comes loose and floats away too. Players are only lifted a little while.</li>
 * <li><b>Pup ray</b> ({@code pup}): what it hits shrinks to a pup in half a second and is harmless: no damage, no target, a
 * creeper never goes off. Pups hop after the nearest player. Another hit makes it smaller still. A player is shrunk for 20 s.</li>
 * <li><b>Vacuum</b> ({@code vacuum}): hold the trigger and a cone ahead pulls mobs, items and orbs in; mobs that reach the
 * nozzle go into its tank (8 at most, saved on the gun, whole). Aim down the sights and pull: the last one in shoots back out
 * and knocks down what it meets.</li>
 * <li><b>Rift cannon</b> ({@code rift}, this chat's own): a slow dark orb; where it lands a rift opens for three seconds, pulls
 * everything round it in a spiral and tears loose blocks into the swirl, then collapses in a blast that throws them all out.
 * Inside a zombies game it tears no blocks.</li>
 * </ul>
 */
public final class SpecialGuns {
	public static final String LIFT = "lift", PUP = "pup", VACUUM = "vacuum", RIFT = "rift";
	public static final String TANK = "lr_tank", PUP_TAG = "lr_pup";
	public static final int TANK_MAX = 8;
	private static final double REACH = 48;
	private static final DustParticleOptions CYAN = new DustParticleOptions(0x6FF2FF, 0.9f), PINK = new DustParticleOptions(0xFF5FC8, 0.9f),
			VIOLET = new DustParticleOptions(0xA54BFF, 1.4f), INK = new DustParticleOptions(0x16051F, 1.8f);

	private static final class Floater {
		Entity e;
		double from;
		int age;
		float phase;
	}

	private static final class Pup {
		LivingEntity e;
		double from, to;
		int age, until;
	}

	private static final class Flung {
		Entity e;
		ServerPlayer by;
		int age;
		final List<Integer> hit = new ArrayList<>();
	}

	private static final class Rift {
		ServerLevel level;
		ServerPlayer by;
		Vec3 pos, vel;
		int age, open = -1;
		boolean tears;
		final List<FallingBlockEntity> debris = new ArrayList<>();
	}

	private static final List<Floater> FLOATERS = new ArrayList<>();
	private static final Map<UUID, Pup> PUPS = new HashMap<>();
	private static final List<Flung> FLUNG = new ArrayList<>();
	private static final List<Rift> RIFTS = new ArrayList<>();

	private SpecialGuns() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpecialGuns::tick);
		// A pup stays a pup after the world is loaded again (its size and its damage are saved with it; this keeps it harmless).
		ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
			if (e instanceof LivingEntity l && e.entityTags().contains(PUP_TAG) && !(e instanceof Player)) {
				Pup p = new Pup();
				p.e = l;
				p.from = p.to = scale(l);
				p.age = 99;
				PUPS.put(e.getUUID(), p);
			}
		});
	}

	/** Never: the dragon, the wither, anything with more than 150 health (J's bosses need a team, not a trick). */
	public static boolean big(Entity e) {
		return e instanceof EnderDragon || e instanceof WitherBoss || e instanceof LivingEntity l && l.getMaxHealth() > 150;
	}

	/* ---------------- a shot ---------------- */

	/**
	 * One shot of a special gun. Returns rounds to give back (the vacuum firing a mob out spends no suction).
	 *
	 * @param fresh a pull of its own (not a held trigger)
	 */
	public static int fire(ServerPlayer p, GunSpec s, ItemStack stack, boolean fresh) {
		ServerLevel level = p.level();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), muzzle = muzzle(p);
		switch (s.special) {
			case LIFT, PUP -> {
				boolean lift = s.special.equals(LIFT);
				Target t = aim(p, eye, look);
				beam(level, muzzle, t.at, lift ? CYAN : PINK);
				play(level, muzzle, lift ? SoundEvents.BEACON_ACTIVATE : SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7f, lift ? 1.9f : 1.6f);
				if (t.entity != null) {
					if (lift) lift(p, t.entity);
					else shrink(p, t.entity);
				} else if (lift && t.block != null) liftBlock(level, t.block);
				else level.sendParticles(lift ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON, t.at.x, t.at.y, t.at.z, 6, 0.1, 0.1, 0.1, 0.02);
				return 0;
			}
			case VACUUM -> {
				ListTag tank = tank(stack);
				if (p.isUsingItem() && !tank.isEmpty()) {
					if (fresh) blowOut(p, stack, tank, muzzle, look);
					return 1;
				}
				suck(p, stack, tank, muzzle, look);
				return 0;
			}
			case RIFT -> {
				Rift r = new Rift();
				r.level = level;
				r.by = p;
				r.pos = muzzle;
				r.vel = look.scale(0.9);
				r.tears = ZombieGame.of(p) == null;
				RIFTS.add(r);
				play(level, muzzle, SoundEvents.PORTAL_TRIGGER, 0.6f, 1.8f);
				play(level, muzzle, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 1f, 0.6f);
				return 0;
			}
			default -> {
				return 0;
			}
		}
	}

	private record Target(Vec3 at, Entity entity, BlockPos block) {
	}

	/** What the crosshair is on: the nearest body along the look, else the block. */
	private static Target aim(ServerPlayer p, Vec3 eye, Vec3 look) {
		Vec3 far = eye.add(look.scale(REACH));
		BlockHitResult wall = p.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = wall.getType() == HitResult.Type.MISS ? far : wall.getLocation();
		Entity best = null;
		Vec3 bestAt = null;
		double d = eye.distanceTo(end);
		for (Entity e : p.level().getEntities(p, new AABB(eye, end).inflate(1), x -> !x.isSpectator() && x.isPickable() || x instanceof ItemEntity || x instanceof FallingBlockEntity)) {
			Optional<Vec3> hit = e.getBoundingBox().inflate(0.25).clip(eye, end);
			if (hit.isPresent() && eye.distanceTo(hit.get()) < d) {
				d = eye.distanceTo(hit.get());
				best = e;
				bestAt = hit.get();
			}
		}
		if (best != null) return new Target(bestAt, best, null);
		return new Target(end, null, wall.getType() == HitResult.Type.BLOCK ? wall.getBlockPos() : null);
	}

	/** Where the round leaves: at the gun beside the head, ahead when aiming (as the bullets' own). */
	public static Vec3 muzzle(ServerPlayer p) {
		Vec3 look = p.getLookAngle(), side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-4 ? Vec3.ZERO : side.normalize();
		boolean aims = p.isUsingItem();
		return p.getEyePosition().add(look.scale(0.8)).add(side.scale(aims ? 0 : 0.22)).add(0, aims ? -0.06 : -0.16, 0);
	}

	private static void beam(ServerLevel level, Vec3 a, Vec3 b, ParticleOptions dust) {
		Vec3 d = b.subtract(a);
		int n = (int) Math.min(160, d.length() / 0.35);
		for (int i = 0; i <= n; i++) {
			Vec3 at = a.add(d.scale(i / (double) Math.max(1, n)));
			level.sendParticles(dust, true, false, at.x, at.y, at.z, 1, 0.01, 0.01, 0.01, 0);
		}
	}

	private static void play(ServerLevel level, Vec3 at, SoundEvent e, float v, float pitch) {
		level.playSound(null, at.x, at.y, at.z, e, SoundSource.PLAYERS, v, pitch);
	}

	/* ---------------- lift ---------------- */

	private static void lift(ServerPlayer by, Entity e) {
		if (big(e)) {
			fizzle((ServerLevel) e.level(), e.position().add(0, e.getBbHeight() / 2, 0));
			return;
		}
		if (e instanceof Player pl) {
			// A friend floats a little and comes down slowly; never out of sight.
			pl.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.LEVITATION, 50, 1));
			pl.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 200, 0));
			return;
		}
		for (Floater f : FLOATERS) if (f.e == e) return;
		Floater f = new Floater();
		f.e = e;
		f.from = e.getY();
		f.phase = e.getRandom().nextFloat() * 6.28f;
		FLOATERS.add(f);
		if (e instanceof Mob m) m.setTarget(null);
		play((ServerLevel) e.level(), e.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 1.4f);
	}

	private static void liftBlock(ServerLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		float hard = s.getDestroySpeed(level, pos);
		if (s.isAir() || hard < 0 || hard > 5 || level.getBlockEntity(pos) != null || !s.getFluidState().isEmpty()) {
			fizzle(level, Vec3.atCenterOf(pos));
			return;
		}
		FallingBlockEntity b = FallingBlockEntity.fall(level, pos, s);
		b.dropItem = false;
		b.setNoGravity(true);
		lift(null, b);
	}

	private static void fizzle(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.01);
		play(level, at, SoundEvents.FIRE_EXTINGUISH, 0.5f, 1.6f);
	}

	private static void tickFloaters() {
		for (Iterator<Floater> it = FLOATERS.iterator(); it.hasNext(); ) {
			Floater f = it.next();
			Entity e = f.e;
			if (e.isRemoved() || !(e.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			f.age++;
			e.setNoGravity(true);
			double rise = Math.min(0.06 + f.age * 0.004, 0.5), t = f.age * 0.09 + f.phase;
			// A balloon: bobs a little, drifts round, turns slowly.
			e.setDeltaMovement(Math.sin(t) * 0.035, rise + Math.sin(t * 2.3) * 0.012, Math.cos(t * 0.8) * 0.035);
			e.needsSync = true;
			e.resetFallDistance();
			if (e instanceof Mob m) {
				m.setTarget(null);
				m.getNavigation().stop();
				m.setYRot(m.getYRot() + 3);
				m.yBodyRot = m.getYRot();
			}
			if (e instanceof FallingBlockEntity b) b.time = 1;
			if (f.age % 3 == 0) level.sendParticles(CYAN, e.getX(), e.getY() - 0.1, e.getZ(), 1, 0.15, 0.05, 0.15, 0);
			if (e.getY() > f.from + 72 || e.getY() > level.getMaxY() + 24) {
				// Out of sight: it pops.
				level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY(), e.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
				play(level, e.position(), SoundEvents.AMETHYST_CLUSTER_BREAK, 2f, 2f);
				e.discard();
				it.remove();
			}
		}
	}

	/* ---------------- pup ray ---------------- */

	private static double scale(LivingEntity e) {
		AttributeInstance a = e.getAttribute(Attributes.SCALE);
		return a == null ? 1 : a.getBaseValue();
	}

	private static void shrink(ServerPlayer by, Entity hit) {
		if (!(hit instanceof LivingEntity e) || big(e)) {
			fizzle((ServerLevel) hit.level(), hit.position().add(0, hit.getBbHeight() / 2, 0));
			return;
		}
		ServerLevel level = (ServerLevel) e.level();
		Pup p = PUPS.computeIfAbsent(e.getUUID(), k -> new Pup());
		double now = scale(e);
		p.e = e;
		p.from = now;
		// First hit: pup size; each one after: half again, never below a fifth of a block's worth.
		p.to = Math.max(0.18, e.entityTags().contains(PUP_TAG) ? now * 0.6 : 0.35);
		p.age = 0;
		p.until = e instanceof Player ? 400 : -1;
		e.addTag(PUP_TAG);
		if (!(e instanceof Player)) {
			AttributeInstance dmg = e.getAttribute(Attributes.ATTACK_DAMAGE);
			if (dmg != null) dmg.setBaseValue(0);
			if (e instanceof Mob m) m.setPersistenceRequired();
		}
		level.sendParticles(PINK, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 30, e.getBbWidth() / 2, e.getBbHeight() / 2, e.getBbWidth() / 2, 0);
		level.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight(), e.getZ(), 3, 0.2, 0.1, 0.2, 0);
		play(level, e.position(), SoundEvents.FOX_AMBIENT, 1f, 1.9f);
	}

	private static void tickPups(MinecraftServer server) {
		for (Iterator<Pup> it = PUPS.values().iterator(); it.hasNext(); ) {
			Pup p = it.next();
			LivingEntity e = p.e;
			if (e == null || e.isRemoved() || !e.isAlive()) {
				it.remove();
				continue;
			}
			p.age++;
			AttributeInstance a = e.getAttribute(Attributes.SCALE);
			if (a != null && p.age <= 10) a.setBaseValue(Mth.lerp(p.age / 10.0, p.from, p.to));
			if (e instanceof Player pl) {
				if (p.until > 0 && p.age >= p.until) {
					if (a != null) a.setBaseValue(1);
					pl.removeTag(PUP_TAG);
					it.remove();
				}
				continue;
			}
			if (e instanceof Mob m) {
				m.setTarget(null);
				if (e instanceof Creeper c) c.setSwellDir(-1);
				// A pup hops after the nearest player and stays near, yipping now and then.
				if (p.age % 20 == 0) {
					Player near = e.level().getNearestPlayer(e, 14);
					if (near != null && near.distanceTo(e) > 2.5) m.getNavigation().moveTo(near, 1.25);
				}
				if (e.onGround() && e.getRandom().nextInt(50) == 0) e.setDeltaMovement(e.getDeltaMovement().add(0, 0.32, 0));
				if (e.getRandom().nextInt(260) == 0)
					e.level().playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.FOX_AMBIENT, SoundSource.NEUTRAL, 0.5f, 1.9f + e.getRandom().nextFloat() * 0.2f);
			}
		}
	}

	/** True for a mob the pup ray made harmless (its attacks do nothing). */
	public static boolean harmless(Entity e) {
		return e != null && !(e instanceof Player) && e.entityTags().contains(PUP_TAG);
	}

	/* ---------------- vacuum ---------------- */

	public static ListTag tank(ItemStack stack) {
		CustomData d = stack.get(DataComponents.CUSTOM_DATA);
		return d == null ? new ListTag() : d.copyTag().getListOrEmpty(TANK);
	}

	private static void setTank(ItemStack stack, ListTag tank) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.put(TANK, tank));
	}

	private static void suck(ServerPlayer p, ItemStack stack, ListTag tank, Vec3 muzzle, Vec3 look) {
		ServerLevel level = p.level();
		double reach = 14;
		if (level.getGameTime() % 4 == 0) play(level, muzzle, SoundEvents.BREEZE_INHALE, 0.7f, 1.3f);
		for (int i = 0; i < 4; i++) {
			// The air streams in from ahead.
			Vec3 from = muzzle.add(look.scale(3 + level.getRandom().nextDouble() * 6)).add((level.getRandom().nextDouble() - 0.5) * 3, (level.getRandom().nextDouble() - 0.5) * 3, (level.getRandom().nextDouble() - 0.5) * 3);
			Vec3 v = muzzle.subtract(from).normalize();
			level.sendParticles(ParticleTypes.CLOUD, from.x, from.y, from.z, 0, v.x, v.y, v.z, 0.5);
		}
		for (Entity e : level.getEntities(p, new AABB(muzzle, muzzle).inflate(reach), x -> x instanceof LivingEntity || x instanceof ItemEntity || x instanceof ExperienceOrb)) {
			Vec3 to = muzzle.subtract(e.position().add(0, e.getBbHeight() / 2, 0));
			double d = to.length();
			if (d > reach || d < 1e-3 || to.normalize().dot(look) > -Math.cos(Math.toRadians(32))) continue;
			if (e instanceof Player || big(e) || e.isSpectator()) continue;
			if (d < 1.7) {
				if (e instanceof ItemEntity item) {
					if (p.getInventory().add(item.getItem())) item.discard();
					continue;
				}
				if (e instanceof ExperienceOrb) continue;
				if (tank.size() < TANK_MAX) {
					store(p, stack, tank, (LivingEntity) e);
					continue;
				}
			}
			double pull = (0.12 + 0.3 * (1 - d / reach)) / Math.max(0.6, Math.sqrt(e.getBbWidth() * e.getBbHeight()));
			e.setDeltaMovement(e.getDeltaMovement().scale(0.6).add(to.normalize().scale(pull)).add(0, 0.03, 0));
			e.needsSync = true;
			e.resetFallDistance();
			if (e instanceof Mob m) m.setTarget(null);
		}
	}

	private static void store(ServerPlayer p, ItemStack stack, ListTag tank, LivingEntity e) {
		ServerLevel level = p.level();
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		e.saveWithoutId(out);
		CompoundTag one = new CompoundTag();
		one.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
		one.put("data", out.buildResult());
		tank.add(one);
		setTank(stack, tank);
		level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 10, 0.2, 0.2, 0.2, 0.02);
		play(level, e.position(), SoundEvents.ITEM_PICKUP, 1f, 0.5f);
		play(level, e.position(), SoundEvents.SLIME_SQUISH_SMALL, 1f, 0.7f);
		e.discard();
		p.sendOverlayMessage(Component.translatable("message.lanternring.vacuum_tank", tank.size(), TANK_MAX));
	}

	private static void blowOut(ServerPlayer p, ItemStack stack, ListTag tank, Vec3 muzzle, Vec3 look) {
		ServerLevel level = p.level();
		CompoundTag one = tank.getCompoundOrEmpty(tank.size() - 1);
		tank.remove(tank.size() - 1);
		setTank(stack, tank);
		Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(one.getStringOr("id", "minecraft:pig")));
		if (type.isEmpty()) return;
		Optional<Entity> made = EntityType.create(type.get(), TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), one.getCompoundOrEmpty("data")), level, EntitySpawnReason.LOAD);
		if (made.isEmpty()) return;
		Entity e = made.get();
		e.setUUID(UUID.randomUUID());
		Vec3 at = muzzle.add(look.scale(0.6)).subtract(0, e.getBbHeight() / 2, 0);
		e.snapTo(at.x, at.y, at.z, p.getYRot(), 0);
		e.setDeltaMovement(look.scale(2.3).add(0, 0.12, 0));
		level.addFreshEntity(e);
		Flung f = new Flung();
		f.e = e;
		f.by = p;
		FLUNG.add(f);
		play(level, muzzle, SoundEvents.BREEZE_SHOOT, 1f, 0.9f);
		level.sendParticles(ParticleTypes.GUST, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
		p.sendOverlayMessage(Component.translatable("message.lanternring.vacuum_tank", tank.size(), TANK_MAX));
	}

	private static void tickFlung() {
		for (Iterator<Flung> it = FLUNG.iterator(); it.hasNext(); ) {
			Flung f = it.next();
			Entity e = f.e;
			f.age++;
			if (e.isRemoved() || f.age > 40 || f.age > 3 && e.onGround()) {
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel) e.level();
			if (f.age % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + 0.3, e.getZ(), 1, 0.1, 0.1, 0.1, 0);
			double speed = e.getDeltaMovement().length();
			if (speed < 0.5) continue;
			for (Entity x : level.getEntities(e, e.getBoundingBox().inflate(0.4), x -> x instanceof LivingEntity && x != f.by && !f.hit.contains(x.getId()))) {
				f.hit.add(x.getId());
				float hurt = (float) Math.min(14, 4 + speed * 4);
				x.hurtServer(level, level.damageSources().thrown(e, f.by), hurt);
				if (e instanceof LivingEntity l) l.hurtServer(level, level.damageSources().thrown(x, f.by), hurt * 0.5f);
				Vec3 push = e.getDeltaMovement().normalize().scale(1.1);
				x.setDeltaMovement(x.getDeltaMovement().add(push.x, 0.35, push.z));
				x.needsSync = true;
				play(level, x.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1f, 0.8f);
			}
		}
	}

	/* ---------------- rift cannon ---------------- */

	private static void tickRifts() {
		for (Iterator<Rift> it = RIFTS.iterator(); it.hasNext(); ) {
			Rift r = it.next();
			ServerLevel level = r.level;
			r.age++;
			if (r.open < 0) {
				Vec3 next = r.pos.add(r.vel);
				BlockHitResult wall = level.clip(new ClipContext(r.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
				boolean body = !level.getEntities(r.by, new AABB(r.pos, next).inflate(0.6), x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator()).isEmpty();
				if (wall.getType() == HitResult.Type.BLOCK) next = wall.getLocation().subtract(r.vel.normalize().scale(0.8));
				// The orb: a dark core in a violet shell.
				for (int i = 0; i < 3; i++) {
					Vec3 at = r.pos.add(r.vel.scale(i / 3.0));
					level.sendParticles(INK, true, false, at.x, at.y, at.z, 2, 0.06, 0.06, 0.06, 0);
					level.sendParticles(VIOLET, true, false, at.x, at.y, at.z, 2, 0.18, 0.18, 0.18, 0);
				}
				r.pos = next;
				if (wall.getType() == HitResult.Type.BLOCK || body || r.age > 40) {
					r.open = 0;
					play(level, r.pos, SoundEvents.PORTAL_TRIGGER, 1.5f, 0.5f);
					play(level, r.pos, SoundEvents.BEACON_ACTIVATE, 2f, 0.5f);
				}
				continue;
			}
			r.open++;
			double radius = 10;
			// The swirl: a dark centre, violet arms spiralling in.
			for (int arm = 0; arm < 4; arm++) {
				double a = r.open * 0.35 + arm * Math.PI / 2, d = 1 + (r.open * 0.37 + arm) % 5;
				Vec3 at = r.pos.add(Math.cos(a) * d, Math.sin(r.open * 0.2 + arm) * 0.6, Math.sin(a) * d);
				Vec3 in = r.pos.subtract(at).normalize();
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, true, false, at.x, at.y, at.z, 0, in.x, in.y, in.z, 0.6);
				level.sendParticles(VIOLET, true, false, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
			}
			level.sendParticles(INK, true, false, r.pos.x, r.pos.y, r.pos.z, 6, 0.25, 0.25, 0.25, 0);
			if (r.open % 10 == 0) play(level, r.pos, SoundEvents.PORTAL_AMBIENT, 1.2f, 0.6f + r.open / 120f);
			for (Entity e : level.getEntities((Entity) null, new AABB(r.pos, r.pos).inflate(radius), x -> !x.isSpectator() && !(x instanceof Player pl && pl.getAbilities().instabuild))) {
				Vec3 to = r.pos.subtract(e.position().add(0, e.getBbHeight() / 2, 0));
				double d = to.length();
				if (d > radius || d < 0.3) continue;
				Vec3 in = to.normalize(), round = in.cross(new Vec3(0, 1, 0));
				double pull = (0.07 + 0.16 * (1 - d / radius)) * (e instanceof Player ? 0.45 : 1) / (big(e) ? 4 : 1);
				e.setDeltaMovement(e.getDeltaMovement().scale(0.8).add(in.scale(pull)).add(round.scale(pull * 0.8)).add(0, 0.02, 0));
				e.needsSync = true;
				e.resetFallDistance();
			}
			// Tear loose blocks into it.
			if (r.tears && r.open % 2 == 0 && r.debris.size() < 36) {
				for (int k = 0; k < 2; k++) {
					BlockPos pos = BlockPos.containing(r.pos.add((level.getRandom().nextDouble() - 0.5) * 9, (level.getRandom().nextDouble() - 0.7) * 6, (level.getRandom().nextDouble() - 0.5) * 9));
					BlockState s = level.getBlockState(pos);
					float hard = s.getDestroySpeed(level, pos);
					if (s.isAir() || hard < 0 || hard > 3 || level.getBlockEntity(pos) != null || !s.getFluidState().isEmpty()) continue;
					FallingBlockEntity b = FallingBlockEntity.fall(level, pos, s);
					b.setNoGravity(true);
					b.setDeltaMovement(0, 0.25, 0);
					r.debris.add(b);
				}
			}
			for (FallingBlockEntity b : r.debris) if (!b.isRemoved()) b.time = 1;
			if (r.open >= 60) {
				// It collapses: a blast, and everything it held is thrown out.
				boolean game = !r.tears;
				level.explode(r.by, r.pos.x, r.pos.y, r.pos.z, 3.2f, game ? Level.ExplosionInteraction.NONE : Level.ExplosionInteraction.TNT);
				level.sendParticles(ParticleTypes.SONIC_BOOM, r.pos.x, r.pos.y, r.pos.z, 1, 0, 0, 0, 0);
				level.sendParticles(VIOLET, r.pos.x, r.pos.y, r.pos.z, 120, 2, 2, 2, 0);
				play(level, r.pos, SoundEvents.WARDEN_SONIC_BOOM, 3f, 0.7f);
				for (FallingBlockEntity b : r.debris) {
					if (b.isRemoved()) continue;
					b.setNoGravity(false);
					Vec3 out = b.position().subtract(r.pos);
					out = out.lengthSqr() < 1e-3 ? new Vec3(0, 1, 0) : out.normalize();
					b.setDeltaMovement(out.scale(0.9 + level.getRandom().nextDouble() * 0.6).add(0, 0.5, 0));
					b.needsSync = true;
				}
				for (Entity e : level.getEntities((Entity) null, new AABB(r.pos, r.pos).inflate(6), x -> x instanceof LivingEntity && !x.isSpectator())) {
					Vec3 out = e.position().subtract(r.pos);
					out = out.lengthSqr() < 1e-3 ? new Vec3(0, 1, 0) : out.normalize();
					e.setDeltaMovement(e.getDeltaMovement().add(out.scale(1.4)).add(0, 0.6, 0));
					e.needsSync = true;
				}
				it.remove();
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (!FLOATERS.isEmpty()) tickFloaters();
		if (!PUPS.isEmpty()) tickPups(server);
		if (!FLUNG.isEmpty()) tickFlung();
		if (!RIFTS.isEmpty()) tickRifts();
	}

	/* ---------------- tests' words ---------------- */

	public static boolean floating(Entity e) {
		for (Floater f : FLOATERS) if (f.e == e) return true;
		return false;
	}

	public static int rifts() {
		return RIFTS.size();
	}

	public static int tankSize(ItemStack stack) {
		return tank(stack).size();
	}

	static {
		// Tag is referenced so ListTag's element type is kept (compounds).
		if (Tag.TAG_COMPOUND != 10) throw new AssertionError();
	}
}
