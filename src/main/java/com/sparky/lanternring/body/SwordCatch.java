package com.sparky.lanternring.body;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Creatures;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES (J, note 68: "I want sword physics that swing in predictable patterns but get caught in mobs depending on where and
 * when your swing landed and very short animations after each landed hit to pull it out and re swing again"). A sword's
 * swings go in a set order: right to left, left to right, then down from overhead, and each throws what it hits that way.
 * A swing that lands early (before the sword has come all the way back) or into something heavy or bony catches: the blade
 * stays in it for a moment, you are slowed and cannot swing, it is held too, and then you wrench it out with a short pull
 * (the arm jerks back, blood or bone comes with it, the body staggers off the blade). A full swing into something small cuts
 * clean through.
 */
public final class SwordCatch {
	/** The swings in their order. */
	public enum Swing {
		RIGHT_TO_LEFT, LEFT_TO_RIGHT, OVERHEAD
	}

	private static final Identifier STUCK = LanternRing.id("sword_stuck");

	private static final class Stuck {
		ServerPlayer player;
		LivingEntity in;
		int until;
		Swing swing;
	}

	private static final Map<UUID, Integer> NEXT = new HashMap<>();
	private static final Map<UUID, Stuck> STUCK_IN = new HashMap<>();

	private SwordCatch() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			NEXT.clear();
			STUCK_IN.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(SwordCatch::tick);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer p) || !(entity instanceof LivingEntity e) || !e.isAlive() || !p.getMainHandItem().is(ItemTags.SWORDS)) return InteractionResult.PASS;
			// Still stuck in the last one: no swing until it is out.
			if (STUCK_IN.containsKey(p.getUUID())) return InteractionResult.FAIL;
			landed(p, e, p.getAttackStrengthScale(0.5f));
			return InteractionResult.PASS;
		});
	}

	/** The swing this player's sword makes next. */
	public static Swing next(ServerPlayer p) {
		return Swing.values()[NEXT.getOrDefault(p.getUUID(), 0) % 3];
	}

	public static boolean stuck(ServerPlayer p) {
		return STUCK_IN.containsKey(p.getUUID());
	}

	/** How likely a swing this far charged (0 to 1) catches in {@code e}. */
	public static double catchChance(LivingEntity e, double charge) {
		double kg = MobTraits.weight(e);
		double c = Mth.clamp(kg / 160, 0.1, 0.85);
		if (Creatures.of(e).stuff() == Creatures.Stuff.BONE) c = Math.max(c, 0.6);
		if (charge < 0.9) c = Math.min(1, c + (0.9 - charge) * 1.2);
		return c;
	}

	/** A swing lands: it throws the body its way, and maybe it stays in. */
	public static Swing landed(ServerPlayer p, LivingEntity e, double charge) {
		int n = NEXT.getOrDefault(p.getUUID(), 0);
		Swing s = Swing.values()[n % 3];
		NEXT.put(p.getUUID(), n + 1);
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize(), right = look.cross(new Vec3(0, 1, 0)).normalize();
		Vec3 way = switch (s) {
			case RIGHT_TO_LEFT -> right.scale(-1);
			case LEFT_TO_RIGHT -> right;
			case OVERHEAD -> new Vec3(0, -0.4, 0).add(look.scale(0.6));
		};
		double k = MobTraits.moves(e) * 0.25 * Math.max(0.3, charge);
		e.push(way.x * k, Math.max(0, way.y * k) + 0.02, way.z * k);
		e.needsSync = true;
		if (e.getRandom().nextDouble() < catchChance(e, charge)) {
			Stuck st = new Stuck();
			st.player = p;
			st.in = e;
			st.swing = s;
			st.until = p.level().getServer().getTickCount() + 7 + (int) Math.min(9, MobTraits.weight(e) / 60);
			STUCK_IN.put(p.getUUID(), st);
			hold(p, true);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, st.until - p.level().getServer().getTickCount() + 2, 5, false, false));
			p.level().playSound(null, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9f, 0.6f);
			p.sendOverlayMessage(Component.literal("Stuck!"));
		}
		return s;
	}

	private static void hold(ServerPlayer p, boolean on) {
		AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		if (on) a.addOrUpdateTransientModifier(new AttributeModifier(STUCK, -0.7, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else a.removeModifier(STUCK);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Stuck> it = STUCK_IN.values().iterator(); it.hasNext(); ) {
			Stuck s = it.next();
			ServerPlayer p = s.player;
			boolean gone = !p.isAlive() || !s.in.isAlive() && !Corpses.is(s.in) || p.level() != s.in.level() || p.distanceToSqr(s.in) > 6 * 6;
			if (!gone && now < s.until) {
				// The blade is in it: neither goes anywhere, and the sword will not come back for another swing.
				p.resetAttackStrengthTicker();
				Vec3 pull = p.position().subtract(s.in.position()).multiply(1, 0, 1);
				if (pull.lengthSqr() > 2.2 * 2.2) s.in.push(pull.normalize().scale(0.05));
				continue;
			}
			it.remove();
			hold(p, false);
			if (gone) continue;
			// The pull: the arm jerks back, it staggers off the blade, and what was inside comes with it.
			p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			ServerLevel level = (ServerLevel) p.level();
			Vec3 at = s.in.position().add(0, s.in.getBbHeight() * 0.6, 0), off = s.in.position().subtract(p.position()).multiply(1, 0, 1);
			if (off.lengthSqr() > 1e-4) s.in.push(off.normalize().scale(0.25 * MobTraits.moves(s.in)).add(0, 0.05, 0));
			s.in.needsSync = true;
			boolean bone = Creatures.of(s.in).stuff() == Creatures.Stuff.BONE;
			if (bone) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z, 8, 0.1, 0.1, 0.1, 0.12);
			else if (Creatures.of(s.in).bleeds()) level.sendParticles(new DustParticleOptions(0x8A1512, 1.5f), at.x, at.y, at.z, 10, 0.15, 0.12, 0.15, 0);
			level.playSound(null, at.x, at.y, at.z, bone ? SoundEvents.BONE_BLOCK_HIT : SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 0.55f);
		}
	}
}
