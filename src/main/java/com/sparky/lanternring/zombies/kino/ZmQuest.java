package com.sparky.lanternring.zombies.kino;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEPOI: Thornhold's wonder weapon, our own: the Ember Bow. Four parts lie about the fortress (a limb in each tower, the
 * string in the chapel, the ember core down by the well); the team finds them together and anyone puts them on the altar at the
 * top of the keep to get one. It needs no arrows: a full draw throws a bolt of fire that bursts where it lands and burns every
 * zombie near it; a short draw a weaker one.
 */
public final class ZmQuest {
	/** The parts, in the order the words name them. */
	public static final List<String> PARTS = List.of("limb_west", "limb_east", "string", "core");
	/** Burst damage at a full draw, its radius, and the reach of a shot. */
	static final float DAMAGE = 60, RADIUS = 3.5f;
	static final double REACH = 64;

	public static Item EMBER_BOW;

	private ZmQuest() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id("ember_bow"));
		EMBER_BOW = Registry.register(BuiltInRegistries.ITEM, key, new EmberBow(new Item.Properties().stacksTo(1).setId(key)));
	}

	static void give(ServerPlayer p) {
		ItemStack bow = new ItemStack(EMBER_BOW);
		if (!p.getInventory().add(bow)) p.spawnAtLocation(p.level(), bow);
	}

	/** Where a shot from {@code eye} along {@code dir} lands: the first block, or the first zombie, or the end of its reach. */
	static Vec3 landing(ServerLevel level, Player p, Vec3 eye, Vec3 dir) {
		Vec3 end = eye.add(dir.scale(REACH));
		HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (hit.getType() != HitResult.Type.MISS) end = hit.getLocation();
		Vec3 best = end;
		double bd = eye.distanceTo(end);
		for (Rotwalker z : level.getEntitiesOfClass(Rotwalker.class, new AABB(eye, end).inflate(1.5))) {
			var on = z.getBoundingBox().inflate(0.3).clip(eye, end);
			if (on.isPresent() && eye.distanceTo(on.get()) < bd) {
				bd = eye.distanceTo(on.get());
				best = on.get();
			}
		}
		return best;
	}

	/** The bow itself. */
	static final class EmberBow extends Item {
		EmberBow(Properties props) {
			super(props);
		}

		@Override
		public InteractionResult use(Level level, Player p, InteractionHand hand) {
			p.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.BOW;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity who) {
			return 72000;
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, LivingEntity who, int left) {
			if (!(level instanceof ServerLevel s) || !(who instanceof ServerPlayer p)) return false;
			int held = getUseDuration(stack, who) - left;
			float draw = Math.min(1f, held / 20f);
			if (draw < 0.2f) return false;
			Vec3 eye = p.getEyePosition(), dir = p.getLookAngle(), at = landing(s, p, eye, dir);
			// The trail, then the burst.
			double len = eye.distanceTo(at);
			for (double d = 1; d < len; d += 0.6) {
				Vec3 m = eye.add(dir.scale(d));
				s.sendParticles(ParticleTypes.FLAME, m.x, m.y, m.z, 1, 0.02, 0.02, 0.02, 0);
			}
			s.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0);
			s.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 18, 0.6, 0.4, 0.6, 0.2);
			s.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 40, RADIUS * 0.4, 0.5, RADIUS * 0.4, 0.04);
			s.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1f, 0.7f + draw * 0.4f);
			s.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9f * draw, 1.3f);
			float dmg = DAMAGE * draw * draw;
			for (Rotwalker z : s.getEntitiesOfClass(Rotwalker.class, new AABB(at, at).inflate(RADIUS * draw + 0.5))) {
				z.igniteForSeconds(4);
				z.hurtServer(s, s.damageSources().playerAttack(p), dmg);
			}
			ZombieGame g = ZombieGame.of(p);
			if (g != null) g.noise(at, 24);
			p.getCooldowns().addCooldown(stack, 16);
			return true;
		}
	}
}
