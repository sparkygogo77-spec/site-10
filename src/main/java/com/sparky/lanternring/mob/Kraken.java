package com.sparky.lanternring.mob;

import com.sparky.lanternring.RingPowers;
import java.util.EnumSet;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * SEAPOLISH: the kraken hunts from below. Its tell is an ink cloud and its arms rising; then it reaches, seizes a
 * swimmer (or crushes the boat he rides and seizes him) and drags him under, squeezing. Alone he can barely free
 * himself; a friend who cuts the arm (enough blows on the kraken while it holds him, {@link SeaSettings#K_CUT}) sets
 * him free, and the kraken inks and jets back. Everything is held on the server: whom it holds is synced so every
 * client draws the arm round him. Every number is in {@link SeaSettings}.
 */
public class Kraken extends Beast {
	private static final EntityDataAccessor<Integer> HELD = SynchedEntityData.defineId(Kraken.class, EntityDataSerializers.INT);
	private static final DustParticleOptions BLOOD = new DustParticleOptions(0x7A0E0E, 2f);

	/** Ticks until it may grab again. */
	int grabCooldown;
	/** Blows against the arm while it holds someone. */
	float cut;
	int holdTicks;
	private boolean told;

	public Kraken(EntityType<? extends Beast> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HELD, -1);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		goalSelector.addGoal(2, new GrabGoal(this));
	}

	@Override
	protected double sinks() {
		return SeaSettings.K_SINK.get();
	}

	/** Whom it holds (on either side), or null. */
	public @Nullable Entity held() {
		int id = entityData.get(HELD);
		return id < 0 ? null : level().getEntity(id);
	}

	/** Where the arm holds its catch: in front of its beak, a little up. */
	public Vec3 holdPoint() {
		float yaw = yBodyRot * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		return position().add(fwd.scale(kind.width * 0.5 + 1.2)).add(0, kind.height * 0.45, 0);
	}

	/** Puts its arm round someone (the pictures use it too). */
	public void seize(LivingEntity who) {
		entityData.set(HELD, who.getId());
		cut = 0;
		holdTicks = 0;
		told = false;
		setState(EAT);
	}

	/** Lets go; {@code cutFree}: a friend cut the arm (ink, a jet back, a sound everyone hears). */
	public void release(boolean cutFree) {
		Entity who = held();
		entityData.set(HELD, -1);
		grabCooldown = SeaSettings.K_COOLDOWN.ticks();
		if (state() == EAT || state() == ATTACK) setState(IDLE);
		if (!(level() instanceof ServerLevel level)) return;
		if (who != null) {
			who.setDeltaMovement(who.getDeltaMovement().add(0, 0.5, 0));
			RingPowers.syncVelocity(who);
		}
		if (cutFree) {
			Vec3 at = who != null ? who.position() : holdPoint();
			ink(level, at, SeaSettings.K_INK_RADIUS.get() * 0.8, 260);
			level.sendParticles(BLOOD, at.x, at.y + 0.5, at.z, 50, 0.8, 0.6, 0.8, 0.05);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y + 0.8, at.z, 3, 0.5, 0.3, 0.5, 0);
			playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.5f, 0.6f);
			playSound(sound("cut", SoundEvents.ELDER_GUARDIAN_HURT), 3.5f, kind.pitch * 1.3f);
			Vec3 back = position().subtract(at).multiply(1, 0, 1).normalize();
			setDeltaMovement(back.x * 1.2, -0.25, back.z * 1.2);
			if (who instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("entity.lanternring.kraken.freed"));
		}
	}

	/** A cloud of ink round {@code at}: thick, three-dimensional, and blinding for whoever is inside. */
	public void ink(ServerLevel level, Vec3 at, double radius, int count) {
		for (int i = 0; i < count; i++) {
			// fill the ball, not only its skin: uniform in volume
			double r = radius * Math.cbrt(random.nextDouble());
			double a = random.nextDouble() * Math.PI * 2, b = Math.acos(2 * random.nextDouble() - 1);
			double x = at.x + r * Math.sin(b) * Math.cos(a), y = at.y + r * Math.cos(b) * 0.7, z = at.z + r * Math.sin(b) * Math.sin(a);
			level.sendParticles(ParticleTypes.SQUID_INK, x, y, z, 1, 0.1, 0.1, 0.1, 0.01);
		}
		int blind = SeaSettings.K_INK_BLIND.ticks();
		if (blind > 0) for (Player p : level.getEntitiesOfClass(Player.class, new net.minecraft.world.phys.AABB(at, at).inflate(radius)))
			if (p.position().distanceTo(at) < radius) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blind, 0, false, false));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (grabCooldown > 0) grabCooldown--;
		Entity e = held();
		if (e == null) return;
		if (!(e instanceof LivingEntity who) || !who.isAlive() || who.isRemoved() || !isAlive() || ++holdTicks > SeaSettings.K_HOLD.ticks()
				|| who instanceof Player p && (p.isSpectator() || p.getAbilities().flying)) {
			release(false);
			return;
		}
		if (state() != EAT) setState(EAT);
		getNavigation().stop();
		getLookControl().setLookAt(who, 30f, 30f);
		// it goes down with its catch, to the seabed or as far under as the settings let it
		double floorDepth = surface() - getY();
		if (floorDepth < SeaSettings.K_DEPTH.get() + kind.height * 0.5) setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5).add(0, -SeaSettings.K_PULL.get() / 20, 0));
		else setDeltaMovement(getDeltaMovement().multiply(0.5, 0.8, 0.5));
		// the arm pulls him to the hold point at its pull speed; a player far off (lag, a test player) is put there
		Vec3 to = holdPoint().subtract(0, who.getBbHeight() * 0.5, 0);
		Vec3 d = to.subtract(who.position());
		double len = d.length(), step = Math.min(len * 0.35, SeaSettings.K_PULL.get() / 20 * 2.5);
		if (len > 4) who.teleportTo(to.x, to.y, to.z);
		else who.setDeltaMovement(len < 1e-4 ? Vec3.ZERO : d.scale(step / len));
		who.fallDistance = 0;
		RingPowers.syncVelocity(who);
		if (holdTicks % 20 == 0 && SeaSettings.K_SQUEEZE.get() > 0) {
			who.hurtServer(level, damageSources().mobAttack(this), SeaSettings.K_SQUEEZE.f());
			level.sendParticles(ParticleTypes.BUBBLE, who.getX(), who.getY() + who.getBbHeight() * 0.7, who.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
		}
		if (!told && who instanceof ServerPlayer p) {
			told = true;
			p.sendOverlayMessage(Component.translatable("entity.lanternring.kraken.held"));
		}
	}

	/** Blows on it while it holds someone cut the arm: a friend's in full, the held one's own at a share. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hit = super.hurtServer(level, source, amount);
		Entity who = held();
		if (who != null && hit && source.getEntity() instanceof LivingEntity by) {
			cut += by == who ? amount * SeaSettings.K_SELF_CUT.f() : amount;
			level.sendParticles(BLOOD, who.getX(), who.getY() + 0.6, who.getZ(), 8, 0.4, 0.3, 0.4, 0.02);
			if (cut >= SeaSettings.K_CUT.get()) {
				if (by instanceof ServerPlayer p && by != who) p.sendOverlayMessage(Component.translatable("entity.lanternring.kraken.cut"));
				release(true);
			}
		}
		return hit;
	}

	@Override
	public void die(DamageSource source) {
		if (held() != null) release(false);
		super.die(source);
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide() && held() != null) release(false);
		super.remove(reason);
	}

	/** Can its arm reach him: in the water or on it (a boat), within its grab, and not far above the surface. */
	boolean inGrab(LivingEntity t, double range) {
		if (!reachable(t) && !(t.getVehicle() instanceof AbstractBoat)) return false;
		Vec3 c = position().add(0, kind.height * 0.5, 0);
		return t.position().distanceTo(c) <= range + kind.width * 0.5;
	}

	/** Ink and raised arms (the tell), then the reach, then the hold. */
	static final class GrabGoal extends Goal {
		private final Kraken k;
		private int t, phase;
		private static final int TELL = 0, REACH = 1, HOLD = 2;

		GrabGoal(Kraken k) {
			this.k = k;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = k.getTarget();
			return k.grabCooldown <= 0 && k.held() == null && target != null && target.isAlive() && k.state() != FLEE
					&& k.inGrab(target, SeaSettings.K_GRAB_RANGE.get());
		}

		@Override
		public boolean canContinueToUse() {
			return phase >= 0 && k.isAlive() && (phase == HOLD ? k.held() != null : k.getTarget() != null && k.getTarget().isAlive());
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			t = 0;
			phase = TELL;
			k.getNavigation().stop();
			k.setState(SPECIAL);
			k.playSound(k.sound("ink", SoundEvents.SQUID_SQUIRT), Math.min(4f, k.kind.volume), k.kind.pitch);
			k.playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 2f, 0.45f);
		}

		@Override
		public void stop() {
			if (k.held() == null && (k.state() == SPECIAL || k.state() == ATTACK)) k.setState(IDLE);
			if (k.grabCooldown <= 0) k.grabCooldown = SeaSettings.K_COOLDOWN.ticks() / 2;
		}

		@Override
		public void tick() {
			LivingEntity target = k.getTarget();
			if (!(k.level() instanceof ServerLevel level)) return;
			t++;
			if (target != null && phase != HOLD) k.getLookControl().setLookAt(target, 30f, 30f);
			switch (phase) {
				case TELL -> {
					// the cloud grows through the tell, round its head and arms
					int tell = Math.max(1, SeaSettings.K_TELL.ticks());
					double r = SeaSettings.K_INK_RADIUS.get() * Math.min(1, 0.35 + t / (double) tell);
					if (t % 3 == 0) k.ink(level, k.position().add(0, k.kind.height * 0.6, 0), r, 40);
					if (t % 10 == 0) k.playSound(SoundEvents.SQUID_SQUIRT, 2f, 0.5f);
					if (t >= tell) {
						if (target == null || !k.inGrab(target, SeaSettings.K_GRAB_RANGE.get() * 1.3)) {
							k.grabCooldown = 40;
							k.setState(IDLE);
							phase = -1;
							return;
						}
						phase = REACH;
						t = 0;
						k.setState(ATTACK);
						k.playSound(k.sound("attack", SoundEvents.SQUID_SQUIRT), Math.min(4f, k.kind.volume), k.kind.pitch);
					}
				}
				case REACH -> {
					if (t < Math.max(4, (int) (k.kind.attackSeconds * k.kind.attackHitAt * 20))) return;
					if (target == null || !k.inGrab(target, SeaSettings.K_GRAB_RANGE.get() * 1.4)) {
						k.grabCooldown = SeaSettings.K_COOLDOWN.ticks() / 2;
						k.setState(IDLE);
						phase = -1;
						return;
					}
					// a boat is crushed in the arm and its rider taken
					if (target.getVehicle() instanceof AbstractBoat boat && SeaSettings.K_CRUSH_BOATS.on()) {
						crush(level, boat);
					}
					target.stopRiding();
					k.seize(target);
					k.playSound(k.sound("grab", SoundEvents.SLIME_ATTACK), 3f, 0.4f);
					phase = HOLD;
				}
				default -> {
				}
			}
		}

		private void crush(ServerLevel level, AbstractBoat boat) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), boat.getX(), boat.getY() + 0.4, boat.getZ(), 90, 0.9, 0.4, 0.9, 0.2);
			level.sendParticles(ParticleTypes.SPLASH, boat.getX(), boat.getY() + 0.4, boat.getZ(), 60, 1.2, 0.3, 1.2, 0.3);
			k.playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 3f, 0.6f);
			boat.ejectPassengers();
			boat.hurtServer(level, k.damageSources().mobAttack(k), 1000f);
			if (!boat.isRemoved()) boat.discard();
		}
	}
}
