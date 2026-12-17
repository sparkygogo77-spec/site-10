package com.sparky.lanternring.trees.rip;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.input.aimzones.AimZones;
import com.sparky.lanternring.net.TuningNet;
import com.sparky.lanternring.toolkit.ToolSounds;
import com.sparky.lanternring.toolkit.TreeFell;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP (J, 16 Dec 2026: "trees ... ripped out of the ground ... a pointed end ... hovers in your view ... thrown with the
 * weight of the tree and pierce mobs"): the power. With an empty hand, the use button on a tree (or just off it, inside his
 * tree grab zone) tears it out by the roots; small trees hover in a fan ahead of him, point toward his aim; the attack button
 * throws the middle one (at the mob in his mob zone, if one is there). A redwood (a trunk two across, or a giant) is too
 * heavy to throw: he drags it, the attack button swings it, the use button lets it go. Sneak + use lets everything go.
 * Every number is in {@link RipTuning}; what a click means comes from {@link AimZones}; what the world feels, {@link Reactions}.
 */
public final class TreeRip {
	public static final EntityType<RippedTree> RIPPED_TREE = entity("ripped_tree",
			EntityType.Builder.<RippedTree>of(RippedTree::new, MobCategory.MISC).sized(0.6f, 0.6f).noLootTable().noSummon().fireImmune()
					.clientTrackingRange(12).updateInterval(1));
	public static final Identifier DRAG_SLOW = LanternRing.id("tree_rip_drag");

	private static final Map<UUID, List<RippedTree>> HELD = new HashMap<>();

	private TreeRip() {
	}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> b) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.build(key));
	}

	public static void register() {
		RipTuning.load();
		AimZones.register();
		RipNet.register();
		Reactions.register();
		commands();
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			synchronized (HELD) {
				HELD.clear();
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> dropAll(h.player));
	}

	// ---- who holds what ----

	private static List<RippedTree> list(Player p) {
		synchronized (HELD) {
			List<RippedTree> l = HELD.computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
			l.removeIf(t -> t.isRemoved() || (t.state() != RippedTree.RISING && t.state() != RippedTree.HELD && t.state() != RippedTree.DRAGGED));
			return new ArrayList<>(l);
		}
	}

	/** The small trees he holds (rising or held), in slot order. */
	public static List<RippedTree> held(Player p) {
		List<RippedTree> out = new ArrayList<>();
		for (RippedTree t : list(p)) if (t.state() != RippedTree.DRAGGED && !(t.state() == RippedTree.RISING && t.massive())) out.add(t);
		out.sort(Comparator.comparingInt(RippedTree::slot));
		return out;
	}

	public static int heldCount(Player p) {
		return held(p).size();
	}

	/** The massive chunk he drags (or is tearing out), or null. */
	public static RippedTree dragged(Player p) {
		for (RippedTree t : list(p)) if (t.state() == RippedTree.DRAGGED || (t.state() == RippedTree.RISING && t.massive())) return t;
		return null;
	}

	static void forget(RippedTree t) {
		synchronized (HELD) {
			for (List<RippedTree> l : HELD.values()) l.remove(t);
		}
	}

	/** Packs the fan again: slots 0..n-1 in the order they were. */
	static void reslot(ServerPlayer p) {
		List<RippedTree> h = held(p);
		for (int i = 0; i < h.size(); i++) if (h.get(i).slot() != i) h.get(i).slot(i);
	}

	/** Dragging a massive chunk slows his walk. */
	static void slow(ServerPlayer p, boolean on) {
		AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		boolean has = a.getModifier(DRAG_SLOW) != null;
		if (on && !has) a.addTransientModifier(new AttributeModifier(DRAG_SLOW, RipTuning.MASSIVE_SLOW.get() - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else if (!on && has && dragged(p) == null) a.removeModifier(DRAG_SLOW);
	}

	// ---- input ----

	/** May {@code p} use the power now (the power on, and his hand empty if that is asked)? */
	public static boolean canUse(Player p) {
		return RipTuning.POWER.on() && !p.isSpectator() && (!RipTuning.EMPTY_HAND.on() || p.getMainHandItem().isEmpty());
	}

	public static void input(ServerPlayer p, int action) {
		if (!RipTuning.POWER.on()) return;
		switch (action) {
			case RipNet.Input.RIP -> use(p);
			case RipNet.Input.THROW -> attack(p);
			case RipNet.Input.DROP -> dropAll(p);
			default -> {
			}
		}
	}

	/** The use button: let a dragged chunk go; else rip the tree in his tree zone; sneaking with nothing there, let all go. */
	public static void use(ServerPlayer p) {
		RippedTree big = dragged(p);
		if (big != null) {
			if (big.state() == RippedTree.DRAGGED) letGo(p, big);
			return;
		}
		if (!canUse(p)) return;
		AimZones.Target t = AimZones.resolve(p);
		if (t.kind() == AimZones.Kind.TREE && t.log() != null) {
			if (rip(p, t.log()) == null) p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 0.8f, 0.6f);
		} else if (p.isShiftKeyDown()) dropAll(p);
	}

	/** The attack button: swing a dragged chunk, or throw a held tree. */
	public static void attack(ServerPlayer p) {
		RippedTree big = dragged(p);
		if (big != null) {
			if (big.swing(p)) fx(p, RipNet.Fx.SWING, 1f, big.position());
			return;
		}
		throwOne(p);
	}

	// ---- rip ----

	/** The lowest log of the trunk {@code log} is part of. */
	public static BlockPos foot(ServerLevel level, BlockPos log) {
		BlockPos b = log;
		for (int i = 0; i < 64 && TreeFell.isLog(level, b.below()); i++) b = b.below();
		return b;
	}

	/** Tears the tree {@code log} belongs to out of the ground for {@code p}; null when it can't (not a tree, hands full, too far). */
	public static RippedTree rip(ServerPlayer p, BlockPos log) {
		ServerLevel level = p.level();
		double reach = Math.max(RipTuning.REACH.get(), 4) + 3;
		if (log.distToCenterSqr(p.getEyePosition()) > reach * reach || !TreeFell.isLog(level, log)) return null;
		if (dragged(p) != null) return null;
		int small = heldCount(p);
		BlockPos base = foot(level, log);
		TreeFell.Tree tree = TreeFell.find(level, base);
		if (tree == null) return null;
		int logs = tree.layer().size() + tree.logs().size();
		boolean massive = tree.layer().size() >= RipTuning.MASSIVE_WIDE.i() || logs > RipTuning.SPEAR_MAX_LOGS.i();
		if (massive && (!RipTuning.MASSIVE_ON.on() || small > 0)) return null;
		if (!massive && small >= RipTuning.MAX_HELD.i()) return null;
		BlockState logState = TreeFell.real(level, base);
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		double cx = 0, cz = 0;
		for (BlockPos q : tree.layer()) {
			minX = Math.min(minX, q.getX());
			minZ = Math.min(minZ, q.getZ());
			cx += q.getX() + 0.5;
			cz += q.getZ() + 0.5;
		}
		cx /= tree.layer().size();
		cz /= tree.layer().size();
		BlockPos corner = new BlockPos(minX, base.getY(), minZ);
		float wide = tree.layer().size() >= 4 ? 2 : 1;
		RandomSource r = level.getRandom();
		TreeRoots.Ball ball = TreeRoots.grow(level, tree.layer(), logState, TreeRoots.seed(base));
		// The crown: the leaves nearest the branches stay on; the rest are shaken off in the tear.
		List<BlockPos> allLogs = new ArrayList<>(tree.layer());
		allLogs.addAll(tree.logs());
		List<BlockPos> leaves = new ArrayList<>(tree.leaves());
		Map<BlockPos, Double> near = new HashMap<>();
		for (BlockPos lf : leaves) {
			double best = Double.MAX_VALUE;
			for (BlockPos lg : allLogs) best = Math.min(best, lf.distSqr(lg));
			near.put(lf, best + r.nextDouble() * 2.5);
		}
		leaves.sort(Comparator.comparingDouble(near::get));
		int keep = (int) Math.round(leaves.size() * RipTuning.LEAVES_KEPT.get());
		List<BlockPos> kept = leaves.subList(0, keep), shed = leaves.subList(keep, leaves.size());
		List<RippedTree.Piece> pieces = new ArrayList<>();
		double tonnes = 0;
		for (BlockPos q : allLogs) {
			pieces.add(piece(TreeFell.real(level, q), q, corner, RippedTree.LOG));
			tonnes += RipTuning.LOG_TONNES.get();
		}
		for (BlockPos q : kept) {
			pieces.add(piece(level.getBlockState(q), q, corner, RippedTree.LEAF));
			tonnes += RipTuning.LEAF_TONNES.get();
		}
		int i = 0;
		for (BlockPos q : ball.roots()) {
			BlockState s = (i++ % 3 == 2) ? Blocks.MANGROVE_ROOTS.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState();
			pieces.add(piece(s, q, corner, RippedTree.ROOT));
			tonnes += RipTuning.ROOT_TONNES.get();
		}
		for (BlockPos q : ball.soil()) {
			pieces.add(piece(level.getBlockState(q), q, corner, RippedTree.SOIL));
			tonnes += RipTuning.ROOT_TONNES.get() * 0.5;
		}
		// The world: the tree, its roots and the soil go; plants on the torn soil are crushed; the shed leaves fall as leaves.
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		for (BlockPos q : shed) {
			if (r.nextFloat() < 0.3f) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(q)), q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.05);
			if (r.nextFloat() < 0.25f) for (ItemStack d : Block.getDrops(level.getBlockState(q), level, q, null, p, ItemStack.EMPTY)) Block.popResource(level, q, d);
			level.setBlock(q, Blocks.AIR.defaultBlockState(), flags);
		}
		for (BlockPos q : ball.soil()) {
			BlockPos up = q.above();
			BlockState s = level.getBlockState(up);
			if (!s.isAir() && !s.is(BlockTags.LOGS) && s.canBeReplaced()) level.destroyBlock(up, false, p);
		}
		for (BlockPos q : allLogs) level.setBlock(q, Blocks.AIR.defaultBlockState(), flags);
		for (BlockPos q : kept) level.setBlock(q, Blocks.AIR.defaultBlockState(), flags);
		for (BlockPos q : ball.roots()) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		for (BlockPos q : ball.soil()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(q)), q.getX() + 0.5, q.getY() + 0.9, q.getZ() + 0.5, 8, 0.4, 0.2, 0.4, 0.15);
			level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		Vec3 origin = new Vec3(cx, base.getY(), cz);
		RippedTree e = new RippedTree(RIPPED_TREE, level);
		e.setPos(origin);
		e.setup(pieces, (float) (cx - minX), (float) (cz - minZ), wide, p, r.nextInt(TreePoints.count()), (float) tonnes, small, massive);
		level.addFreshEntity(e);
		synchronized (HELD) {
			HELD.computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).add(e);
		}
		// The tear: roots and soil rip, the trunk groans; the ground jumps for whoever is near.
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 2f, 0.5f);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.6f, 0.55f);
		level.playSound(null, origin.x, origin.y + 2, origin.z, ToolSounds.TREE_CREAK, SoundSource.BLOCKS, massive ? 2.2f : 1.4f, massive ? 0.6f : 0.9f + r.nextFloat() * 0.2f);
		if (massive) level.playSound(null, origin.x, origin.y, origin.z, ToolSounds.TREE_CRASH, SoundSource.BLOCKS, 2.2f, 0.5f);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), origin.x, origin.y + 0.4, origin.z, massive ? 90 : 40,
				0.9 * wide, 0.3, 0.9 * wide, 0.25);
		Reactions.impact(level, origin, tonnes * 0.4, e);
		fx(p, RipNet.Fx.RIP, massive ? 1.6f : 1f, origin);
		WhatsNew.done(p, massive ? "treerip.massive" : "treerip.rip");
		return e;
	}

	private static RippedTree.Piece piece(BlockState s, BlockPos q, BlockPos corner, int kind) {
		return new RippedTree.Piece(s, q.getX() - corner.getX(), q.getY() - corner.getY(), q.getZ() - corner.getZ(), kind);
	}

	// ---- throw, swing, let go ----

	/** Where he aims: the mob in his mob zone (led for its motion) if aim assist is on, else what the crosshair is on. */
	public static Vec3 aim(ServerPlayer p, double speed) {
		ServerLevel level = p.level();
		Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
		if (RipTuning.ASSIST.on()) {
			AimZones.Sizes s = AimZones.of(p);
			LivingEntity mob = AimZones.mobInZone(p, level, s.mobReach(), s.mobDeg());
			if (mob != null) {
				Vec3 c = mob.getBoundingBox().getCenter();
				double t = c.distanceTo(eye) / Math.max(0.5, speed);
				return c.add(mob.getDeltaMovement().multiply(1, 0, 1).scale(Math.min(t, 30)));
			}
		}
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(120)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : eye.add(look.scale(120));
	}

	/** Throws the held tree nearest the middle of the fan; null when he holds none ready. */
	public static RippedTree throwOne(ServerPlayer p) {
		List<RippedTree> h = held(p);
		h.removeIf(t -> t.state() != RippedTree.HELD);
		if (h.isEmpty()) return null;
		double mid = (heldCount(p) - 1) / 2.0;
		RippedTree t = h.stream().min(Comparator.comparingDouble((RippedTree x) -> Math.abs(x.slot() - mid)).thenComparingInt(RippedTree::slot)).orElseThrow();
		Vec3 target = aim(p, RipTuning.SPEED.get());
		t.throwAt(p.level(), p, target);
		float k = (float) (Math.min(1.5, 0.6 + t.tonnes() / 6) * RipTuning.SHAKE.get());
		fx(p, RipNet.Fx.THROW, k, t.position());
		ServerLevel level = p.level();
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.4f, 0.5f);
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2f, 0.55f);
		level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS, 1.6f, 0.5f);
		WhatsNew.done(p, "treerip.throw");
		return t;
	}

	/** Lets a dragged chunk go: it tips down in front of him. */
	public static void letGo(ServerPlayer p, RippedTree big) {
		Vec3 look = p.getViewVector(1f);
		big.fall(p.level(), new Vec3(look.x * 0.25, 0.05, look.z * 0.25));
		fx(p, RipNet.Fx.DROP, 1f, big.position());
	}

	/** Everything he holds drops. */
	public static void dropAll(ServerPlayer p) {
		for (RippedTree t : list(p)) {
			if (t.state() == RippedTree.DRAGGED) letGo(p, t);
			else if (t.state() == RippedTree.HELD) t.fall(p.level(), Vec3.ZERO);
		}
		slow(p, false);
	}

	/** A moment of the power, to him and everyone who can see him. */
	public static void fx(ServerPlayer p, int kind, float k, Vec3 at) {
		RipNet.around(p, new RipNet.Fx(p.getId(), kind, k, (float) at.x, (float) at.y, (float) at.z));
	}

	// ---- commands ----

	private static void commands() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("treerip")
				.then(Commands.literal("numbers").executes(c -> {
					StringBuilder b = new StringBuilder("Tree numbers:");
					for (RipTuning.Num n : RipTuning.all()) b.append("\n ").append(n.key).append(" = ").append(RipTuning.format(n.get()));
					return say(c.getSource(), b.toString());
				}))
				.then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> {
					for (RipTuning.Num n : RipTuning.all()) if (n.key.startsWith(b.getRemainingLowerCase())) b.suggest(n.key);
					return b.buildFuture();
				}).then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
					ServerPlayer p = c.getSource().getPlayer();
					if (p != null && !TuningNet.mayEdit(p)) return say(c.getSource(), "Only the world's owner or an operator can change the tree numbers.");
					RipTuning.Num n = RipTuning.byKey(StringArgumentType.getString(c, "name"));
					if (n == null) return say(c.getSource(), "No such number; /treerip numbers lists them.");
					n.set(DoubleArgumentType.getDouble(c, "value"));
					RipTuning.save();
					RipNet.sendTuningAll(c.getSource().getServer());
					return say(c.getSource(), n.label + ": " + RipTuning.format(n.get()));
				}))))
				.then(Commands.literal("reset").executes(c -> {
					ServerPlayer p = c.getSource().getPlayer();
					if (p != null && !TuningNet.mayEdit(p)) return say(c.getSource(), "Only the world's owner or an operator can change the tree numbers.");
					RipTuning.resetAll();
					RipTuning.save();
					RipNet.sendTuningAll(c.getSource().getServer());
					return say(c.getSource(), "Every tree number is back to its default.");
				}))
				.then(Commands.literal("zones").then(Commands.argument("treeGrab", DoubleArgumentType.doubleArg(0, AimZones.Sizes.GRAB_MAX))
						.then(Commands.argument("mobDegrees", DoubleArgumentType.doubleArg(0, AimZones.Sizes.DEG_MAX)).executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							AimZones.Sizes s = AimZones.of(p).withTreeGrab((float) DoubleArgumentType.getDouble(c, "treeGrab"))
									.withMobDeg((float) DoubleArgumentType.getDouble(c, "mobDegrees"));
							AimZones.set(p, s);
							return say(c.getSource(), "Your aim zones (until your client sends its own): tree grab " + s.treeGrab() + " blocks, mob zone " + s.mobDeg() + " degrees.");
						}))))
				.then(Commands.literal("drop").executes(c -> {
					dropAll(c.getSource().getPlayerOrException());
					return 1;
				}))));
	}

	private static int say(CommandSourceStack to, String what) {
		to.sendSuccess(() -> Component.literal(what), false);
		return 1;
	}
}
