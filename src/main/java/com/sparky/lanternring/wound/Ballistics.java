package com.sparky.lanternring.wound;

import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZmWindowBlock;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieRules;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 🩸 BULLETWOUND: every round in the air. It leaves the barrel at its gun's own speed (a 1911's 253 blocks a second is 12.6 a
 * tick, so up close it lands at once), falls as it flies, and knows exactly where and which way it enters whatever it meets:
 * a body's part ({@link BodyMap}), or a block, which takes a hole and, when thin enough, lets it through with less force.
 */
public final class Ballistics {
	private static final double G = 0.0245, RANGE = 220;
	/** How far past its box a creature may reach (wings, a trunk, tentacles). */
	private static final double REACH = 11;

	private static final class Bullet {
		int id, bodies, age;
		ServerLevel level;
		ServerPlayer shooter;
		GunSpec gun;
		boolean done;
		double damageX, left, flown;
		Vec3 pos, vel;
		final Set<Integer> met = new HashSet<>();
	}

	private static final List<Bullet> AIR = new ArrayList<>();
	private static int ids;
	/** Panes already cracked by a round, and when. */
	private static final Map<GlobalPos, Integer> CRACKED = new HashMap<>();

	private Ballistics() {
	}

	public static void register() {
		Wounds.init();
		WoundSounds.register();
		WoundNet.register();
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			HitSettings.SERVER.load();
			AIR.clear();
			Reactions.clear();
			CRACKED.clear();
		});
		WoundWatch.register();
		ServerTickEvents.END_SERVER_TICK.register(Ballistics::tick);
		// A zombie with no arms to reach with and no jaw hurts nobody.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, amount) ->
				!(src.getDirectEntity() instanceof LivingEntity by) || by != src.getEntity() || by instanceof ServerPlayer || WoundRules.canStrike(by));
	}

	/** Rounds flying now. */
	public static int flying() {
		return AIR.size();
	}

	/** Out of the barrel of the gun in this player's hand, toward what is under the crosshair. */
	public static void fire(ServerPlayer p, GunSpec gun, boolean upgraded, double damageX) {
		fire(p, gun, upgraded, damageX, 0);
	}

	/** 🔧 GUNBENCH: the same, missing the crosshair by up to {@code spread} degrees any way. */
	public static void fire(ServerPlayer p, GunSpec gun, boolean upgraded, double damageX, double spread) {
		ServerLevel level = p.level();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), far = eye.add(look.scale(160));
		// The gun is beside the head: the round crosses the crosshair at whatever is under it.
		BlockHitResult wall = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		double d = wall.getType() == HitResult.Type.MISS ? 160 : wall.getLocation().distanceTo(eye);
		for (Entity e : level.getEntities(p, new AABB(eye, far).inflate(REACH), Ballistics::target)) {
			List<BodyMap.Hit> h = BodyMap.trace(e, eye, far);
			if (!h.isEmpty()) d = Math.min(d, h.get(0).in().distanceTo(eye));
		}
		Vec3 barrel = d < 2.2 ? eye.add(look.scale(0.2)) : barrel(p, eye, look);
		// 🩸 BODIES: the dead hear it from far off.
		com.sparky.lanternring.body.Hordes.heard(p);
		fire(level, p, gun, upgraded, damageX, barrel, stray(level.getRandom(), eye.add(look.scale(Math.max(d, 0.8))).subtract(barrel).normalize(), spread));
	}

	/** Off by up to {@code degrees}, evenly over the circle that makes. */
	public static Vec3 stray(net.minecraft.util.RandomSource r, Vec3 dir, double degrees) {
		if (degrees <= 0) return dir;
		Vec3 side = dir.cross(Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), up = side.cross(dir);
		double off = Math.tan(Math.toRadians(degrees)) * Math.sqrt(r.nextDouble()), a = r.nextDouble() * Math.PI * 2;
		return dir.add(side.scale(Math.cos(a) * off)).add(up.scale(Math.sin(a) * off)).normalize();
	}

	private static Vec3 barrel(ServerPlayer p, Vec3 eye, Vec3 look) {
		Vec3 side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-4 ? Vec3.ZERO : side.normalize();
		boolean aims = p.isUsingItem();
		double hand = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		Vec3 at = eye.add(look.scale(0.75)).add(side.scale(aims ? 0 : 0.2 * hand)).add(0, aims ? -0.05 : -0.14, 0);
		// Not through a wall the gun pokes into.
		return p.level().clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS ? at : eye.add(look.scale(0.05));
	}

	/** A round from anywhere, any way. Its first tick of flight happens now. */
	public static int fire(ServerLevel level, ServerPlayer shooter, GunSpec gun, boolean upgraded, double damageX, Vec3 from, Vec3 dir) {
		Bullet b = new Bullet();
		b.id = ++ids;
		b.level = level;
		b.shooter = shooter;
		b.gun = gun;
		b.damageX = damageX;
		b.left = gun.punch;
		b.pos = from;
		b.vel = dir.normalize().scale(gun.speed / 20);
		WoundNet.around(level, from, 128, new WoundNet.Shot(b.id, shooter == null ? -1 : shooter.getId(), gun.id, from, b.vel, (float) (G * gun.drop), upgraded));
		step(b);
		if (!b.done) AIR.add(b);
		return b.id;
	}

	private static boolean target(Entity x) {
		// 🩸 BODIES: a body that stays still takes rounds.
		return x instanceof LivingEntity l ? (l.isAlive() || com.sparky.lanternring.body.Corpses.is(l)) && !x.isSpectator() : x instanceof com.sparky.lanternring.carriage.HopeCarriage && !x.isRemoved();
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Bullet> it = AIR.iterator(); it.hasNext(); ) {
			Bullet b = it.next();
			step(b);
			if (b.done) it.remove();
		}
		WoundWatch.tick(server);
		Reactions.tick(server);
		if (server.getTickCount() % 200 == 0) CRACKED.values().removeIf(t -> server.getTickCount() - t > 1200);
	}

	/** One tick of flight, through everything on the way. */
	private static void step(Bullet b) {
		if (++b.age > 60 || b.flown > RANGE || !b.level.isLoaded(BlockPos.containing(b.pos))) {
			b.done = true;
			return;
		}
		if (b.level.getFluidState(BlockPos.containing(b.pos)).is(FluidTags.WATER)) {
			// Water eats its speed within a few blocks.
			b.left -= 0.25;
			b.vel = b.vel.scale(0.45);
			b.level.sendParticles(ParticleTypes.BUBBLE, b.pos.x, b.pos.y, b.pos.z, 6, 0.1, 0.1, 0.1, 0.02);
			if (b.left <= 0) {
				stop(b, b.pos);
				return;
			}
		}
		Vec3 at = b.pos, end = b.pos.add(b.vel), dir = b.vel.normalize();
		for (int guard = 0; guard < 32 && !b.done; guard++) {
			BlockHitResult wall = b.level.clip(new ClipContext(at, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			boolean solid = wall.getType() == HitResult.Type.BLOCK;
			Vec3 reach = solid ? wall.getLocation() : end;
			Entity body = null;
			List<BodyMap.Hit> hits = List.of();
			double best = Double.MAX_VALUE;
			List<Entity> near = new java.util.ArrayList<>(b.level.getEntities(b.shooter, new AABB(at, reach).inflate(REACH), x -> target(x) && !b.met.contains(x.getId())));
			for (Entity g : com.sparky.lanternring.mob.Beast.giants(b.level)) if (!near.contains(g) && g != b.shooter && target(g) && !b.met.contains(g.getId())) near.add(g);
			for (Entity e : near) {
				// Players of one zombies game do not hurt each other.
				if (e instanceof ServerPlayer && b.shooter != null && ZombieGame.of(b.shooter) != null) continue;
				List<BodyMap.Hit> t = BodyMap.trace(e, at, reach);
				if (!t.isEmpty() && t.get(0).in().distanceTo(at) < best) {
					best = t.get(0).in().distanceTo(at);
					body = e;
					hits = t;
				}
			}
			if (body != null) at = body(b, body, hits, dir);
			else if (solid) at = block(b, wall, dir);
			else break;
			if (at.subtract(b.pos).dot(dir) >= b.vel.length()) {
				end = at;
				break;
			}
		}
		if (b.done) return;
		b.flown += end.distanceTo(b.pos);
		b.pos = end;
		b.vel = b.vel.add(0, -G * b.gun.drop, 0);
	}

	private static void stop(Bullet b, Vec3 at) {
		b.done = true;
		WoundNet.around(b.level, at, 128, new WoundNet.Stop(b.id, at));
	}

	/** 🎯 GUNFEEL: the pistols, and the share of their old damage they now do (handovers/open/gunfeel.md has the table). */
	public static final java.util.Set<String> PISTOLS = java.util.Set.of(com.sparky.lanternring.zombies.Guns.M1911, "deagle", "five_seven", "five_seven_kit");
	public static final double PISTOL_X = 0.55;

	/** Force left of what it left the barrel with. */
	private static double share(Bullet b) {
		return Math.max(0.25, Math.min(1, b.left / b.gun.punch));
	}

	/** Into a body: the first part it meets takes the round; an arm in the way does not save the chest behind it. */
	private static Vec3 body(Bullet b, Entity any, List<BodyMap.Hit> hits, Vec3 dir) {
		b.met.add(any.getId());
		b.bodies++;
		ZombieGame g = b.shooter == null ? null : ZombieGame.of(b.shooter);
		GunSpec one = Guns.byId(Guns.M1911);
		BodyMap.Hit first = hits.get(0), last = hits.get(hits.size() - 1);
		double dist = b.flown + first.in().distanceTo(b.pos), k = b.damageX * share(b);
		// 🎯 GUNFEEL (J, 15 Dec: "my pistols do way too much damage"): every pistol's round hits at PISTOL_X of what it did.
		// Only the hearts it takes: the hole, what comes out and whether a hide stops it stay as the round's own force.
		double f = ZombieRules.damageAt(dist, b.gun, false) / one.damage * k, hf = ZombieRules.damageAt(dist, b.gun, true) / (one.damage * one.headshot_x) * k;
		WoundRules.heartsX = PISTOLS.contains(b.gun.id) ? PISTOL_X : 1;
		double power = Math.max(0.6, Math.min(2.2, Math.pow(Math.max(0.05, f), 0.4)));
		boolean held = false;
		if (!(any instanceof LivingEntity e)) WoundRules.thing(b.level, b.shooter, any, first, dir, f, power);
		else if (!(e instanceof Rotwalker z) || z.game() == null || z.game() == g) {
			HitProfile p = HitSettings.SERVER.of(e);
			float hide = p.hide(first.part());
			held = hide > 0 && (first.part().head() ? hf : f) < hide;
			WoundRules.hit(b.level, b.shooter, e, first, dir, f, hf, power);
			if (!held && BodyMap.shape(e) == BodyMap.Shape.PERSON && first.part().arm() && e.isAlive()) for (BodyMap.Hit h : hits) if (!h.part().arm()) {
				WoundRules.hit(b.level, b.shooter, e, h, dir, f * 0.7, hf * 0.7, power * 0.85);
				break;
			}
		}
		WoundRules.heartsX = 1;
		// It goes on through as many bodies as its gun always did.
		if (held || b.bodies >= Math.max(1, b.gun.pierce)) {
			stop(b, first.in());
			return first.in();
		}
		b.left = Math.max(b.left - 0.35, 0.15);
		return last.out().add(dir.scale(0.01));
	}

	/** Into a block: a hole, the sound of what it is made of, and out again behind when it is thin. */
	private static Vec3 block(Bullet b, BlockHitResult h, Vec3 dir) {
		BlockPos pos = h.getBlockPos();
		BlockState s = b.level.getBlockState(pos), real = com.sparky.lanternring.block.CarvedBlock.real(b.level, pos, s);
		Vec3 in = h.getLocation();
		BlockKind kind = BlockKind.of(real);
		// Between the boards of a window and through bars, as before.
		if (ZmWindowBlock.is(s) || s.getBlock() instanceof IronBarsBlock && kind == BlockKind.METAL) return in.add(dir.scale(0.55));
		float power = (float) Math.min(2.2, 0.5 + b.left);
		// How thick it is along the line: from far behind back to its other side.
		VoxelShape shape = s.getCollisionShape(b.level, pos);
		BlockHitResult back = shape.clip(in.add(dir.scale(1.8)), in.subtract(dir.scale(0.001)), pos);
		boolean through = back != null && back.getType() == HitResult.Type.BLOCK && !back.isInside();
		Vec3 out = through ? back.getLocation() : in.add(dir.scale(0.05));
		double cost = Math.max(0.02, out.distanceTo(in)) * kind.stops;
		boolean holes = HitSettings.SERVER.blockHoles, breaks = false;
		sound(b.level, kind, real, in);
		if (s.getBlock() instanceof com.sparky.lanternring.gunbench.TargetBlock) com.sparky.lanternring.gunbench.TargetBlock.hit(b.level, b.shooter, pos, s, h.getDirection(), in, b.gun, b.damageX, b.flown + in.distanceTo(b.pos));
		// 🕳 BLOCKHOLES: a real hole, cut out of the block (not in a zombies game, whose maps stay as built).
		if (holes && (b.shooter == null || ZombieGame.of(b.shooter) == null && b.level.mayInteract(b.shooter, pos)) && BlockChips.carvable(b.level, pos, s, real))
			return carve(b, pos, kind, in, dir);
		float hard = s.getDestroySpeed(b.level, pos);
		if (kind == BlockKind.GLASS && holes && hard >= 0 && hard < 1 && (b.shooter == null || b.level.mayInteract(b.shooter, pos))) {
			GlobalPos key = GlobalPos.of(b.level.dimension(), pos);
			if (CRACKED.remove(key) != null || b.left > 1.2) breaks = true;
			else CRACKED.put(key, b.level.getServer().getTickCount());
			b.level.destroyBlockProgress(-7000 - Math.floorMod(pos.hashCode(), 900000), pos, breaks ? -1 : 6);
			if (breaks) b.level.destroyBlock(pos, false, b.shooter, 512);
		}
		if (!breaks && holes) WoundNet.around(b.level, in, 72, new WoundNet.Hole(pos, h.getDirection().get3DDataValue(), in, dir, kind.ordinal(), power, false));
		if (cost >= b.left) {
			stop(b, in);
			return in;
		}
		b.left -= cost;
		if (!breaks && holes && through) WoundNet.around(b.level, out, 72, new WoundNet.Hole(pos, back.getDirection().get3DDataValue(), out, dir, kind.ordinal(), power, true));
		return out.add(dir.scale(0.004));
	}

	/**
	 * 🕳 BLOCKHOLES: into a block that cuts. Its force against the block's strength says how deep the bore goes: all the way
	 * (on, with less force, out of a crater behind) or into it and no further. Only what is still there costs force, so a round
	 * down a hole already cut goes on as if through air.
	 */
	private static Vec3 carve(Bullet b, BlockPos pos, BlockKind kind, Vec3 in, Vec3 dir) {
		ChipGrid grid = BlockChips.grid(b.level, pos);
		if (grid == null) grid = ChipGrid.full();
		Vec3 local = in.subtract(Vec3.atLowerCornerOf(pos));
		double leave = BlockChips.leave(local, dir), stops = Math.max(0.05, kind.stops);
		double[] w = grid.walk(local.x, local.y, local.z, dir.x, dir.y, dir.z, leave, b.left / stops);
		double cost = w[0] * stops;
		boolean through = cost < b.left;
		BlockChips.Size z = BlockChips.size(b.gun, kind);
		Vec3 end = in.add(dir.scale(through ? leave : Math.max(0, w[1])));
		// The bore, then the crater it blows where it goes in (it takes an edge off when it hits near one).
		// A round that stops in it rounds the bottom of its bore off where it stopped, no deeper.
		BlockChips.cut(b.level, b.shooter, in, through ? end : in.add(dir.scale(Math.max(0, end.distanceTo(in) - z.r() * 0.8))), z.r(), z.cell());
		BlockChips.cut(b.level, b.shooter, in.subtract(dir.scale(z.r() * 0.3)), in.add(dir.scale(z.r() * 0.6)), z.crater(), z.cell());
		if (!through) {
			stop(b, end);
			return end;
		}
		// Out the back, a crater a little wider than the bore.
		if (w[0] > 0) {
			Vec3 out = in.add(dir.scale(w[2]));
			BlockChips.cut(b.level, b.shooter, out.subtract(dir.scale(z.r())), out, z.r() * 1.35, z.cell());
		}
		b.left -= cost;
		return in.add(dir.scale(leave + 0.004));
	}

	private static void sound(ServerLevel level, BlockKind kind, BlockState s, Vec3 at) {
		float r = 0.92f + level.getRandom().nextFloat() * 0.16f;
		switch (kind) {
			case METAL -> {
				play(level, at, SoundEvents.ANVIL_LAND, 0.28f, 1.9f * r);
				play(level, at, SoundEvents.BELL_RESONATE, 0.25f, 2f * r);
				play(level, at, SoundEvents.CHAIN_HIT, 0.9f, 1.6f * r);
			}
			case WOOD -> {
				play(level, at, SoundEvents.WOOD_BREAK, 0.8f, 1.35f * r);
				play(level, at, SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.3f, 1.7f * r);
			}
			case STONE -> {
				play(level, at, SoundEvents.STONE_BREAK, 0.8f, 1.5f * r);
				play(level, at, SoundEvents.FLINTANDSTEEL_USE, 0.35f, 1.7f * r);
			}
			case GLASS, ICE -> play(level, at, SoundEvents.GLASS_HIT, 1.2f, 1.6f * r);
			default -> play(level, at, s.getSoundType().getBreakSound(), 0.8f, 1.2f * r);
		}
	}

	private static void play(ServerLevel level, Vec3 at, SoundEvent e, float v, float pitch) {
		level.playSound(null, at.x, at.y, at.z, e, SoundSource.BLOCKS, v, pitch);
	}
}
