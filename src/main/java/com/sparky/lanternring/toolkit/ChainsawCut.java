package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.WoundRules;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT: what a revving chainsaw does to what is in front of its bar, a tick at a time (server). A log: a kerf cut straight
 * across at the height of the bar, deeper each tick, until it is through (half a second for one log, longer for a thick trunk)
 * and the tree falls away from you. Planks and other wood go like butter, leaves at once. A body: it chews (a wound every few
 * ticks where the bar is, the body's own rules for blood and limbs, the saw bucking in your hands). Stone and metal: sparks,
 * the chain skates and kicks back. Returns the engine state to show and sound ({@link ChainsawItem}'s REV, CUT_*).
 */
public final class ChainsawCut {
	public static final double REACH = 2.6;
	private static final Map<GlobalPos, double[]> KERFS = new HashMap<>();

	private ChainsawCut() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> KERFS.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 100 != 0) return;
			for (Iterator<Map.Entry<GlobalPos, double[]>> it = KERFS.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<GlobalPos, double[]> en = it.next();
				ServerLevel l = server.getLevel(en.getKey().dimension());
				if (l == null || l.getGameTime() - en.getValue()[1] > 600) it.remove();
			}
		});
	}

	public static int tick(ServerLevel level, ServerPlayer p, ItemStack saw, int held) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), far = eye.add(look.scale(REACH));
		BlockHitResult wall = level.clip(new ClipContext(eye, far, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		Vec3 reach = wall.getType() == HitResult.Type.BLOCK ? wall.getLocation() : far;
		LivingEntity best = null;
		List<BodyMap.Hit> hits = List.of();
		double near = Double.MAX_VALUE;
		for (Entity e : level.getEntities(p, new AABB(eye, reach).inflate(1.5), x -> x instanceof LivingEntity l && (l.isAlive() || Corpses.is(l)) && x != p && !x.isSpectator())) {
			List<BodyMap.Hit> t = BodyMap.trace(e, eye, reach);
			if (t.isEmpty()) {
				// The bar is wide: a body just off the line is still caught.
				if (!e.getBoundingBox().inflate(0.25).clip(eye, reach).isPresent()) continue;
				t = BodyMap.trace(e, eye, e.getBoundingBox().getCenter().add(e.getBoundingBox().getCenter().subtract(eye).normalize().scale(0.6)));
				if (t.isEmpty()) continue;
			}
			double d = t.get(0).in().distanceTo(eye);
			if (d < near) {
				near = d;
				best = (LivingEntity) e;
				hits = t;
			}
		}
		if (best != null) return flesh(level, p, saw, best, hits.get(0), held);
		if (wall.getType() != HitResult.Type.BLOCK) return ChainsawItem.REV;
		return block(level, p, saw, wall, held);
	}

	private static int flesh(ServerLevel level, ServerPlayer p, ItemStack saw, LivingEntity e, BodyMap.Hit hit, int held) {
		Vec3 at = hit.in(), look = p.getLookAngle();
		Creatures.Creature made = Creatures.of(e);
		boolean bone = made.stuff() == Creatures.Stuff.BONE;
		if (held % 4 == 0) {
			e.setInvulnerableTime(0);
			e.hurtServer(level, level.damageSources().playerAttack(p), 3.5f);
			e.setInvulnerableTime(0);
			WoundRules.hit(level, p, e, hit, look, 0.55, 0.7, 0.5);
			e.push(look.x * 0.08, 0.02, look.z * 0.08);
			e.needsSync = true;
			saw.hurtAndBreak(1, p, net.minecraft.world.InteractionHand.MAIN_HAND);
			WhatsNew.done(p, "toolkit.chainsaw_gore");
		}
		if (held % 2 == 0) {
			if (bone) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.25);
			else if (made.bleeds()) level.sendParticles(new DustParticleOptions(0x8A1512, 1.4f), at.x, at.y, at.z, 6, 0.12, 0.12, 0.12, 0);
		}
		if (held % 14 == 0) level.playSound(null, at.x, at.y, at.z, ToolSounds.CHAINSAW_CUT_FLESH, SoundSource.PLAYERS, 1f, 0.9f + level.getRandom().nextFloat() * 0.2f);
		if (held % 6 == 0) ToolFx.send(p, ToolFx.SAW_KICK, 3, at);
		return ChainsawItem.CUT_FLESH;
	}

	private static int block(ServerLevel level, ServerPlayer p, ItemStack saw, BlockHitResult wall, int held) {
		BlockPos pos = wall.getBlockPos();
		BlockState s = level.getBlockState(pos), real = TreeFell.real(level, pos);
		Vec3 at = wall.getLocation(), look = p.getLookAngle();
		if (!level.mayInteract(p, pos)) return ChainsawItem.REV;
		if (real.is(BlockTags.LEAVES)) {
			level.destroyBlock(pos, true, p, 512);
			return ChainsawItem.CUT_WOOD;
		}
		if (real.is(BlockTags.LOGS)) {
			TreeFell.Tree tree = TreeFell.find(level, pos);
			int thick = tree == null ? 1 : tree.layer().size();
			double need = 9 + 7 * (thick - 1);
			GlobalPos key = GlobalPos.of(level.dimension(), pos.immutable());
			double[] k = KERFS.computeIfAbsent(key, x -> new double[2]);
			k[0] += 1;
			k[1] = level.getGameTime();
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), at.x, at.y, at.z, 3, 0.05, 0.05, 0.05, 0.3);
			if (held % 2 == 0) kerf(level, p, pos, wall, Math.min(1, k[0] / need));
			if (k[0] >= need) {
				KERFS.remove(key);
				saw.hurtAndBreak(1, p, net.minecraft.world.InteractionHand.MAIN_HAND);
				FallingTree t = TreeFell.fell(level, pos, look, p, saw);
				if (t == null) level.destroyBlock(pos, true, p, 512);
				else WhatsNew.done(p, "toolkit.chainsaw_fell");
			}
			return ChainsawItem.CUT_WOOD;
		}
		boolean wood = s.is(BlockTags.MINEABLE_WITH_AXE) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOOL);
		float hard = s.getDestroySpeed(level, pos);
		if (wood && hard >= 0) {
			GlobalPos key = GlobalPos.of(level.dimension(), pos.immutable());
			double[] k = KERFS.computeIfAbsent(key, x -> new double[2]);
			k[0] += 1;
			k[1] = level.getGameTime();
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.25);
			if (k[0] >= Math.max(2, hard * 3)) {
				KERFS.remove(key);
				level.destroyBlock(pos, true, p, 512);
			}
			return ChainsawItem.CUT_WOOD;
		}
		// Hard stuff: sparks, the chain skates, the saw kicks back at you.
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 3, 0.04, 0.04, 0.04, 0.35);
		if (held % 8 == 0) {
			level.playSound(null, at.x, at.y, at.z, ToolSounds.AXE_CLANK, SoundSource.PLAYERS, 0.6f, 1.6f);
			p.push(-look.x * 0.12, 0.02, -look.z * 0.12);
			p.needsSync = true;
			ToolFx.send(p, ToolFx.SAW_KICK, 5, at);
			saw.hurtAndBreak(1, p, net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		return ChainsawItem.CUT_HARD;
	}

	/** The kerf: a thin cut straight across the log at the bar's height, {@code frac} of the way in from your side. */
	private static void kerf(ServerLevel level, ServerPlayer p, BlockPos pos, BlockHitResult wall, double frac) {
		BlockState s = level.getBlockState(pos);
		if (!BlockChips.carvable(level, pos, s, TreeFell.real(level, pos))) return;
		var face = wall.getDirection();
		if (!face.getAxis().isHorizontal()) return;
		Vec3 n = Vec3.atLowerCornerOf(face.getUnitVec3i()), across = new Vec3(-n.z, 0, n.x);
		double y = Math.max(pos.getY() + 0.2, Math.min(pos.getY() + 0.8, wall.getLocation().y));
		Vec3 faceMid = new Vec3(pos.getX() + 0.5 + n.x * 0.5, y, pos.getZ() + 0.5 + n.z * 0.5);
		for (double d = 0.03; d <= 0.95 * frac + 1e-6; d += 0.1) {
			Vec3 mid = faceMid.subtract(n.scale(d));
			BlockChips.cut(level, p, mid.subtract(across.scale(0.62)), mid.add(across.scale(0.62)), 0.07, 1, false);
		}
	}
}
