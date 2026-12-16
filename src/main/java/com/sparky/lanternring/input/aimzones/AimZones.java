package com.sparky.lanternring.input.aimzones;

import com.sparky.lanternring.LanternRing;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 AIM ZONES (🌳 TREERIP; J, 16 Dec: "i should be able to determine which part of my fov would begin switching between what
 * my things do"): one shared answer to "what does this click mean, for what I am looking at". Each player sizes his own zones
 * (the Aim zones screen, U): a tree is grabbed when the crosshair passes within {@code treeGrab} blocks of its trunk; a mob is
 * in the mob zone when it is within {@code mobDeg} degrees of the crosshair; anything else falls to what he holds. A power
 * that wants the mob zone claims it ({@link #claimMobZone}; Doom's right click when it lands), so the same button beams a mob
 * and rips a tree just off it, by where he looks. The client works it out to draw the zones and pick the action; the server
 * works it out again with the player's own sizes (sent on join and on every change) before anything happens.
 */
public final class AimZones {
	public enum Kind {
		TREE, MOB, ITEM
	}

	/** One player's zone sizes. {@code overlay}: 0 off, 1 the zone you are using, 2 all of them. */
	public record Sizes(float treeGrab, float treeReach, float mobDeg, float mobReach, int overlay) {
		public static final Sizes DEFAULT = new Sizes(2.5f, 24f, 9f, 48f, 1);
		public static final float GRAB_MAX = 8, REACH_MAX = 64, DEG_MAX = 60, MOB_REACH_MAX = 128;

		public Sizes clamp() {
			return new Sizes(Mth.clamp(treeGrab, 0, GRAB_MAX), Mth.clamp(treeReach, 2, REACH_MAX), Mth.clamp(mobDeg, 0, DEG_MAX),
					Mth.clamp(mobReach, 2, MOB_REACH_MAX), Mth.clamp(overlay, 0, 2));
		}

		public Sizes withTreeGrab(float v) {
			return new Sizes(v, treeReach, mobDeg, mobReach, overlay).clamp();
		}

		public Sizes withTreeReach(float v) {
			return new Sizes(treeGrab, v, mobDeg, mobReach, overlay).clamp();
		}

		public Sizes withMobDeg(float v) {
			return new Sizes(treeGrab, treeReach, v, mobReach, overlay).clamp();
		}

		public Sizes withMobReach(float v) {
			return new Sizes(treeGrab, treeReach, mobDeg, v, overlay).clamp();
		}

		public Sizes withOverlay(int v) {
			return new Sizes(treeGrab, treeReach, mobDeg, mobReach, v).clamp();
		}
	}

	/** What a click means now: the kind, the tree log nearest the crosshair (or null), the mob (or null), how far off the aim. */
	public record Target(Kind kind, BlockPos log, Entity mob, double off) {
		public static final Target NONE = new Target(Kind.ITEM, null, null, 0);
	}

	/** A power that wants the mob zone (it gets the click when a mob is in it and {@link #wants} says yes). */
	public interface MobAction {
		boolean wants(Player p, Entity mob);
	}

	/** The client player to server: his zone sizes. */
	public record ZonesPayload(float treeGrab, float treeReach, float mobDeg, float mobReach, int overlay) implements CustomPacketPayload {
		public static final Type<ZonesPayload> TYPE = new Type<>(LanternRing.id("aim_zones"));
		public static final StreamCodec<FriendlyByteBuf, ZonesPayload> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, ZonesPayload::treeGrab,
				ByteBufCodecs.FLOAT, ZonesPayload::treeReach, ByteBufCodecs.FLOAT, ZonesPayload::mobDeg, ByteBufCodecs.FLOAT, ZonesPayload::mobReach,
				ByteBufCodecs.VAR_INT, ZonesPayload::overlay, ZonesPayload::new);

		public static ZonesPayload of(Sizes s) {
			return new ZonesPayload(s.treeGrab, s.treeReach, s.mobDeg, s.mobReach, s.overlay);
		}

		public Sizes sizes() {
			return new Sizes(treeGrab, treeReach, mobDeg, mobReach, overlay).clamp();
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Sizes> SIZES = new ConcurrentHashMap<>();
	private static final List<MobAction> MOB_ACTIONS = new CopyOnWriteArrayList<>();
	/** The client's own sizes (set by the client; the server side of singleplayer still reads its map). */
	public static Function<Player, Sizes> clientSizes = p -> null;

	private AimZones() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(ZonesPayload.TYPE, ZonesPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ZonesPayload.TYPE, (m, ctx) -> SIZES.put(ctx.player().getUUID(), m.sizes()));
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> SIZES.remove(h.player.getUUID()));
	}

	/** A player's sizes: his own as he last sent them (server), or as set on this client. */
	public static Sizes of(Player p) {
		if (p.level().isClientSide()) {
			Sizes s = clientSizes.apply(p);
			if (s != null) return s;
		}
		return SIZES.getOrDefault(p.getUUID(), Sizes.DEFAULT);
	}

	/** Sets a player's sizes on the server (tests, commands). */
	public static void set(Player p, Sizes s) {
		SIZES.put(p.getUUID(), s.clamp());
	}

	public static void claimMobZone(MobAction a) {
		MOB_ACTIONS.add(a);
	}

	/** Does any power want the mob zone for this mob now? */
	public static boolean mobZoneClaimed(Player p, Entity mob) {
		for (MobAction a : MOB_ACTIONS) if (a.wants(p, mob)) return true;
		return false;
	}

	/** The living mob nearest the crosshair (by angle) within {@code deg} degrees and {@code reach} blocks, in sight, or null. */
	public static LivingEntity mobInZone(Player p, Level level, double reach, double deg) {
		if (deg <= 0 || reach <= 0) return null;
		Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
		double cos = Math.cos(Math.toRadians(deg));
		AABB box = new AABB(eye, eye.add(look.scale(reach))).inflate(reach * Math.sin(Math.toRadians(Math.min(89, deg))) + 1);
		LivingEntity best = null;
		double bestCos = cos;
		for (Entity e : level.getEntities(p, box, x -> x instanceof LivingEntity l && l.isAlive() && !x.isSpectator() && !(x instanceof Player pl && pl.isCreative()))) {
			Vec3 c = e.getBoundingBox().getCenter(), to = c.subtract(eye);
			double d = to.length();
			if (d > reach || d < 0.5) continue;
			// The angle to the nearest point of its box, so a big mob counts as soon as its edge is in the zone.
			double half = Math.max(e.getBbWidth(), e.getBbHeight()) * 0.5;
			double off = Math.acos(Mth.clamp(to.dot(look) / d, -1, 1)) - Math.atan2(half, d);
			double c2 = Math.cos(Math.max(0, off));
			if (c2 < bestCos) continue;
			if (level.clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.BLOCK) continue;
			best = (LivingEntity) e;
			bestCos = c2;
		}
		return best;
	}

	private static boolean treeBlock(BlockState s) {
		return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES);
	}

	/**
	 * The log nearest the crosshair ray within {@code grab} blocks of it and {@code reach} of the eye, not behind a wall, with
	 * how far off the ray it is (0 when the crosshair is on the tree itself, its log or its leaves); null when there is none.
	 */
	public static Target treeInZone(Player p, Level level, double reach, double grab) {
		Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		double wall = reach;
		if (hit.getType() == HitResult.Type.BLOCK) {
			BlockState s = level.getBlockState(hit.getBlockPos());
			if (s.is(BlockTags.LOGS)) return new Target(Kind.TREE, hit.getBlockPos().immutable(), null, 0);
			if (s.is(BlockTags.LEAVES)) {
				BlockPos log = logNear(level, hit.getBlockPos(), 6);
				if (log != null) return new Target(Kind.TREE, log, null, 0);
			}
			if (!treeBlock(s)) wall = hit.getLocation().distanceTo(eye);
		}
		if (grab <= 0) return null;
		Vec3 end = eye.add(look.scale(Math.min(reach, wall + grab)));
		AABB box = new AABB(eye, end).inflate(grab + 0.5);
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE, bestOff = 0;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int x0 = Mth.floor(box.minX), y0 = Mth.floor(box.minY), z0 = Mth.floor(box.minZ), x1 = Mth.floor(box.maxX), y1 = Mth.floor(box.maxY), z1 = Mth.floor(box.maxZ);
		for (int x = x0; x <= x1; x++)
			for (int z = z0; z <= z1; z++)
				for (int y = y0; y <= y1; y++) {
					m.set(x, y, z);
					if (!level.getBlockState(m).is(BlockTags.LOGS)) continue;
					Vec3 c = new Vec3(x + 0.5, y + 0.5, z + 0.5);
					double t = c.subtract(eye).dot(look);
					if (t < 0.5 || t > wall + 0.9) continue;
					double off = Math.max(0, c.distanceTo(eye.add(look.scale(t))) - 0.5);
					if (off > grab) continue;
					double score = off + t * 0.02;
					if (score < bestScore) {
						bestScore = score;
						best = m.immutable();
						bestOff = off;
					}
				}
		return best == null ? null : new Target(Kind.TREE, best, null, bestOff);
	}

	/** The nearest log to {@code from} within {@code r} blocks (leaves to their tree). */
	public static BlockPos logNear(Level level, BlockPos from, int r) {
		BlockPos best = null;
		double bd = Double.MAX_VALUE;
		for (BlockPos q : BlockPos.betweenClosed(from.offset(-r, -r, -r), from.offset(r, r, r))) {
			if (!level.getBlockState(q).is(BlockTags.LOGS)) continue;
			double d = q.distSqr(from);
			if (d < bd) {
				bd = d;
				best = q.immutable();
			}
		}
		return best;
	}

	/**
	 * What a click means for {@code p} now. The crosshair on a tree is the tree; a mob in the mob zone that a power claims is
	 * that power's; then a tree within grab; then a mob in the zone nobody claims (callers may aim at it); else the held item.
	 */
	public static Target resolve(Player p, Level level, Sizes s) {
		Target tree = treeInZone(p, level, s.treeReach(), s.treeGrab());
		if (tree != null && tree.off() == 0) return tree;
		LivingEntity mob = mobInZone(p, level, s.mobReach(), s.mobDeg());
		if (mob != null && mobZoneClaimed(p, mob)) return new Target(Kind.MOB, null, mob, 0);
		if (tree != null) return tree;
		if (mob != null) return new Target(Kind.MOB, null, mob, 0);
		return Target.NONE;
	}

	/** Shorthand for {@link #resolve} with the player's own sizes. */
	public static Target resolve(Player p) {
		return resolve(p, p.level(), of(p));
	}
}
