package com.sparky.lanternring.powers.wild;

import com.sparky.lanternring.ShiftKey;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS · Meteor drop (the coordinator's pick, after J's "flying into the ground ... creating like a trail of pushed over
 * dirt"): with a meteor core in either hand, high enough over the ground, hold Shift and you dive. You go down along your look
 * (never shallower than about 30°), faster every tick, burning: fire and smoke stream off you and the air roars. Where you land
 * the ground takes a crater as big as the fall was high: its blocks are torn loose as real falling blocks and thrown outward over
 * the rim (they land as blocks, nothing is just deleted), the floor scorched to magma. A shockwave throws every mob and player
 * near it up and away, flipping them over, hurting them by how near they were, and shakes everyone's view by how near they are.
 * You take no fall damage. All on the server.
 */
public final class MeteorDrop {
	/** A dive under way: where it started (height), how long it has gone, its speed. */
	public static final class Dive {
		public final double fromY;
		public int ticks;
		public double speed;

		public Dive(double fromY) {
			this.fromY = fromY;
		}
	}

	/** What a landing did, for the tests. */
	public record Landing(Vec3 at, double fallen, double radius, int chunks, int thrown) {
	}

	private static final Map<UUID, Dive> DIVES = new HashMap<>();
	private static final Map<UUID, Long> GRACE = new HashMap<>();
	/** The last landing (tests). */
	public static Landing last;

	private MeteorDrop() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			DIVES.clear();
			GRACE.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(MeteorDrop::tick);
	}

	public static boolean holds(Player p) {
		return p.getMainHandItem().is(Wild.METEOR_CORE) || p.getOffhandItem().is(Wild.METEOR_CORE);
	}

	public static Dive dive(Player p) {
		return DIVES.get(p.getUUID());
	}

	/** Height of the feet over the ground below (up to 256; 256 when there is none). */
	public static double height(Player p) {
		Vec3 a = p.position();
		BlockHitResult b = p.level().clip(new ClipContext(a, a.subtract(0, 256, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		return b.getType() == HitResult.Type.MISS ? 256 : a.y - b.getLocation().y;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) tick(p);
	}

	/** One server tick of one player's meteor drop (public for the tests, which stand in for the player's client). */
	public static void tick(ServerPlayer p) {
		ServerLevel level = p.level();
		Long g = GRACE.get(p.getUUID());
		if (g != null) {
			p.resetFallDistance();
			if (level.getGameTime() > g) GRACE.remove(p.getUUID());
		}
		Dive d = DIVES.get(p.getUUID());
		if (d == null) {
			if (!holds(p) || !ShiftKey.held(p) || p.onGround() || p.isPassenger() || p.isInWater() || p.isSpectator()) return;
			if (height(p) < WildSettings.meteorMinHeight) return;
			start(level, p);
			return;
		}
		if (!p.isAlive() || p.isSpectator() || !holds(p)) {
			DIVES.remove(p.getUUID());
			return;
		}
		d.ticks++;
		d.speed = Math.min(WildSettings.meteorSpeed, 0.7 + d.ticks * 0.22);
		Vec3 look = p.getLookAngle();
		Vec3 dir = new Vec3(look.x * 0.7, Math.min(-0.55, look.y), look.z * 0.7).normalize();
		Vec3 v = dir.scale(d.speed);
		p.resetFallDistance();
		// The ground ahead: land on it when this tick's move would reach it.
		Vec3 a = p.position(), b = a.add(v.scale(1.3)).subtract(0, 0.2, 0);
		BlockHitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		if (hit.getType() != HitResult.Type.MISS || p.onGround() || p.isInWater() || d.ticks > 400) {
			Vec3 at = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : a;
			land(level, p, d, at);
			return;
		}
		Wild.push(p, v);
		// Burning on the way down.
		level.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.9, p.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 1.2, p.getZ(), 3, 0.25, 0.4, 0.25, 0.01);
		if (d.ticks % 3 == 0) level.sendParticles(ParticleTypes.LAVA, p.getX(), p.getY() + 0.6, p.getZ(), 1, 0.2, 0.2, 0.2, 0);
		if (d.ticks % 10 == 0) WildFx.send(p, WildFx.METEOR_DIVE, 20, dir, (float) (d.speed / WildSettings.meteorSpeed));
	}

	private static void start(ServerLevel level, ServerPlayer p) {
		DIVES.put(p.getUUID(), new Dive(p.getY()));
		if (p.getAbilities().flying) {
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
		}
		level.playSound(null, p.getX(), p.getY(), p.getZ(), WildSounds.METEOR_DIVE, SoundSource.PLAYERS, 2.4f, 1f);
		WildFx.send(p, WildFx.METEOR_DIVE, 20, new Vec3(0, -1, 0), 0.3f);
		WhatsNew.done(p, "wild.meteor_dive");
	}

	/** The landing: the crater, its thrown blocks, the shockwave, the sound and the shake. */
	public static Landing land(ServerLevel level, ServerPlayer p, Dive d, Vec3 at) {
		DIVES.remove(p.getUUID());
		GRACE.put(p.getUUID(), level.getGameTime() + 20);
		p.resetFallDistance();
		double fallen = Math.max(0, d.fromY - at.y);
		double r = Mth.clamp(1.5 + fallen * WildSettings.meteorCraterPerBlock, 1.5, WildSettings.meteorCraterMax);
		int[] counts = crater(level, p, at, r);
		int thrown = shock(level, p, at, r);
		Wild.place(p, new Vec3(at.x, Math.max(at.y - r * 0.45, at.y - 3), at.z));
		Wild.push(p, new Vec3(0, 0.05, 0));
		level.playSound(null, at.x, at.y, at.z, WildSounds.METEOR_IMPACT, SoundSource.PLAYERS, (float) (2.5 + r * 0.4), (float) Mth.clamp(1.15 - r * 0.05, 0.6, 1.1));
		level.playSound(null, at.x, at.y, at.z, WildSounds.METEOR_RUMBLE, SoundSource.PLAYERS, (float) (2 + r * 0.3), 1f);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, (int) (20 + r * 8), r * 0.5, 0.5, r * 0.5, 0.08);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.3, at.z, (int) (6 + r * 2), r * 0.3, 0.2, r * 0.3, 0);
		float k = (float) (r / WildSettings.meteorCraterMax);
		WildFx.send(p, WildFx.METEOR_LAND, 30, at, Math.max(0.5f, k));
		WildFx.near(level, WildFx.METEOR_LAND, 30, at, r * WildSettings.meteorShockReach * 3, k * 0.7f);
		WhatsNew.done(p, "wild.meteor_land");
		last = new Landing(at, fallen, r, counts[0], thrown);
		return last;
	}

	private static boolean takes(ServerLevel level, Player p, BlockPos pos, BlockState st) {
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || st.is(Blocks.BEDROCK)) return false;
		float h = st.getDestroySpeed(level, pos);
		return h >= 0 && h <= WildSettings.meteorHardness && level.mayInteract(p, pos);
	}

	/** Digs the bowl: returns {chunks thrown, blocks gone}. */
	private static int[] crater(ServerLevel level, ServerPlayer p, Vec3 at, double r) {
		RandomSource rnd = level.getRandom();
		Vec3 c = at.subtract(0, r * 0.35, 0);
		int n = (int) Math.ceil(r) + 1;
		BlockPos base = BlockPos.containing(at);
		List<BlockPos> bowl = new ArrayList<>();
		for (int dx = -n; dx <= n; dx++)
			for (int dy = -n; dy <= 1; dy++)
				for (int dz = -n; dz <= n; dz++) {
					BlockPos pos = base.offset(dx, dy, dz);
					Vec3 m = Vec3.atCenterOf(pos);
					double ex = (m.x - c.x) / r, ey = (m.y - c.y) / (r * 0.62), ez = (m.z - c.z) / r;
					double q = ex * ex + ey * ey + ez * ez + rnd.nextDouble() * 0.12;
					if (q <= 1 && m.y <= at.y + 0.6) bowl.add(pos);
				}
		bowl.sort((x, y) -> Double.compare(Vec3.atCenterOf(y).y, Vec3.atCenterOf(x).y));
		int chunks = 0, gone = 0;
		for (BlockPos pos : bowl) {
			BlockState st = level.getBlockState(pos);
			if (!takes(level, p, pos, st)) continue;
			gone++;
			if (st.isCollisionShapeFullBlock(level, pos) && chunks < WildSettings.meteorChunks) {
				FallingBlockEntity f = FallingBlockEntity.fall(level, pos, st);
				f.disableDrop();
				Vec3 out = Vec3.atCenterOf(pos).subtract(at).multiply(1, 0, 1);
				double dist = out.length();
				out = dist < 1e-3 ? new Vec3(rnd.nextGaussian(), 0, rnd.nextGaussian()).normalize() : out.scale(1 / dist);
				double near = 1 - Mth.clamp(dist / r, 0, 1);
				f.setDeltaMovement(out.scale(0.35 + 0.75 * near + rnd.nextDouble() * 0.3).add(0, 0.45 + 0.8 * near + rnd.nextDouble() * 0.35, 0));
				f.needsSync = true;
				chunks++;
			} else {
				if (rnd.nextInt(3) == 0)
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.1);
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		// The floor scorched: magma and blackened ground under where you hit, a few flames.
		int sr = (int) Math.ceil(r * 0.55);
		for (int dx = -sr; dx <= sr; dx++)
			for (int dz = -sr; dz <= sr; dz++) {
				if (dx * dx + dz * dz > sr * sr) continue;
				BlockPos top = base.offset(dx, 1, dz);
				for (int i = 0; i < (int) (r * 1.4) + 3; i++, top = top.below()) {
					BlockState st = level.getBlockState(top.below());
					if (st.isAir()) continue;
					if (!takes(level, p, top.below(), st)) break;
					double roll = rnd.nextDouble();
					level.setBlock(top.below(), roll < 0.35 ? Blocks.MAGMA_BLOCK.defaultBlockState() : roll < 0.7 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState(), Block.UPDATE_ALL);
					if (roll < 0.12 && level.getBlockState(top).isAir()) level.setBlock(top, Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
					break;
				}
			}
		return new int[] {chunks, gone};
	}

	/** The shockwave: every body near is thrown up and away and turned over, hurt by how near. Returns how many it threw. */
	private static int shock(ServerLevel level, ServerPlayer p, Vec3 at, double r) {
		double reach = r * WildSettings.meteorShockReach;
		int n = 0;
		for (Entity e : level.getEntities(p, new AABB(at, at).inflate(reach, reach * 0.6, reach), e -> e.isAlive() || e instanceof LivingEntity l && Corpses.is(l))) {
			Vec3 out = e.position().subtract(at).multiply(1, 0, 1);
			double dist = out.length();
			if (dist > reach) continue;
			double s = 1 - dist / reach;
			out = dist < 1e-3 ? new Vec3(1, 0, 0) : out.scale(1 / dist);
			if (e instanceof LivingEntity le) {
				double k = Mth.clamp(Math.sqrt(80 / Math.max(5, MobTraits.weight(le))), 0.3, 2.0);
				if (le.isAlive()) {
					le.setInvulnerableTime(0);
					le.hurtServer(level, level.damageSources().explosion(p, p), (float) (WildSettings.meteorDamage * (0.25 + 0.75 * s)));
				}
				Wild.push(le, le.getDeltaMovement().add(out.scale((0.7 + 1.7 * s) * k)).add(0, (0.55 + 0.95 * s) * k, 0));
				WildFx.tumble(le, out.cross(new Vec3(0, 1, 0)), (float) (18 + 34 * s), (int) (18 + 16 * s));
				if (Corpses.is(le)) Corpses.thrown(le, out, 25 * s + 5, false);
				n++;
			} else if (e instanceof ItemEntity || e instanceof FallingBlockEntity f && f.tickCount > 0) {
				Wild.push(e, e.getDeltaMovement().add(out.scale(0.5 + 1.0 * s)).add(0, 0.4 + 0.5 * s, 0));
			}
		}
		return n;
	}
}
