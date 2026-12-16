package com.sparky.lanternring;

import com.sparky.lanternring.block.BlastGlowBlock;
import com.sparky.lanternring.block.LightConstructBlock;
import com.sparky.lanternring.item.PowerRingItem;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import com.sparky.lanternring.net.RingFxPayload.Kind;

/**
 * Hard-light constructs that are tracked by the server: the DOME, which exists only while the
 * bearer holds right-click and is rebuilt each tick where they look (the SHIELD is held the same
 * way but has no blocks: clients draw it, see ShieldReflect), and the 9x9 WALL, which
 * stands for RingTuning.WALL_LIFETIME (30 seconds by default) after a click.
 */
public final class HeldConstructs {
	/** How often a held block checks that it is still being held. */
	public static final int CHECK_TICKS = 10;

	private static final int WALL_HALF = 4;
	private static final int WALL_DISTANCE = 3;
	private static final double DOME_RADIUS = 4.5;
	/** Extra radius, and how far the cap's edge spreads (as cos), once fully crouched. */
	private static final double DOME_CROUCH_RADIUS = 2.0;
	private static final double DOME_CROUCH_SPREAD = 0.45;
	/** How fast the dome grows or shrinks per tick when crouching starts or stops (0..1). */
	private static final double DOME_GROW_RATE = 0.1;
	/** cos of the cap's half-angle; 0.4 makes the cap about 30% of a full sphere. */
	private static final double DOME_COS = 0.4;
	private static final float DEBRIS_CHANCE = 0.3f;
	/** Holding the Shield drains 1 point every this many ticks (the Dome drains 1 a tick). */
	public static final int SHIELD_DRAIN_INTERVAL = 2;

	private static final class Held {
		ServerLevel level;
		/** Whose dome it is, so it can be dismissed into their ring. */
		Player bearer;
		RingMode mode;
		final Set<BlockPos> blocks = new HashSet<>();
		long lastTick;
		/** 0 = normal dome, 1 = fully expanded by crouching. */
		double spread;
	}

	/** A construct that stands for a while (the Wall, the Bridge), then is dismissed into its bearer's ring. */
	private record Wall(ServerLevel level, UUID bearer, Set<BlockPos> blocks, long expires) {
	}

	/**
	 * A Wall being drawn: right-click pins its middle where you aim, and while it is held the wall
	 * grows to how far the crosshair has been dragged from there, in the plane facing the way you
	 * looked when you clicked (so it tilts with your aim: up for a roof, down for a ramp).
	 */
	private static final class Draft {
		ServerLevel level;
		Vec3 anchor;
		Vec3 normal;
		/** Across the wall (always level) and up it (tilted with the aim). */
		Vec3 across;
		Vec3 up;
		/** The wall's half size now, and the half size the drag asks for. */
		double half;
		double target = WALL_DRAW_MIN;
		/** Pinned on the ground: the wall stands up from there (bottom edge on the ground) instead of centring on it. */
		boolean grounded;
		final Set<BlockPos> blocks = new HashSet<>();
		long lastTick;
	}

	/** A drawn Wall's half size: at least this (3x3), at most this (17x17). */
	public static final double WALL_DRAW_MIN = 1;
	public static final double WALL_DRAW_MAX = 8;
	/** How fast the drawn wall grows towards the dragged size, blocks a tick. */
	private static final double WALL_DRAW_GROW = 0.9;
	/** How far away a Wall can be pinned, and where it goes when the aim hits nothing. */
	private static final double WALL_DRAW_REACH = 32;
	private static final double WALL_DRAW_FREE = 6;

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, Draft> DRAFTS = new HashMap<>();
	private static final List<Wall> WALLS = new ArrayList<>();

	private HeldConstructs() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HeldConstructs::cleanup);
		// Leaving the world: take every dome and wall down now. Kept, they would point at the closed
		// world and the next world's first tick would wait on it forever.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Held held : HELD.values()) {
				if (held.level != null) held.blocks.forEach(pos -> removeIfLoaded(held.level, pos));
			}
			for (Wall wall : WALLS) wall.blocks.forEach(pos -> removeIfLoaded(wall.level, pos));
			for (Draft draft : DRAFTS.values()) {
				if (draft.level != null) draft.blocks.forEach(pos -> removeIfLoaded(draft.level, pos));
			}
			DRAFTS.clear();
			HELD.clear();
			WALLS.clear();
		});
	}

	public static boolean isHeldMode(RingMode mode) {
		return mode == RingMode.DOME || mode == RingMode.SHIELD;
	}

	public static boolean isLive(ServerLevel level, BlockPos pos) {
		for (Held held : HELD.values()) {
			if (held.level == level && held.blocks.contains(pos)) return true;
		}
		for (Wall wall : WALLS) {
			if (wall.level == level && wall.blocks.contains(pos)) return true;
		}
		for (Draft draft : DRAFTS.values()) {
			if (draft.level == level && draft.blocks.contains(pos)) return true;
		}
		return Dismissal.isPending(level, pos) || Anvils.isLive(level, pos) || Builds.isLive(level, pos) || CrystalPrisons.isLive(level, pos)
				|| GreenFortress.isLive(level, pos);
	}

	/**
	 * Whether a punch may shatter the construct block at pos (HitEffects): not a held dome or a wall still being
	 * drawn (they'd only form again), nor anything mid-way (going back into a ring, a falling anvil, a build or a
	 * crystal prison, which break their own way).
	 */
	public static boolean shatterable(ServerLevel level, BlockPos pos) {
		for (Held held : HELD.values()) {
			if (held.level == level && held.blocks.contains(pos)) return false;
		}
		for (Draft draft : DRAFTS.values()) {
			if (draft.level == level && draft.blocks.contains(pos)) return false;
		}
		return !Dismissal.isPending(level, pos) && !Anvils.isLive(level, pos) && !Builds.isLive(level, pos) && !CrystalPrisons.isLive(level, pos);
	}

	/** Called every tick while the ring is held in DOME or SHIELD mode. */
	public static void tick(ServerPlayer player, RingMode mode, ItemStack ring) {
		ServerLevel level = player.level();
		Held held = HELD.computeIfAbsent(player.getUUID(), id -> new Held());
		if (held.level != null && (held.level != level || held.mode != mode)) clear(held);
		held.level = level;
		held.bearer = player;
		held.mode = mode;
		held.lastTick = level.getGameTime();

		double target = com.sparky.lanternring.ShiftKey.held(player) ? 1 : 0;
		held.spread += Math.clamp(target - held.spread, -DOME_GROW_RATE, DOME_GROW_RATE);
		boolean shield = mode == RingMode.SHIELD;
		// The Shield is drawn by each client (RiotShields), so it places no blocks.
		Map<BlockPos, BlockState> want = shield ? Map.of() : dome(player, level, held.spread);
		if (!shield && held.blocks.isEmpty()) WhatsNew.done(player, "mode.dome");
		Set<BlockPos> next = new HashSet<>();
		for (Map.Entry<BlockPos, BlockState> e : want.entrySet()) {
			BlockPos pos = e.getKey();
			BlockState current = level.getBlockState(pos);
			if ((held.blocks.contains(pos) || Dismissal.reclaim(level, pos)) && current.is(e.getValue().getBlock())) {
				if (current != e.getValue()) level.setBlock(pos, e.getValue(), 2);
				next.add(pos);
			} else if (canFill(level, player, pos, current, e.getValue())) {
				ReplacedBlocks.remember(level, pos, current);
				level.setBlock(pos, e.getValue(), 3);
				next.add(pos);
			}
		}
		for (BlockPos pos : held.blocks) {
			if (!next.contains(pos)) removeIfOurs(level, pos);
		}
		held.blocks.clear();
		held.blocks.addAll(next);

		if (shield) ShieldReflect.tick(level, player);
		else player.resetFallDistance();
		if (!player.isCreative() && (!shield || level.getGameTime() % SHIELD_DRAIN_INTERVAL == 0)) {
			PowerRingItem.setCharge(ring, PowerRingItem.getCharge(ring) - 1);
			if (PowerRingItem.getCharge(ring) == 0) player.stopUsingItem();
		}
	}

	public static void release(Player player) {
		Held held = HELD.remove(player.getUUID());
		if (held == null) return;
		if (held.level != null) {
			if (held.mode == RingMode.SHIELD) RingSounds.shieldDown(held.level, player);
			else RingSounds.domeDown(held.level, player);
		}
		clear(held);
	}

	/** The dome comes apart from its far edge and its light goes back into the ring. */
	private static void clear(Held held) {
		Dismissal.blocks(held.level, held.bearer, held.blocks, HeldConstructs::ours);
		held.blocks.clear();
	}

	private static boolean ours(BlockState state) {
		return state.is(ModRegistry.LIGHT_CONSTRUCT) || state.is(ModRegistry.CONSTRUCT_BRICK);
	}

	/**
	 * Keeps hard-light blocks (placed HELD) standing for {@code ticks}, then dismisses them into
	 * the bearer's ring. Register before placing, so the blocks' own checks find them.
	 */
	public static Set<BlockPos> stand(ServerLevel level, Player bearer, int ticks) {
		Set<BlockPos> blocks = new HashSet<>();
		WALLS.add(new Wall(level, bearer.getUUID(), blocks, level.getGameTime() + ticks));
		return blocks;
	}

	/** A standing construct registered with stand() now lasts {@code ticks} from now instead. */
	public static void restand(Set<BlockPos> blocks, int ticks) {
		for (int i = 0; i < WALLS.size(); i++) {
			Wall wall = WALLS.get(i);
			if (wall.blocks == blocks) {
				WALLS.set(i, new Wall(wall.level, wall.bearer, blocks, wall.level.getGameTime() + ticks));
				return;
			}
		}
	}

	private static void removeIfLoaded(ServerLevel level, BlockPos pos) {
		if (level.isLoaded(pos)) removeIfOurs(level, pos);
	}

	private static void removeIfOurs(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (ours(state)) {
			ReplacedBlocks.restore(level, pos);
		}
	}

	/**
	 * Drop constructs whose bearer stopped holding them without a release (item switched, logged
	 * out...), and walls whose time is up.
	 */
	private static void cleanup(MinecraftServer server) {
		for (Iterator<Wall> it = WALLS.iterator(); it.hasNext(); ) {
			Wall wall = it.next();
			if (wall.level.getGameTime() < wall.expires) continue;
			it.remove();
			List<BlockPos> free = new ArrayList<>();
			for (BlockPos pos : wall.blocks) {
				if (!isLive(wall.level, pos)) free.add(pos);
			}
			Dismissal.blocks(wall.level, server.getPlayerList().getPlayer(wall.bearer), free, HeldConstructs::ours);
		}
		for (Iterator<Map.Entry<UUID, Draft>> it = DRAFTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Draft> e = it.next();
			Draft draft = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			boolean stillHolding = player != null && player.isUsingItem()
					&& player.getUseItem().getItem() instanceof PowerRingItem
					&& draft.level.getGameTime() - draft.lastTick <= 2;
			if (!stillHolding) {
				Dismissal.blocks(draft.level, player, draft.blocks, HeldConstructs::ours);
				it.remove();
			}
		}
		for (Iterator<Map.Entry<UUID, Held>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Held> e = it.next();
			Held held = e.getValue();
			if (held.level == null) {
				it.remove();
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			boolean stillHolding = player != null && player.isUsingItem()
					&& player.getUseItem().getItem() instanceof PowerRingItem
					&& held.level.getGameTime() - held.lastTick <= 2;
			if (!stillHolding) {
				clear(held);
				it.remove();
			}
		}
	}

	private static boolean canFill(ServerLevel level, Player player, BlockPos pos, BlockState current, BlockState placing) {
		return current.canBeReplaced() && level.mayInteract(player, pos)
				&& level.isUnobstructed(placing, pos, CollisionContext.empty());
	}

	// ---- drawing a Wall --------------------------------------------------------------------

	/** Charge for a drawn wall this many blocks across: the mode's cost for 9x9, by area. */
	public static int wallCost(int side) {
		return Math.max(10, (int) Math.round(RingMode.WALL.cost * side * side / 81.0));
	}

	/** The side of a drawn wall with this half size (3 to 17, always odd). */
	public static int wallSide(double half) {
		return 2 * (int) Math.round(Math.max(WALL_DRAW_MIN, half)) + 1;
	}

	/** Right-click in Wall mode: pins the wall's middle where the player aims, and a small wall appears. */
	public static void beginWall(ServerPlayer player) {
		ServerLevel level = player.level();
		cancelWall(player);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(WALL_DRAW_REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Draft draft = new Draft();
		draft.level = level;
		draft.anchor = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(WALL_DRAW_FREE))
				: Vec3.atCenterOf(hit.getBlockPos().relative(hit.getDirection()));
		draft.normal = look;
		draft.grounded = hit.getType() != HitResult.Type.MISS && hit.getDirection() == Direction.UP;
		Vec3 across = look.cross(new Vec3(0, 1, 0));
		if (across.lengthSqr() < 1.0e-4) {
			// Looking straight up or down: across is the way the body faces' right.
			Direction side = player.getDirection().getClockWise();
			across = new Vec3(side.getStepX(), 0, side.getStepZ());
		}
		draft.across = across.normalize();
		draft.up = draft.across.cross(look).normalize();
		draft.half = 0.5;
		draft.lastTick = level.getGameTime();
		DRAFTS.put(player.getUUID(), draft);
		RingFx.send(level, Kind.CONSTRUCT, RingPowers.handPos(player), draft.anchor);
	}

	/** Every tick right-click is held in Wall mode: the wall grows (or shrinks) to the dragged size. */
	public static void wallTick(ServerPlayer player, ItemStack ring) {
		Draft draft = DRAFTS.get(player.getUUID());
		if (draft == null || draft.level != player.level()) return;
		ServerLevel level = draft.level;
		draft.lastTick = level.getGameTime();
		// Where the crosshair crosses the wall's plane; how far that is from the middle is the size.
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		double facing = look.dot(draft.normal);
		if (facing > 0.05) {
			double t = draft.anchor.subtract(eye).dot(draft.normal) / facing;
			if (t > 0) {
				Vec3 on = eye.add(look.scale(t));
				draft.target = Mth.clamp(on.distanceTo(draft.anchor), WALL_DRAW_MIN, WALL_DRAW_MAX);
			}
		}
		double was = draft.half;
		draft.half += Mth.clamp(draft.target - draft.half, -2 * WALL_DRAW_GROW, WALL_DRAW_GROW);
		int side = wallSide(draft.half);
		if (wallSide(was) != side || was < WALL_DRAW_MIN) {
			int cost = wallCost(side);
			player.sendOverlayMessage(Component.translatable("message.lanternring.wall_size", side, side, BlastDrills.percent(cost))
					.withStyle(!player.isCreative() && PowerRingItem.getCharge(ring) < cost ? ChatFormatting.RED : Corps.of(ring).chat));
		}

		BlockState brick = Corps.state(ModRegistry.CONSTRUCT_BRICK);
		double half = side / 2.0 - 0.5;
		Set<BlockPos> want = new HashSet<>();
		// On the ground it rises from the spot you pinned, so none of it is lost in the ground.
		Vec3 middle = draft.grounded ? draft.anchor.add(draft.up.scale(half)) : draft.anchor;
		for (double a = -half; a <= half + 1.0e-6; a += 0.5) {
			for (double b = -half; b <= half + 1.0e-6; b += 0.5) {
				want.add(BlockPos.containing(middle.add(draft.across.scale(a)).add(draft.up.scale(b))));
			}
		}
		Set<BlockPos> next = new HashSet<>();
		for (BlockPos pos : want) {
			BlockState current = level.getBlockState(pos);
			if (draft.blocks.contains(pos) && current.is(brick.getBlock())) {
				next.add(pos);
			} else if (canFill(level, player, pos, current, brick)) {
				ReplacedBlocks.remember(level, pos, current);
				level.setBlock(pos, brick, 3);
				next.add(pos);
			}
		}
		for (BlockPos pos : draft.blocks) {
			if (!next.contains(pos)) removeIfOurs(level, pos);
		}
		draft.blocks.clear();
		draft.blocks.addAll(next);
	}

	/**
	 * Right-click let go in Wall mode: the drawn wall stands for RingTuning.WALL_LIFETIME, paid for
	 * by its size. Without the charge for it, it comes apart again.
	 *
	 * @return whether a wall went up
	 */
	public static boolean finishWall(ServerPlayer player, ItemStack ring) {
		Draft draft = DRAFTS.remove(player.getUUID());
		if (draft == null) return false;
		int cost = wallCost(wallSide(draft.half));
		if (draft.blocks.isEmpty() || (!player.isCreative() && PowerRingItem.getCharge(ring) < cost)) {
			if (!draft.blocks.isEmpty()) player.sendOverlayMessage(Component.translatable("message.lanternring.no_charge").withStyle(ChatFormatting.RED));
			Dismissal.blocks(draft.level, player, draft.blocks, HeldConstructs::ours);
			return false;
		}
		if (!player.isCreative()) PowerRingItem.setCharge(ring, PowerRingItem.getCharge(ring) - cost);
		stand(draft.level, player, RingTuning.WALL_LIFETIME.ticks()).addAll(draft.blocks);
		WhatsNew.done(player, "mode.wall.drag");
		RingSounds.wall(draft.level, BlockPos.containing(draft.anchor));
		return true;
	}

	/** The wall being drawn (if any) comes apart without going up. */
	public static void cancelWall(Player player) {
		Draft draft = DRAFTS.remove(player.getUUID());
		if (draft != null) Dismissal.blocks(draft.level, player, draft.blocks, HeldConstructs::ours);
	}

	/**
	 * Puts up a flat, upright 9x9 wall of glowing construct bricks WALL_DISTANCE blocks in front of
	 * the player, square to the way they face, standing on the ground at their feet. It stays for
	 * RingTuning.WALL_LIFETIME; blocks already in the way are left alone.
	 *
	 * @return how many blocks were placed
	 */
	public static int placeWall(ServerLevel level, Player player) {
		Direction forward = player.getDirection();
		Direction right = forward.getClockWise();
		BlockPos base = player.blockPosition().relative(forward, WALL_DISTANCE);
		BlockState brick = Corps.state(ModRegistry.CONSTRUCT_BRICK);
		int top = 2 * WALL_HALF;
		Set<BlockPos> placed = stand(level, player, RingTuning.WALL_LIFETIME.ticks());
		for (int across = -WALL_HALF; across <= WALL_HALF; across++) {
			for (int up = 0; up <= top; up++) {
				BlockPos pos = base.relative(right, across).above(up);
				BlockState was = level.getBlockState(pos);
				if (!canFill(level, player, pos, was, brick)) continue;
				ReplacedBlocks.remember(level, pos, was);
				placed.add(pos);
				level.setBlock(pos, brick, 3);
			}
		}
		if (placed.isEmpty()) WALLS.removeLast();
		return placed.size();
	}

	/**
	 * A curved shell of see-through hard light, about 30% of a sphere, centred on the player and facing where they look. It
	 * breaks every block it touches except unbreakable ones (bedrock), but never digs below the
	 * player's feet, and it is never built below them either (J: "the dome should not continue under ground"):
	 * its lowest blocks sit at foot level, so it never runs down into a pit or the ground. Crouching
	 * ({@code spread} rising to 1) pushes it further out and spreads its edge wider.
	 */
	private static Map<BlockPos, BlockState> dome(ServerPlayer player, ServerLevel level, double spread) {
		double radius = DOME_RADIUS + DOME_CROUCH_RADIUS * spread;
		double cos = DOME_COS - DOME_CROUCH_SPREAD * spread;
		Vec3 look = player.getLookAngle();
		Vec3 center = player.position().add(0, 1.0, 0);
		int feetY = player.blockPosition().getY();
		BlockState inner = Corps.state(ModRegistry.LIGHT_CONSTRUCT).setValue(LightConstructBlock.HELD, true);
		BlockState rim = inner.setValue(LightConstructBlock.RIM, true);
		Map<BlockPos, BlockState> shell = new HashMap<>();
		BlockPos c = BlockPos.containing(center);
		int r = (int) Math.ceil(radius + 2);
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					BlockPos pos = c.offset(dx, dy, dz);
					Vec3 v = Vec3.atCenterOf(pos).subtract(center);
					double d = v.length();
					if (d < radius - 0.5 || d > radius + 1.5) continue;
					double facing = v.dot(look) / d;
					if (facing < cos - 0.05) continue;
					// Break what the shell touches, straight on or diagonally, at or above foot level.
					if (pos.getY() >= feetY) breakBlock(level, player, pos);
					if (d <= radius + 0.5 && facing >= cos && pos.getY() >= feetY) {
						// The outer band of the cap glows like a wall's outline.
						shell.put(pos, facing < cos + 0.12 ? rim : inner);
					}
				}
			}
		}
		return shell;
	}

	private static void breakBlock(ServerLevel level, Player player, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || state.is(ModRegistry.CONSTRUCT_BRICK) || state.is(ModRegistry.LIGHT_CONSTRUCT) || state.getBlock() instanceof BlastGlowBlock
				|| !state.getFluidState().isEmpty() && state.canBeReplaced()) {
			return;
		}
		if (state.getDestroySpeed(level, pos) < 0 || !level.mayInteract(player, pos)) return;
		level.destroyBlock(pos, false);
		debris(level, pos, state);
	}

	/** Block-matching crumbs for about 30% of destroyed blocks, so big digs stay light. */
	public static void debris(ServerLevel level, BlockPos pos, BlockState state) {
		if (level.getRandom().nextFloat() >= DEBRIS_CHANCE) return;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.3, 0.3, 0.3, 0.05);
	}
}
