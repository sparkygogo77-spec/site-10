package com.sparky.lanternring.carriage;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * BLUEVILLAGE: the dapple-grey horse that draws the {@link HopeCarriage}. Unhitched it is a horse like any
 * other (tame, it can be ridden); between the shafts the carriage walks it, and it takes no orders of its own.
 */
public class CarriageHorse extends Horse {
	private static final EntityDataAccessor<Integer> CARRIAGE = SynchedEntityData.defineId(CarriageHorse.class, EntityDataSerializers.INT);
	/** Blocks the feet cover in one turn of each gait's clip. */
	public static final float WALK_STRIDE = 1.45f, TROT_STRIDE = 2.1f, CANTER_STRIDE = 3.6f;

	/** Server: ticks until it counts as loose again, topped up by its carriage every tick. */
	private int hitched;

	/** Client: what it's doing, for the renderer. */
	public final MoveTrack moves = new MoveTrack("stand");
	private int neighIn = 200, grazeFor;
	private float lastSpeed;

	public CarriageHorse(EntityType<? extends CarriageHorse> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createBaseHorseAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.JUMP_STRENGTH, 0.6)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.8);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(CARRIAGE, -1);
	}

	/** Called by its carriage every tick it's between the shafts. */
	void hitch(HopeCarriage carriage) {
		hitched = 10;
		if (entityData.get(CARRIAGE) != carriage.getId()) {
			entityData.set(CARRIAGE, carriage.getId());
			getNavigation().stop();
			ejectPassengers();
		}
	}

	void unhitch() {
		hitched = 0;
		entityData.set(CARRIAGE, -1);
	}

	public boolean isHitched() {
		return entityData.get(CARRIAGE) >= 0;
	}

	@Nullable
	public HopeCarriage carriage() {
		int id = entityData.get(CARRIAGE);
		return id >= 0 && level().getEntity(id) instanceof HopeCarriage c ? c : null;
	}

	/** Between the shafts it neither thinks nor walks by itself: the carriage moves it. */
	@Override
	public boolean isEffectiveAi() {
		return !isHitched() && super.isEffectiveAi();
	}

	@Override
	public void tick() {
		if (!level().isClientSide() && isHitched() && --hitched < 0) unhitch();
		super.tick();
		if (level().isClientSide()) animate();
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		HopeCarriage c = carriage();
		// A hand on a hitched horse climbs onto the box behind it.
		if (c != null) return player.isShiftKeyDown() ? InteractionResult.PASS : c.climbOn(player, HopeCarriage.DRIVER);
		return super.mobInteract(player, hand);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	/** Client: its gait from how fast the ground goes by, and what it does when it stands. */
	private void animate() {
		float speed = (float) Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
		float was = lastSpeed;
		lastSpeed = Mth.lerp(0.35f, lastSpeed, speed);
		if (lastSpeed < 0.004f) lastSpeed = 0;
		if (deathTime > 0) {
			moves.play("death", 1f, true);
		} else if (hurtTime > 5) {
			moves.play("hurt", 1f, true);
		} else if (moves.busy("hurt")) {
			// it finishes flinching
		} else if (isInWater() && !onGround()) {
			moves.play("swim", 1f, false);
		} else if (lastSpeed > 0.015f) {
			grazeFor = 0;
			String gait = lastSpeed < 0.15f ? "walk" : lastSpeed < 0.3f ? "trot" : "canter";
			float stride = gait.equals("walk") ? WALK_STRIDE : gait.equals("trot") ? TROT_STRIDE : CANTER_STRIDE;
			if (was <= 0.015f && isHitched()) moves.play("pull", 1f, true);
			else if (!moves.busy("pull")) moves.stride(gait, speed / stride);
		} else if (was > 0.015f && isHitched()) {
			moves.play("halt", 1f, true);
		} else if (!moves.busy("halt") && !moves.busy("neigh")) {
			if (--neighIn <= 0) {
				neighIn = 240 + random.nextInt(500);
				if (random.nextInt(3) == 0) {
					moves.play("neigh", 1f, true);
					level().playLocalSound(getX(), getY(), getZ(), SoundEvents.HORSE_AMBIENT, getSoundSource(), 0.8f, 0.85f, false);
				} else if (onGround()) {
					grazeFor = 120 + random.nextInt(160);
				}
			}
			if (!moves.busy("neigh")) moves.play(grazeFor-- > 0 ? "graze" : "stand", 1f, false);
		}
		moves.tick();
	}
}
