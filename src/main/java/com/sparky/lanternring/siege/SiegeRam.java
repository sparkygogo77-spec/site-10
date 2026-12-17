package com.sparky.lanternring.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: the horde's ram. A trunk hung by chains under a timber frame with a hide roof, on four wheels (drawn from
 * real blocks, SiegeRamRenderer), pushed by four walkers to a gate at the speed its crew can manage. At the gate it swings:
 * the trunk draws back on its chains, then drives forward into the bars, and every blow takes them a good way down (and cuts
 * stone and timber behind). Kill its crew and it stops where it is and in a while falls to pieces; hurt it enough (it is wood:
 * fire works) and it breaks up.
 */
public class SiegeRam extends Mob implements SiegeMob {
	/** The tick its last swing began (the client swings the trunk from here), and whether it is rolling. */
	private static final EntityDataAccessor<Integer> SWING_AT = SynchedEntityData.defineId(SiegeRam.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> MOVING = SynchedEntityData.defineId(SiegeRam.class, EntityDataSerializers.BOOLEAN);
	/** Ticks from the start of a swing to the blow (the draw back is the tell). */
	public static final int DRAW = 22, HIT = 30;

	private @Nullable Siege siege;
	private SiegeSite.@Nullable Gate gate;
	private int swingCd = 20, idle;
	/** How far it has rolled, for the wheels. */
	public float rolled, rolledO;

	public SiegeRam(EntityType<? extends SiegeRam> type, Level level) {
		super(type, level);
		xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 160).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.MOVEMENT_SPEED, 0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SWING_AT, -999);
		builder.define(MOVING, false);
	}

	public int swingAt() {
		return entityData.get(SWING_AT);
	}

	public boolean moving() {
		return entityData.get(MOVING);
	}

	@Override
	public @Nullable Siege siege() {
		return siege;
	}

	@Override
	public int role() {
		return Siege.RAM;
	}

	@Override
	public void join(Siege siege, int role) {
		this.siege = siege;
		var hp = getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(siege.s.ram_health);
		setHealth((float) siege.s.ram_health);
	}

	/** The way it points (into the city). */
	public Vec3 forward() {
		return Vec3.directionFromRotation(0, getYRot());
	}

	/** Where crew member i walks: two each side, one at the front and one at the back. */
	public Vec3 slot(int i) {
		Vec3 f = forward(), side = new Vec3(-f.z, 0, f.x);
		return position().add(side.scale(i % 2 == 0 ? 1.45 : -1.45)).add(f.scale(i / 2 == 0 ? 0.7 : -0.9));
	}

	private int crew() {
		int n = 0;
		if (siege == null) return 0;
		for (Mob m : siege.horde()) if (m instanceof SiegeWalker w && w.ram == this && w.isAlive() && w.position().distanceTo(slot(w.slot)) < 2.2) n++;
		return n;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		Siege g = siege;
		if (g == null || g.phase() == Siege.Phase.ENDED) {
			discard();
			return;
		}
		if (gate == null) gate = nearest(g);
		if (gate == null) return;
		int crew = crew();
		Vec3 to = Vec3.atBottomCenterOf(gate.ground().relative(gate.out(), 3));
		Vec3 d = to.subtract(position()).multiply(1, 0, 1);
		boolean there = d.length() < 0.5;
		setYRot(gate.out().getOpposite().toYRot());
		yBodyRot = getYRot();
		if (crew == 0) {
			entityData.set(MOVING, false);
			// No crew left: it stands there, and after a while it falls apart.
			if (++idle > 400) breakUp(level);
			return;
		}
		idle = 0;
		if (!there) {
			double step = Math.min(d.length(), g.s.ram_speed / 20 * crew / 4.0);
			entityData.set(MOVING, step > 0.005);
			Vec3 go = d.normalize().scale(step);
			move(MoverType.SELF, new Vec3(go.x, 0, go.z));
			rolled += (float) step;
			if (tickCount % 12 == 0) level.playSound(null, blockPosition(), SoundEvents.WOOD_STEP, SoundSource.HOSTILE, 1.2f, 0.5f);
			return;
		}
		entityData.set(MOVING, false);
		if (--swingCd > 0) return;
		int age = tickCount - swingAt();
		if (age > HIT + 20) {
			entityData.set(SWING_AT, tickCount);
			level.playSound(null, blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.HOSTILE, 1.5f, 0.5f);
			return;
		}
		if (age == HIT) {
			blowGate(level, g);
			swingCd = g.s.ticks(g.s.ram_every_s);
		}
	}

	private void blowGate(ServerLevel level, Siege g) {
		SiegeSite.Gate gt = gate;
		if (gt == null) return;
		Vec3 nose = position().add(forward().scale(2.4)).add(0, 1, 0);
		level.playSound(null, nose.x, nose.y, nose.z, SiegeSounds.RAM, SoundSource.HOSTILE, 6f, 0.9f + random.nextFloat() * 0.15f);
		g.shake(nose, 0.7f);
		boolean any = false;
		for (BlockPos p : gt.opening()) {
			int up = p.getY() - gt.ground().getY();
			int across = Math.abs((p.getX() - gt.ground().getX()) + (p.getZ() - gt.ground().getZ()));
			if (up > 2 || across > 1) continue;
			for (int k = 0; k < 2; k++) {
				// Bars and doors: four blows' worth each strike; stone and timber lose a big bite.
				BlockPos q = p.relative(gt.out().getOpposite(), k);
				if (level.getBlockState(q).getCollisionShape(level, q).isEmpty()) continue;
				any = true;
				g.blow(q, 0.95, this, nose.add(forward().scale(-2)), false);
			}
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()), nose.x, nose.y, nose.z, 20, 0.4, 0.4, 0.4, 0.2);
		if (!any) {
			g.call("The ram's through the gate!");
			for (Mob m : g.horde()) if (m instanceof SiegeWalker w && w.ram == this) {
				w.ram = null;
				w.role = Siege.HUNT;
			}
		}
	}

	private SiegeSite.@Nullable Gate nearest(Siege g) {
		SiegeSite.Gate best = null;
		double d = Double.MAX_VALUE;
		for (SiegeSite.Gate gt : g.site.gates()) {
			double q = gt.ground().distToCenterSqr(position());
			if (q < d) {
				d = q;
				best = gt;
			}
		}
		return best;
	}

	private void breakUp(ServerLevel level) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()), getX(), getY() + 1, getZ(), 60, 1.2, 0.6, 1.2, 0.2);
		level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.5f, 0.6f);
		discard();
	}

	@Override
	public void travel(Vec3 input) {
		if (level().isClientSide()) {
			rolledO = rolled;
			super.travel(input);
			return;
		}
		rolledO = rolled;
		double vy = getDeltaMovement().y;
		if (onGround() && vy < 0) vy = 0;
		vy = (vy - 0.08) * 0.98;
		move(MoverType.SELF, new Vec3(0, vy, 0));
		setDeltaMovement(0, onGround() ? 0 : vy, 0);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide() && moving()) rolled += 0.06f;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hit = super.hurtServer(level, source, amount);
		if (hit) {
			level.playSound(null, blockPosition(), SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1f, 0.7f);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()), getX(), getY() + 1, getZ(), 8, 0.8, 0.4, 0.8, 0.1);
		}
		return hit;
	}

	@Override
	public void die(DamageSource source) {
		if (level() instanceof ServerLevel s) {
			breakUp(s);
			if (siege != null) siege.call("The ram's broken!");
		}
		super.die(source);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	protected net.minecraft.sounds.@Nullable SoundEvent getHurtSound(DamageSource source) {
		return null;
	}

	@Override
	protected net.minecraft.sounds.@Nullable SoundEvent getDeathSound() {
		return null;
	}
}
