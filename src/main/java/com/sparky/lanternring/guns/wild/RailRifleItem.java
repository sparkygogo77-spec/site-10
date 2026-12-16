package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS · Rail spike rifle (the coordinator's pick for "guns you think would be exceptional"): hold use and the coils
 * charge for a second (a rising whine, the barrel's coils glowing one by one, your view narrowing); let go charged and it fires
 * one iron spike at railgun speed. The spike punches through weak blocks (glass, leaves, dirt, wool) leaving their broken bits,
 * goes through the first body it meets and carries it to the wall or tree behind, where it pins it: the body hangs there on the
 * spike (a living mob writhes until it tears free, a dead one stays as long as the spike), and the hole round the spike glows
 * red-hot and cools. Let go early and it fizzles. Each shot takes one rail spike (free in creative).
 */
public class RailRifleItem extends Item {
	public RailRifleItem(Properties p) {
		super(p);
	}

	@Override
	public InteractionResult use(Level level, Player p, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		ItemStack s = p.getItemInHand(hand);
		if (!p.isCreative() && spikes(p) == ItemStack.EMPTY) {
			if (!level.isClientSide()) {
				p.sendOverlayMessage(Component.translatable("item.lanternring.rail_rifle.no_spikes"));
				level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), WildSounds.RAIL_FIZZLE, SoundSource.PLAYERS, 0.6f, 1.4f);
			}
			return InteractionResult.FAIL;
		}
		p.startUsingItem(hand);
		if (level instanceof ServerLevel sl) {
			sl.playSound(null, p.getX(), p.getEyeY(), p.getZ(), WildSounds.RAIL_CHARGE, SoundSource.PLAYERS, 1f, 1f);
			WildFx.send(p, WildFx.RAIL_CHARGE, (int) WildSettings.railCharge, p.getEyePosition(), 1);
		}
		return InteractionResult.CONSUME;
	}

	private static ItemStack spikes(Player p) {
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(Wild.RAIL_SPIKE)) return s;
		}
		return ItemStack.EMPTY;
	}

	@Override
	public int getUseDuration(ItemStack s, LivingEntity e) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack s) {
		return ItemUseAnimation.NONE;
	}

	/** How far the charge is, 0-1, after {@code used} ticks. */
	public static float charge(int used) {
		return Mth.clamp(used / (float) Math.max(1, WildSettings.railCharge), 0, 1);
	}

	@Override
	public void onUseTick(Level level, LivingEntity e, ItemStack s, int left) {
		if (!(level instanceof ServerLevel sl)) return;
		int used = getUseDuration(s, e) - left;
		if (used == (int) WildSettings.railCharge) {
			sl.playSound(null, e.getX(), e.getEyeY(), e.getZ(), WildSounds.RAIL_READY, SoundSource.PLAYERS, 0.9f, 1f);
		}
		if (used % 2 == 0) {
			// Sparks round the coils, more as it fills.
			Vec3 muzzle = muzzle(e);
			sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, muzzle.x, muzzle.y, muzzle.z, 1 + (int) (3 * charge(used)), 0.08, 0.08, 0.08, 0.02);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack s, Level level, LivingEntity e, int left) {
		if (!(level instanceof ServerLevel sl)) return false;
		int used = getUseDuration(s, e) - left;
		if (used < WildSettings.railCharge) {
			sl.playSound(null, e.getX(), e.getEyeY(), e.getZ(), WildSounds.RAIL_FIZZLE, SoundSource.PLAYERS, 0.8f, 1f);
			WildFx.send(e, WildFx.RAIL_FIZZLE, 8, e.getEyePosition(), charge(used));
			return false;
		}
		if (e instanceof Player p && !p.isCreative()) {
			ItemStack ammo = spikes(p);
			if (ammo.isEmpty()) return false;
			ammo.shrink(1);
		}
		fire(sl, e, e.getEyePosition(), e.getLookAngle());
		if (e instanceof Player p) p.getCooldowns().addCooldown(s, 14);
		return true;
	}

	static Vec3 muzzle(LivingEntity e) {
		Vec3 look = e.getLookAngle();
		Vec3 right = new Vec3(-look.z, 0, look.x);
		right = right.lengthSqr() < 1e-6 ? Vec3.ZERO : right.normalize();
		return e.getEyePosition().add(look.scale(1.1)).add(right.scale(0.28)).add(0, -0.22, 0);
	}

	/** What one shot did, for the tests. */
	public record Shot(Vec3 end, Entity hit, boolean pinned, int pierced, RailSpike spike) {
	}

	/**
	 * One spike from {@code from} along {@code dir}: through weak blocks, through the first body, on to the wall behind (pinning
	 * the body to it when the wall is near enough), or into the first hard block.
	 */
	public static Shot fire(ServerLevel level, LivingEntity shooter, Vec3 from, Vec3 dir) {
		dir = dir.normalize();
		Vec3 cur = from, end = from.add(dir.scale(WildSettings.railRange));
		int pierced = 0;
		Entity hit = null;
		Vec3 hitAt = null;
		BlockHitResult wall = null;
		while (true) {
			BlockHitResult b = level.clip(new ClipContext(cur, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
			Vec3 stop = b.getType() == HitResult.Type.MISS ? end : b.getLocation();
			if (hit == null) {
				EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, shooter, cur, stop, new AABB(cur, stop).inflate(1.0),
						t -> t != shooter && t.isAlive() && t.isPickable() && !(t instanceof RailSpike) && t instanceof LivingEntity, 0.3f);
				if (eh != null) {
					hit = eh.getEntity();
					hitAt = eh.getLocation();
					// From the body on, it has only so far to find a wall.
					end = hitAt.add(dir.scale(WildSettings.railPinReach));
					cur = hitAt;
					continue;
				}
			}
			if (b.getType() == HitResult.Type.MISS) break;
			BlockPos pos = b.getBlockPos();
			BlockState st = level.getBlockState(pos);
			float hard = st.getDestroySpeed(level, pos);
			if (hard >= 0 && hard <= WildSettings.railPierceHardness && pierced < WildSettings.railPierceBlocks && level.mayInteract(shooter, pos)
					&& !(shooter instanceof Player pl && pl.blockActionRestricted(level, pos, net.minecraft.world.level.GameType.SURVIVAL))) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), b.getLocation().x, b.getLocation().y, b.getLocation().z, 14, 0.2, 0.2, 0.2, 0.15);
				level.destroyBlock(pos, false, shooter);
				pierced++;
				cur = b.getLocation().add(dir.scale(0.05));
				continue;
			}
			wall = b;
			break;
		}
		Vec3 stopAt = wall != null ? wall.getLocation() : end;
		trail(level, from, stopAt, shooter);
		level.playSound(null, shooter.getX(), shooter.getEyeY(), shooter.getZ(), WildSounds.RAIL_FIRE, SoundSource.PLAYERS, 2.2f, 0.95f + level.getRandom().nextFloat() * 0.1f);
		WildFx.send(shooter, WildFx.RAIL_FIRE, 10, stopAt, (float) WildSettings.railKick);
		boolean pinned = false;
		if (hit instanceof LivingEntity le) {
			le.setInvulnerableTime(0);
			le.hurtServer(level, level.damageSources().mobProjectile(shooter, shooter), (float) WildSettings.railDamage);
			level.playSound(null, hitAt.x, hitAt.y, hitAt.z, WildSounds.RAIL_HIT_FLESH, SoundSource.PLAYERS, 1.4f, 0.9f + level.getRandom().nextFloat() * 0.2f);
			level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, hitAt.x, hitAt.y, hitAt.z, 6, 0.15, 0.15, 0.15, 0.2);
			if (wall != null) pinned = true;
			else {
				// Nothing behind it near enough: it is thrown along the line and goes over.
				Wild.push(le, le.getDeltaMovement().add(dir.scale(1.6 * Mth.clamp(80 / Math.max(10, MobTraits.weight(le)), 0.2, 2))).add(0, 0.35, 0));
				if (Corpses.is(le)) Corpses.thrown(le, dir, 30, true, hitAt);
				WildFx.tumble(le, dir.cross(new Vec3(0, 1, 0)), 30, 22);
			}
			if (shooter instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.rail_hit");
		}
		RailSpike spike = null;
		if (wall != null) {
			level.playSound(null, stopAt.x, stopAt.y, stopAt.z, WildSounds.RAIL_HIT_BLOCK, SoundSource.PLAYERS, 1.6f, 0.9f + level.getRandom().nextFloat() * 0.2f);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(wall.getBlockPos())), stopAt.x, stopAt.y, stopAt.z, 20, 0.1, 0.1, 0.1, 0.25);
			level.sendParticles(ParticleTypes.LAVA, stopAt.x, stopAt.y, stopAt.z, 3, 0.05, 0.05, 0.05, 0);
			spike = new RailSpike(level, stopAt, dir, from);
			level.addFreshEntity(spike);
			if (pinned) spike.pin((LivingEntity) hit, hitAt);
			if (pinned && shooter instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.rail_pin");
		} else if (hit == null) {
			// Out of range in the open: the spike is gone into the distance.
		} else {
			// Through and out of the body, spent: it drops beside it.
			net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(level, hit.getX(), hit.getY() + 0.3, hit.getZ(), new ItemStack(Wild.RAIL_SPIKE));
			level.addFreshEntity(drop);
		}
		nearMisses(level, from, stopAt, shooter, hit);
		return new Shot(stopAt, hit, pinned, pierced, spike);
	}

	/** A line of sparks and a thin smoke where it went, so everyone sees the shot. */
	private static void trail(ServerLevel level, Vec3 a, Vec3 b, Entity shooter) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		int n = (int) Math.min(160, len / 0.7);
		for (int i = 2; i < n; i++) {
			Vec3 p = a.add(d.scale(i / (double) n));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.01, 0.01, 0.01, 0);
			if (i % 3 == 0) level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.003);
		}
	}

	/** Anyone the spike went close by (not hit) feels it go past like a car: a gust and a shove of air. */
	private static void nearMisses(ServerLevel level, Vec3 a, Vec3 b, Entity shooter, Entity hit) {
		for (ServerPlayer o : level.players()) {
			if (o == shooter || o == hit) continue;
			Vec3 c = o.getBoundingBox().getCenter();
			Vec3 ab = b.subtract(a);
			double t = Mth.clamp(c.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr()), 0, 1);
			double d = c.distanceTo(a.add(ab.scale(t)));
			if (d < 3.0) WildFx.send(o, WildFx.NEAR_MISS, 12, a.add(ab.scale(t)), (float) (1 - d / 3.0));
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("item.lanternring.rail_rifle.how").withStyle(ChatFormatting.GRAY));
	}
}
