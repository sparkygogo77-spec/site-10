package com.sparky.lanternring.carriage;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.CorpsShots;
import com.sparky.lanternring.corps.CorpsVillager;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * BLUEVILLAGE: the Hope Carriage (J, 2026-12-12: working carriages villagers travel in by horse, like a wandering
 * villager). A {@link CarriageHorse} between the shafts pulls it; whoever sits on the box drives: a Blue Lantern
 * coachman follows roads from village to village (see {@link CarriageRoute}), a player steers with the walking keys.
 * Four more sit under the roof. The server moves the horse and the carriage trails it on its axles.
 */
public class HopeCarriage extends VehicleEntity {
	public static final int SEATS = 5, DRIVER = 0;
	/** Seat tops in the carriage's own space, in pixels (right, up, ahead). The last two look back. */
	private static final double[][] SEAT = {{0, 31.4, 17}, {6, 28, -20.5}, {-6, 28, -20.5}, {6, 28, 3.4}, {-6, 28, 3.4}};
	/** How far a sitting body's feet are below what it sits on. */
	private static final double SIT = 0.6;

	private static final EntityDataAccessor<Integer> HORSE = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.FLOAT);
	/** 🩸 BODIES: turned over onto its left (-1) or right (1) side; 0 on its wheels. */
	private static final EntityDataAccessor<Integer> OVER = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SEAT_0 = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SEAT_1 = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SEAT_2 = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SEAT_3 = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SEAT_4 = SynchedEntityData.defineId(HopeCarriage.class, EntityDataSerializers.INT);

	private static final Identifier CAMERA = LanternRing.id("carriage_camera");
	private static final byte BELL = 70, BOARD_RIGHT = 71, BOARD_LEFT = 72, STRUCK = 73;

	/** Who it should arrive with on its first tick: the horse always, and a coachman unless it's a player's own. */
	private boolean fresh = true, coachman = true;
	@Nullable
	private UUID horseId;
	private int horseGone, wantSeat = -1, hoofs;
	private float fallSpeed;
	private boolean jumpWas;
	private final CarriageRoute route = new CarriageRoute(this);

	// Client: the springs under the body, the hanging lamps, the wheels, the doors.
	public float wheelFront, oWheelFront, wheelRear, oWheelRear, pitch, oPitch, roll, oRoll, heave, oHeave, lampX, oLampX, lampZ, oLampZ, flag, oFlag;
	public float doorRight, oDoorRight, doorLeft, oDoorLeft, bell, oBell;
	private float pitchV, rollV, heaveV, lampXV, lampZV, bellV, lastForward, lastYaw;
	private int doorRightFor, doorLeftFor;
	private double lastY;
	private boolean seen;

	public HopeCarriage(EntityType<? extends HopeCarriage> type, Level level) {
		super(type, level);
		blocksBuilding = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HORSE, -1);
		builder.define(SPEED, 0f);
		builder.define(OVER, 0);
		for (int i = 0; i < SEATS; i++) builder.define(seatData(i), -1);
	}

	private static EntityDataAccessor<Integer> seatData(int seat) {
		return switch (seat) {
			case 0 -> SEAT_0;
			case 1 -> SEAT_1;
			case 2 -> SEAT_2;
			case 3 -> SEAT_3;
			default -> SEAT_4;
		};
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	/** A player's own: no coachman comes with it. */
	public void withoutCoachman() {
		coachman = false;
	}

	public CarriageRoute route() {
		return route;
	}

	@Nullable
	public CarriageHorse horse() {
		int id = entityData.get(HORSE);
		return id >= 0 && level().getEntity(id) instanceof CarriageHorse h && h.isAlive() ? h : null;
	}

	/** Blocks a tick along the road. */
	public float speed() {
		return entityData.get(SPEED);
	}

	// ---- seats ------------------------------------------------------------------------------------

	public int seatOf(Entity e) {
		for (int i = 0; i < SEATS; i++) if (entityData.get(seatData(i)) == e.getId()) return i;
		return -1;
	}

	@Nullable
	public Entity sitter(int seat) {
		int id = entityData.get(seatData(seat));
		Entity e = id < 0 ? null : level().getEntity(id);
		return e != null && e.getVehicle() == this ? e : null;
	}

	private boolean free(int seat) {
		int id = entityData.get(seatData(seat));
		for (Entity e : getPassengers()) if (e.getId() == id) return false;
		return true;
	}

	private int freeSeat() {
		for (int i = 1; i < SEATS; i++) if (free(i)) return i;
		return free(DRIVER) ? DRIVER : -1;
	}

	/** Whether a bench under the roof is free. */
	public boolean hasRoom() {
		return getPassengers().size() < SEATS && freeSeat() > 0;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().size() < SEATS && !isRemoved();
	}

	@Override
	protected void addPassenger(Entity passenger) {
		if (!level().isClientSide()) {
			int seat = wantSeat >= 0 && free(wantSeat) ? wantSeat : passenger instanceof CorpsVillager v && v.isCoachman() && free(DRIVER) ? DRIVER : freeSeat();
			if (seat >= 0) entityData.set(seatData(seat), passenger.getId());
			wantSeat = -1;
		}
		super.addPassenger(passenger);
		stepBack(passenger, true);
		if (!level().isClientSide() && tickCount > 5) {
			door(passenger.position().subtract(position()).dot(CarriageMaths.forward(getYRot() + 90)) > 0);
		}
	}

	@Override
	protected void removePassenger(Entity passenger) {
		int seat = seatOf(passenger);
		super.removePassenger(passenger);
		stepBack(passenger, false);
		if (level().isClientSide() || seat < 0) return;
		entityData.set(seatData(seat), -1);
		if (seat != DRIVER) door(seat % 2 == 1);
	}

	/** The third person view stands far enough back to see the whole carriage. */
	private void stepBack(Entity passenger, boolean on) {
		if (level().isClientSide() || !(passenger instanceof Player p)) return;
		AttributeInstance far = p.getAttribute(Attributes.CAMERA_DISTANCE);
		if (far == null) return;
		far.removeModifier(CAMERA);
		if (on) far.addTransientModifier(new AttributeModifier(CAMERA, 6, AttributeModifier.Operation.ADD_VALUE));
	}

	/** A door opens and shuts, and the body dips on that side. */
	private void door(boolean right) {
		level().broadcastEntityEvent(this, right ? BOARD_RIGHT : BOARD_LEFT);
		level().playSound(null, blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.NEUTRAL, 0.6f, 1.2f);
	}

	/** A seat's place in the world: the top of the cushion, turned and tipped with the carriage. */
	public Vec3 seatPos(int seat) {
		double[] s = SEAT[Math.max(0, seat)];
		Vec3 f = CarriageMaths.forward(getYRot()), r = CarriageMaths.forward(getYRot() + 90);
		double ahead = s[2] / 16;
		return position().add(r.scale(s[0] / 16)).add(f.scale(ahead)).add(0, s[1] / 16 - Math.sin(getXRot() * Mth.DEG_TO_RAD) * ahead, 0);
	}

	/** Which way a seat looks, from the carriage's nose (the front bench looks back). */
	private static float seatTurn(int seat) {
		return seat >= 3 ? 180f : 0f;
	}

	@Override
	protected void positionRider(Entity rider, Entity.MoveFunction move) {
		int seat = seatOf(rider);
		Vec3 at = seatPos(seat < 0 ? 1 : seat);
		move.accept(rider, at.x, at.y - SIT, at.z);
		if (rider instanceof Player) {
			// You turn with the carriage, and can still look round.
			float turned = Mth.wrapDegrees(getYRot() - yRotO);
			rider.setYRot(rider.getYRot() + turned);
			rider.setYHeadRot(rider.getYHeadRot() + turned);
			rider.setYBodyRot(getYRot() + seatTurn(seat));
		} else if (rider instanceof Mob m) {
			float yaw = getYRot() + seatTurn(seat);
			float head = Mth.wrapDegrees(m.getYHeadRot() - yaw);
			m.setYRot(yaw);
			m.setYBodyRot(yaw);
			m.setYHeadRot(yaw + Mth.clamp(head, -70, 70));
		}
	}

	@Override
	public void onPassengerTurned(Entity passenger) {
		passenger.setYBodyRot(getYRot() + seatTurn(seatOf(passenger)));
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 r = CarriageMaths.forward(getYRot() + 90);
		boolean right = passenger.position().subtract(position()).dot(r) >= 0;
		for (double side : right ? new double[] {1.9, -1.9, 2.6, -2.6} : new double[] {-1.9, 1.9, -2.6, 2.6}) {
			Vec3 at = position().add(r.scale(side));
			double y = RoadPlan.ground(level(), at.x, at.z, getY());
			if (Double.isNaN(y)) continue;
			Vec3 to = new Vec3(at.x, y, at.z);
			if (level().noCollision(passenger, passenger.getDimensions(Pose.STANDING).makeBoundingBox(to))) return to;
		}
		return position().add(0, 1.4, 0);
	}

	// ---- hands on it --------------------------------------------------------------------------------

	@Override
	public boolean isPickable() {
		return !isRemoved();
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (player.isShiftKeyDown()) {
			if (!level().isClientSide()) ring();
			return InteractionResult.SUCCESS;
		}
		// Near the front: the box, if nobody drives. Otherwise a bench under the roof.
		double ahead = at.dot(CarriageMaths.forward(getYRot()));
		return climbOn(player, ahead > 0.6 ? DRIVER : -1);
	}

	InteractionResult climbOn(Player player, int seat) {
		if (player.getVehicle() == this) return InteractionResult.PASS;
		if (level().isClientSide()) return InteractionResult.SUCCESS;
		wantSeat = seat >= 0 && free(seat) ? seat : freeSeat();
		if (wantSeat < 0 || !player.startRiding(this)) {
			wantSeat = -1;
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer p) {
			WhatsNew.done(p, "carriage.ride");
			p.sendOverlayMessage(Component.translatable(seatOf(player) == DRIVER ? "message.lanternring.carriage_drive" : "message.lanternring.carriage_ride"));
		}
		return InteractionResult.SUCCESS;
	}

	/** Puts someone in a seat. */
	public boolean seat(Entity e, int seat) {
		wantSeat = seat;
		boolean ok = e.startRiding(this, true, true);
		wantSeat = -1;
		return ok;
	}

	public void ring() {
		level().broadcastEntityEvent(this, BELL);
		level().playSound(null, blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 0.9f, 1.5f);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		Entity by = source.getEntity();
		if (by != null && (by.getVehicle() == this || by instanceof CorpsVillager)) return false;
		level.broadcastEntityEvent(this, STRUCK);
		// A stout carriage: it takes several good blows.
		return super.hurtServer(level, source, amount * 0.25f);
	}

	@Override
	protected Item getDropItem() {
		return Carriages.CARRIAGE_ITEM;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide() && reason.shouldDestroy()) {
			CarriageHorse h = horse();
			if (h != null) h.unhitch();
		}
		super.remove(reason);
	}

	// ---- driving ----------------------------------------------------------------------------------------

	@Override
	public void tick() {
		if (getHurtTime() > 0) setHurtTime(getHurtTime() - 1);
		if (getDamage() > 0) setDamage(getDamage() - 1);
		super.tick();
		if (level() instanceof ServerLevel level) {
			if (fresh) arrive(level);
			drive(level);
		} else {
			animate();
		}
	}

	/** First tick in the world: its horse in the shafts, and its coachman on the box. */
	private void arrive(ServerLevel level) {
		fresh = false;
		putHorse(level);
		if (!coachman || !free(DRIVER)) return;
		CorpsVillager v = CorpsMobs.CORPS_VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (v == null) return;
		v.setCorps(Corps.BLUE);
		v.becomeCoachman(blockPosition());
		v.snapTo(getX(), getY() + 1.4, getZ(), getYRot(), 0);
		level.addFreshEntity(v);
		seat(v, DRIVER);
	}

	private void putHorse(ServerLevel level) {
		CarriageHorse h = Carriages.HORSE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (h == null) return;
		Vec3 at = position().add(CarriageMaths.forward(getYRot()).scale(CarriageMaths.FRONT + CarriageMaths.HITCH));
		double y = RoadPlan.ground(level, at.x, at.z, getY());
		h.snapTo(at.x, Double.isNaN(y) ? getY() : y, at.z, getYRot(), 0);
		h.setYBodyRot(getYRot());
		h.setYHeadRot(getYRot());
		h.setTamed(true);
		h.setPersistenceRequired();
		level.addFreshEntity(h);
		takeHorse(h);
	}

	private void takeHorse(CarriageHorse h) {
		horseId = h.getUUID();
		horseGone = 0;
		entityData.set(HORSE, h.getId());
		h.hitch(this);
	}

	/** 🩸 BODIES: its horse went down or bolted under it (J, note 69: "would flip the carriage attached to it"): over it goes, everyone out. */
	public void overturn(int side) {
		if (over() != 0) return;
		entityData.set(OVER, side >= 0 ? 1 : -1);
		entityData.set(SPEED, 0f);
		ejectPassengers();
		level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.WOOD_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 1.6f, 0.6f);
		level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.CHAIN_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 0.7f);
	}

	public int over() {
		return entityData.get(OVER);
	}

	private void drive(ServerLevel level) {
		if (over() != 0) {
			entityData.set(SPEED, 0f);
			settle(level);
			return;
		}
		CarriageHorse h = horse();
		if (h == null && horseId != null && level.getEntity(horseId) instanceof CarriageHorse found && found.isAlive()) {
			takeHorse(found);
			h = found;
		}
		Entity driver = sitter(DRIVER);
		if (h == null) {
			entityData.set(SPEED, 0f);
			settle(level);
			// The coachman's ring calls another horse half a minute after the last one is gone.
			if (++horseGone > 600 && driver instanceof CorpsVillager v && v.isCoachman()) {
				putHorse(level);
				CarriageHorse n = horse();
				if (n != null) CorpsShots.summon(level, n.position(), n.getBbHeight(), 1.4f, Corps.BLUE);
			}
			return;
		}
		h.hitch(this);
		float want = 0, steer = 0;
		if (driver instanceof ServerPlayer p) {
			Input in = p.getLastClientInput();
			want = in.forward() ? in.sprint() ? CarriageMaths.CANTER : CarriageMaths.TROT : in.backward() ? -CarriageMaths.BACK : 0;
			steer = ((in.right() ? 1 : 0) - (in.left() ? 1 : 0)) * 90;
			// Only turning: the horse steps round at a slow walk.
			if (want == 0 && steer != 0) want = CarriageMaths.WALK * 0.6f;
			if (in.jump() && !jumpWas) ring();
			jumpWas = in.jump();
		} else if (driver instanceof CorpsVillager v && v.isCoachman()) {
			route.tick(level, v, h);
			want = route.wantSpeed();
			steer = Mth.wrapDegrees(route.wantYaw() - h.getYRot());
		}
		pull(level, h, want, steer);
	}

	/** One tick of road: the horse turns and steps, the axles follow. {@code steer} is how far it wants to turn, in degrees. */
	private void pull(ServerLevel level, CarriageHorse h, float want, float steer) {
		float speed = CarriageMaths.ease(speed(), want);
		if (h.isInWater()) speed = Math.min(speed, 0.06f);
		float max = CarriageMaths.turnRate(speed);
		float yaw = h.getYRot() + Mth.clamp(steer, -max, max) * (speed < 0 ? -1 : 1);
		float bend = Mth.wrapDegrees(yaw - getYRot());
		if (Math.abs(bend) > CarriageMaths.LOCK) yaw = getYRot() + Math.signum(bend) * CarriageMaths.LOCK;
		h.setYRot(yaw);
		h.setYBodyRot(yaw);
		h.setYHeadRot(yaw);
		Vec3 before = h.position();
		fallSpeed = h.isInWater() ? 0.04f : h.onGround() ? -0.08f : Math.max(-1.5f, (fallSpeed - 0.08f) * 0.98f);
		Vec3 step = CarriageMaths.forward(yaw).scale(speed).add(0, fallSpeed, 0);
		h.setDeltaMovement(step);
		h.move(MoverType.SELF, step);
		h.setDeltaMovement(Vec3.ZERO);
		h.resetFallDistance();
		double went = h.position().subtract(before).horizontalDistance();
		if (went < Math.abs(speed) * 0.5) speed *= 0.5f;
		if (speed != 0) h.needsSync = true;
		entityData.set(SPEED, Math.abs(speed) < 0.002f ? 0f : speed);

		// The axles. A horse that was moved far off takes the carriage with it.
		boolean jumped = h.distanceToSqr(this) > 100;
		double near = jumped ? h.getY() : getY();
		Vec3 front = CarriageMaths.frontAxle(h.position(), yaw);
		Vec3 rear = CarriageMaths.rearAxle(front, jumped ? front.subtract(CarriageMaths.forward(yaw)) : position().subtract(CarriageMaths.forward(getYRot()).scale(CarriageMaths.REAR)));
		float face = CarriageMaths.yawOf(front.subtract(rear));
		double fy = axle(level, front, face, near), ry = axle(level, rear, face, near);
		double share = CarriageMaths.REAR / CarriageMaths.BASE;
		double y = Mth.lerp(share, ry, fy);
		setYRot(getYRot() + Mth.wrapDegrees(face - getYRot()));
		float tilt = (float) -(Mth.atan2(fy - ry, CarriageMaths.BASE) * Mth.RAD_TO_DEG);
		setXRot(Mth.lerp(0.3f, getXRot(), Mth.clamp(tilt, -30, 30)));
		setPos(Mth.lerp(share, rear.x, front.x), jumped ? y : getY() + Mth.clamp((y - getY()) * 0.4, -0.45, 0.3), Mth.lerp(share, rear.z, front.z));
		if (speed != 0) needsSync = true;
		sounds(level, h, Math.abs(speed));
		shove(level, h, Math.abs(speed));
	}

	/** The ground under an axle: the higher of its two wheels carries it. */
	private static double axle(Level level, Vec3 at, float yaw, double near) {
		Vec3 r = CarriageMaths.forward(yaw + 90).scale(0.85);
		double a = RoadPlan.ground(level, at.x + r.x, at.z + r.z, near), b = RoadPlan.ground(level, at.x - r.x, at.z - r.z, near);
		if (Double.isNaN(a) && Double.isNaN(b)) return near - 0.4;
		return Double.isNaN(a) ? b : Double.isNaN(b) ? a : Math.max(a, b);
	}

	/** No horse: it only stands (or drops) where it is. */
	private void settle(ServerLevel level) {
		double y = RoadPlan.ground(level, getX(), getZ(), getY());
		double to = Double.isNaN(y) ? getY() - 0.4 : y;
		if (Math.abs(to - getY()) > 0.001) setPos(getX(), getY() + Mth.clamp(to - getY(), -0.4, 0.2), getZ());
	}

	private void sounds(ServerLevel level, CarriageHorse h, float speed) {
		if (speed < 0.02f) return;
		hoofs += Math.round(speed * 100);
		if (hoofs < 55) return;
		hoofs = 0;
		boolean road = RoadPlan.isRoad(level.getBlockState(BlockPos.containing(getX(), getY() - 0.1, getZ())));
		level.playSound(null, h.blockPosition(), road ? SoundEvents.HORSE_STEP_WOOD : SoundEvents.HORSE_STEP, SoundSource.NEUTRAL, 0.5f, 0.85f + random.nextFloat() * 0.2f);
		if (random.nextInt(3) == 0) level.playSound(null, blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 0.25f, 0.6f + random.nextFloat() * 0.3f);
	}

	/** Anyone in the way is shouldered aside; a monster hit at speed is hurt too. */
	private void shove(ServerLevel level, CarriageHorse h, float speed) {
		if (speed < 0.05f) return;
		Vec3 f = CarriageMaths.forward(getYRot()), r = CarriageMaths.forward(getYRot() + 90);
		AABB box = getBoundingBox().minmax(h.getBoundingBox()).inflate(0.1);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != h && e.getVehicle() == null && e.isAlive() && !e.isSpectator())) {
			Vec3 d = e.position().subtract(position());
			double across = d.dot(r), along = d.dot(f);
			if (Math.abs(across) > 1.5 || along < -2.6 || along > 5.2) continue;
			double push = (across >= 0 ? 1 : -1) * (0.12 + speed * 0.6);
			e.push(r.x * push + f.x * speed * 0.4, speed * 0.3, r.z * push + f.z * speed * 0.4);
			RingPowers.syncVelocity(e);
			if (speed > 0.17f && e instanceof Enemy && e.hurtTime == 0) e.hurtServer(level, damageSources().generic(), 5);
		}
	}

	// ---- client: springs, wheels, lamps --------------------------------------------------------------------

	@Override
	public void handleEntityEvent(byte id) {
		switch (id) {
			case BELL -> bellV += 24;
			case BOARD_RIGHT -> {
				doorRightFor = 16;
				rollV += 1.1f;
			}
			case BOARD_LEFT -> {
				doorLeftFor = 16;
				rollV -= 1.1f;
			}
			case STRUCK -> rollV += random.nextBoolean() ? 1.6f : -1.6f;
			default -> super.handleEntityEvent(id);
		}
	}

	private void animate() {
		oWheelFront = wheelFront;
		oWheelRear = wheelRear;
		oPitch = pitch;
		oRoll = roll;
		oHeave = heave;
		oLampX = lampX;
		oLampZ = lampZ;
		oFlag = flag;
		oDoorRight = doorRight;
		oDoorLeft = doorLeft;
		oBell = bell;
		Vec3 f = CarriageMaths.forward(getYRot());
		float forward = (float) ((getX() - xo) * f.x + (getZ() - zo) * f.z);
		float turned = Mth.wrapDegrees(getYRot() - lastYaw);
		float rise = (float) (getY() - lastY);
		if (!seen || Math.abs(forward) > 2) {
			seen = true;
			forward = turned = rise = lastForward = 0;
		}
		float gain = forward - lastForward;
		lastForward = forward;
		lastYaw = getYRot();
		lastY = getY();
		wheelFront += forward / CarriageMaths.WHEEL_FRONT * Mth.RAD_TO_DEG;
		wheelRear += forward / CarriageMaths.WHEEL_REAR * Mth.RAD_TO_DEG;
		// The body rides on its springs: it squats as the horse pulls, leans out of a bend, bounces over a step.
		float rough = Math.abs(forward) * 1.6f;
		pitchV += gain * -42 - pitch * 0.16f + Mth.sin(wheelRear * 0.031f) * rough * 0.35f;
		rollV += turned * forward * -1.1f - roll * 0.14f + Mth.sin(wheelRear * 0.019f + 1) * rough * 0.45f;
		heaveV += -rise * 0.5f - heave * 0.22f;
		pitch = Mth.clamp(pitch + (pitchV *= 0.84f), -7, 7);
		roll = Mth.clamp(roll + (rollV *= 0.86f), -7, 7);
		// On its side it stays there, with a bounce as it lands.
		if (over() != 0) roll = oRoll + (over() * 86 - oRoll) * 0.24f;
		heave = Mth.clamp(heave + (heaveV *= 0.78f), -0.12f, 0.12f);
		lampXV += gain * 190 + pitchV * 0.9f - lampX * 0.1f + Mth.sin(tickCount * 0.11f + getId()) * 0.05f;
		lampZV += turned * forward * 5 + rollV * 0.9f - lampZ * 0.1f + Mth.sin(tickCount * 0.083f) * 0.05f;
		lampX = Mth.clamp(lampX + (lampXV *= 0.93f), -50, 50);
		lampZ = Mth.clamp(lampZ + (lampZV *= 0.93f), -50, 50);
		bellV += -bell * 0.3f;
		bell = Mth.clamp(bell + (bellV *= 0.88f), -60, 60);
		flag += 0.12f + Math.abs(forward) * 1.1f;
		if (doorRightFor > 0) doorRightFor--;
		if (doorLeftFor > 0) doorLeftFor--;
		doorRight = Mth.lerp(0.35f, doorRight, doorRightFor > 5 ? 82 : 0);
		doorLeft = Mth.lerp(0.35f, doorLeft, doorLeftFor > 5 ? 82 : 0);
	}

	/** How hard the body jolted this tick (client; FeelWatch passes it on to your view). */
	public float jolt() {
		return Math.abs(heaveV);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 160 * 160;
	}

	// ---- saving ----------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putBoolean("Fresh", fresh);
		out.putBoolean("Coachman", coachman);
		out.putInt("Over", over());
		if (horseId != null) out.store("Horse", UUIDUtil.CODEC, horseId);
		route.save(out);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		fresh = in.getBooleanOr("Fresh", true);
		coachman = in.getBooleanOr("Coachman", true);
		entityData.set(OVER, in.getIntOr("Over", 0));
		horseId = in.read("Horse", UUIDUtil.CODEC).orElse(null);
		route.load(in);
	}
}
