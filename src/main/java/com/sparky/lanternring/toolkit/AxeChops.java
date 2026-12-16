package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.SwordCatch;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.WoundRules;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT (J, 16 Dec: "proper axe physics": "swing weight and wind-up, chops that bite and stick into wood or mobs, trees fall
 * by chop side"). An axe no longer mines a log by holding the button: each swing is one chop, and the next waits for the axe's
 * own weight to come round (its attack cooldown: a wooden axe swings quicker than it bites, a netherite one bites deep). A chop
 * cuts a notch where it lands (the log is really cut, deeper each time), throws chips, and the blade sticks in the wood for a
 * moment: you are slowed, cannot swing, and then wrench it out. Enough chops through and the tree falls the other way from the
 * side you chopped (two people on two sides: the side cut most decides). A log with no tree on it just breaks. Into a body, a
 * full swing wounds where it lands and can stick there (the BODIES catch, with the axe's own bite sound); a half-wound swing
 * glances. Everything is the server's; the stuck pose and the pull are sent to every player who can see it ({@link ToolFx}).
 */
public final class AxeChops {
	private static final Identifier STUCK = com.sparky.lanternring.LanternRing.id("axe_stuck");
	/** Ticks the blade stays in the wood before you wrench it out. */
	public static final int STICK = 6;

	private static final class Chop {
		double done;
		Vec3 sides = Vec3.ZERO;
		long at;
	}

	private static final class Stuck {
		ServerPlayer p;
		int until;
	}

	private static final Map<GlobalPos, Chop> CHOPS = new HashMap<>();
	private static final Map<UUID, Stuck> STUCK_IN = new HashMap<>();

	private AxeChops() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			CHOPS.clear();
			STUCK_IN.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> STUCK_IN.remove(h.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(AxeChops::tick);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, face) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().is(ItemTags.AXES) || player.isSpectator()) return InteractionResult.PASS;
			BlockState real = com.sparky.lanternring.block.CarvedBlock.real(level, pos, level.getBlockState(pos));
			if (!real.is(net.minecraft.tags.BlockTags.LOGS)) return InteractionResult.PASS;
			if (player.isCreative() && player.isShiftKeyDown()) return InteractionResult.PASS; // builders still break logs outright
			if (level.isClientSide()) {
				// Not come round yet: nothing (no mining either). Come round: one chop goes to the server.
				if (player.getAttackStrengthScale(0.5f) < 0.92f || ToolFx.clientStuck(player)) return InteractionResult.FAIL;
				ToolFx.clientChop(player);
				player.resetAttackStrengthTicker();
				return InteractionResult.SUCCESS;
			}
			if (!(player instanceof ServerPlayer p)) return InteractionResult.PASS;
			chop(p, pos, face);
			return InteractionResult.SUCCESS;
		});
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer p) || !(entity instanceof LivingEntity e) || !p.getMainHandItem().is(ItemTags.AXES))
				return InteractionResult.PASS;
			if (STUCK_IN.containsKey(p.getUUID()) || SwordCatch.stuck(p)) return InteractionResult.FAIL;
			landed(p, e, p.getAttackStrengthScale(0.5f));
			return InteractionResult.PASS;
		});
	}

	/** Whether this player's axe is in the wood right now (no swings). */
	public static boolean stuck(Player p) {
		return STUCK_IN.containsKey(p.getUUID());
	}

	/** One chop of {@code p}'s axe into the log at {@code pos}, struck on {@code face}. Returns true when the tree went. */
	public static boolean chop(ServerPlayer p, BlockPos pos, Direction face) {
		ServerLevel level = (ServerLevel) p.level();
		if (STUCK_IN.containsKey(p.getUUID())) return false;
		ItemStack axe = p.getMainHandItem();
		double charge = Math.min(1, p.getAttackStrengthScale(0.5f) + 0.1);
		p.resetAttackStrengthTicker();
		if (!level.mayInteract(p, pos)) return false;
		BlockState real = TreeFell.real(level, pos);
		double power = ThrownAxe.power(axe) * (0.35 + 0.65 * charge);
		TreeFell.Tree tree = TreeFell.find(level, pos);
		int thick = tree == null ? 1 : tree.layer().size();
		double need = 3.2 + 1.4 * (thick - 1) + (tree == null ? 0 : Math.min(2.5, tree.logs().size() / 14.0));
		GlobalPos key = GlobalPos.of(level.dimension(), pos.immutable());
		Chop c = CHOPS.computeIfAbsent(key, k -> new Chop());
		c.done += power;
		c.at = level.getGameTime();
		Vec3 n = Vec3.atLowerCornerOf(face.getUnitVec3i());
		if (face.getAxis().isHorizontal()) c.sides = c.sides.add(n.scale(power));
		else c.sides = c.sides.add(p.getLookAngle().multiply(-1, 0, -1).normalize().scale(power * 0.5));

		// Where the blade lands: the hit on the face (or its middle), the notch cut across the face, deeper each chop.
		Vec3 eye = p.getEyePosition(), reach = eye.add(p.getLookAngle().scale(6));
		BlockHitResult hr = level.clip(new ClipContext(eye, reach, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		Vec3 at = hr.getType() == HitResult.Type.BLOCK && hr.getBlockPos().equals(pos) ? hr.getLocation() : Vec3.atCenterOf(pos).add(n.scale(0.5));
		double frac = Math.min(1, c.done / need);
		notch(level, p, pos, face, at, frac);
		level.playSound(null, at.x, at.y, at.z, ToolSounds.AXE_CHOP, SoundSource.PLAYERS, 1f, 0.85f + level.getRandom().nextFloat() * 0.2f + (float) (0.1 * (1 - frac)));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), at.x + n.x * 0.1, at.y, at.z + n.z * 0.1, 8 + (int) (power * 4), 0.12, 0.1, 0.12, 0.18);
		p.causeFoodExhaustion(0.08f);
		p.awardStat(Stats.ITEM_USED.get(axe.getItem()));

		if (c.done >= need) {
			CHOPS.remove(key);
			axe.hurtAndBreak(1, p, InteractionHand.MAIN_HAND);
			Vec3 way = c.sides.lengthSqr() > 0.01 ? c.sides.scale(-1) : p.getLookAngle();
			FallingTree t = TreeFell.fell(level, pos, way, p, axe);
			if (t == null) level.destroyBlock(pos, true, p, 512);
			else WhatsNew.done(p, "toolkit.axe_fell");
			ToolFx.send(p, ToolFx.AXE_SWING, 0, at);
			return t != null;
		}
		// The blade stays in: a moment's hold, then the wrench out (see tick).
		Stuck s = new Stuck();
		s.p = p;
		s.until = level.getServer().getTickCount() + STICK + (int) Math.round(2 * charge);
		STUCK_IN.put(p.getUUID(), s);
		hold(p, true);
		ToolFx.send(p, ToolFx.AXE_STICK, s.until - level.getServer().getTickCount(), at);
		WhatsNew.done(p, "toolkit.axe_chop");
		return false;
	}

	/** Cuts the notch: a wedge across the struck face at the blade's height, {@code frac} of the way through. */
	private static void notch(ServerLevel level, ServerPlayer p, BlockPos pos, Direction face, Vec3 at, double frac) {
		if (!face.getAxis().isHorizontal()) return;
		BlockState s = level.getBlockState(pos);
		if (!BlockChips.carvable(level, pos, s, TreeFell.real(level, pos))) return;
		Vec3 n = Vec3.atLowerCornerOf(face.getUnitVec3i()), across = new Vec3(-n.z, 0, n.x);
		double y = Math.max(pos.getY() + 0.25, Math.min(pos.getY() + 0.75, at.y));
		Vec3 faceMid = new Vec3(pos.getX() + 0.5 + n.x * 0.5, y, pos.getZ() + 0.5 + n.z * 0.5);
		double depth = 0.12 + 0.5 * frac;
		// A V: wide at the face, narrow at the bottom of the cut.
		for (int i = 0; i < 3; i++) {
			double d = depth * (i + 1) / 3.0, r = 0.07 + 0.16 * (1 - (i + 1) / 3.0) + 0.05 * frac;
			Vec3 mid = faceMid.subtract(n.scale(d));
			BlockChips.cut(level, p, mid.subtract(across.scale(0.62)), mid.add(across.scale(0.62)), r, 2, false);
		}
	}

	/** A swing lands in a body: a wound where it lands, and the BODIES catch decides whether the blade stays in. */
	public static void landed(ServerPlayer p, LivingEntity e, double charge) {
		ServerLevel level = (ServerLevel) p.level();
		ItemStack axe = p.getMainHandItem();
		double power = ThrownAxe.power(axe);
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(5));
		List<BodyMap.Hit> hits = BodyMap.trace(e, eye, to);
		if (hits.isEmpty()) hits = BodyMap.trace(e, eye, e.getBoundingBox().getCenter().add(e.getBoundingBox().getCenter().subtract(eye).normalize().scale(0.5)));
		Vec3 at = hits.isEmpty() ? e.getBoundingBox().getCenter() : hits.get(0).in();
		if (charge > 0.6 && !hits.isEmpty())
			WoundRules.hit(level, p, e, hits.get(0), p.getLookAngle(), 0.2 + 0.3 * power * charge, 0.25 + 0.35 * power * charge, 0.5);
		if (charge > 0.6) {
			SwordCatch.landed(p, e, charge);
			level.playSound(null, at.x, at.y, at.z, ToolSounds.AXE_BITE, SoundSource.PLAYERS, 1f, 0.8f + level.getRandom().nextFloat() * 0.2f);
			if (SwordCatch.stuck(p)) ToolFx.send(p, ToolFx.AXE_STICK_BODY, 10, at);
			WhatsNew.done(p, "toolkit.axe_bite");
		} else level.playSound(null, at.x, at.y, at.z, ToolSounds.AXE_WHOOSH, SoundSource.PLAYERS, 0.7f, 1.1f);
	}

	private static void hold(ServerPlayer p, boolean on) {
		AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		if (on) a.addOrUpdateTransientModifier(new AttributeModifier(STUCK, -0.6, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else a.removeModifier(STUCK);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Stuck> it = STUCK_IN.values().iterator(); it.hasNext(); ) {
			Stuck s = it.next();
			if (s.p.isAlive() && !s.p.hasDisconnected() && now < s.until && s.p.getMainHandItem().is(ItemTags.AXES)) {
				s.p.resetAttackStrengthTicker();
				continue;
			}
			it.remove();
			hold(s.p, false);
			if (!s.p.isAlive() || s.p.hasDisconnected()) continue;
			// The wrench out: a creak of wood, the arm jerks back.
			s.p.level().playSound(null, s.p.getX(), s.p.getEyeY(), s.p.getZ(), ToolSounds.AXE_PULL, SoundSource.PLAYERS, 0.8f, 0.9f + s.p.getRandom().nextFloat() * 0.2f);
			ToolFx.send(s.p, ToolFx.AXE_PULL, 4, s.p.getEyePosition());
		}
		// Half-chopped logs heal after two minutes untouched (the notch stays; the count starts again).
		if (now % 200 == 0) {
			for (Iterator<Map.Entry<GlobalPos, Chop>> it = CHOPS.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<GlobalPos, Chop> en = it.next();
				ServerLevel l = server.getLevel(en.getKey().dimension());
				if (l == null || l.getGameTime() - en.getValue().at > 2400) it.remove();
			}
		}
	}
}
