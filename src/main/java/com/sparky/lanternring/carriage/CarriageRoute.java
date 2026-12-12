package com.sparky.lanternring.carriage;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.RingTuning;
import com.sparky.lanternring.corps.CorpsVillager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A coachman's round: wait at a village (passengers climb down, others climb on, he trades from the box), ring the
 * bell, drive the road to the next village's bell, and round again. With no other village near he takes his
 * passengers on an outing and brings them home. At night he waits for morning.
 */
public final class CarriageRoute {
	/** How far he looks for another village, and how near counts as there. */
	private static final int REACH = 192, THERE = 7;
	/** How far ahead on the way the horse aims. */
	private static final double LOOK = 3.2;

	private final HopeCarriage carriage;
	@Nullable
	private BlockPos home, target;
	private int wait = 100;
	private boolean outing;
	private List<Vec3> way = List.of();
	private int at, stuck, tries, standing;
	private float wantSpeed, wantYaw;
	/** Stops reached since it was loaded (a test counts them). */
	private int stops;

	CarriageRoute(HopeCarriage carriage) {
		this.carriage = carriage;
	}

	public float wantSpeed() {
		return wantSpeed;
	}

	public float wantYaw() {
		return wantYaw;
	}

	public int stops() {
		return stops;
	}

	public boolean waiting() {
		return target == null;
	}

	/** Sends him somewhere now. */
	public void sendTo(BlockPos to) {
		target = to;
		way = List.of();
		at = stuck = tries = 0;
	}

	void tick(ServerLevel level, CorpsVillager coach, CarriageHorse horse) {
		if (home == null) home = carriage.blockPosition();
		wantSpeed = 0;
		wantYaw = horse.getYRot();
		if (target == null) {
			stand(level, coach);
			return;
		}
		Vec3 here = horse.position();
		Vec3 goal = Vec3.atBottomCenterOf(target);
		if (here.subtract(goal).horizontalDistance() < THERE) {
			arrive(level);
			return;
		}
		if (at >= way.size()) {
			if (tries >= 3) {
				arrive(level);
				return;
			}
			// The next stretch of road, over what's loaded; after a miss, a breath before the next try.
			if (stuck-- > 0) return;
			way = RoadPlan.plan(level, here, goal);
			at = stuck = 0;
			if (way.size() < 4) {
				tries++;
				stuck = 40;
				way = List.of();
				return;
			}
			double gained = here.subtract(goal).horizontalDistance() - way.getLast().subtract(goal).horizontalDistance();
			tries = gained < 6 ? tries + 1 : 0;
		}
		follow(horse, here);
		// Not getting on: think again from here.
		if (Math.abs(carriage.speed()) >= 0.03f) {
			stuck = 0;
		} else if (++stuck > 60) {
			stuck = 0;
			tries++;
			way = List.of();
		}
	}

	/** Aims the horse a few blocks further along the way, slower into bends and near the end. */
	private void follow(CarriageHorse horse, Vec3 here) {
		while (at < way.size() && way.get(at).subtract(here).horizontalDistance() < LOOK) at++;
		Vec3 aim = way.get(Math.min(at, way.size() - 1));
		wantYaw = CarriageMaths.yawOf(aim.subtract(here));
		float off = Math.abs(Mth.wrapDegrees(wantYaw - horse.getYRot()));
		boolean slow = off > 28 || Math.abs(aim.y - here.y) > 0.6 || here.subtract(Vec3.atBottomCenterOf(target)).horizontalDistance() < THERE + 6;
		wantSpeed = slow ? CarriageMaths.WALK : CarriageMaths.TROT;
	}

	private void arrive(ServerLevel level) {
		target = null;
		way = List.of();
		at = stuck = tries = standing = 0;
		stops++;
		wait = RingTuning.CARRIAGE_STOP.ticks();
		carriage.ring();
		for (CorpsVillager v : level.getEntitiesOfClass(CorpsVillager.class, carriage.getBoundingBox().inflate(16))) {
			if (v.corps() == Corps.BLUE && v.getVehicle() == null) v.greet(carriage);
		}
	}

	private void stand(ServerLevel level, CorpsVillager coach) {
		if (coach.isTrading()) return;
		// Standing still: whoever came along climbs down, and then others may climb on.
		if (carriage.speed() == 0) {
			standing++;
			if (standing == 30 && stops > 0) letDown();
			if (standing > 120 && standing % 20 == 0) callPassengers(level);
		}
		if (--wait > 0) return;
		if (level.isDarkOutside()) {
			wait = 100;
			return;
		}
		BlockPos next = next(level);
		if (next == null) {
			wait = 400;
			return;
		}
		carriage.ring();
		coach.restockStall();
		sendTo(next);
	}

	private void letDown() {
		for (Entity e : List.copyOf(carriage.getPassengers())) {
			if (e instanceof CorpsVillager v && !v.isCoachman()) v.stopRiding();
		}
	}

	/** Up to two of the village's Blue Lanterns walk over and take a seat. */
	private void callPassengers(ServerLevel level) {
		long aboard = carriage.getPassengers().stream().filter(e -> e instanceof CorpsVillager v && !v.isCoachman()).count();
		if (aboard >= 2 || level.isDarkOutside() || !carriage.hasRoom()) return;
		Vec3 door = carriage.position().add(CarriageMaths.forward(carriage.getYRot() + 90).scale(1.9));
		for (CorpsVillager v : level.getEntitiesOfClass(CorpsVillager.class, carriage.getBoundingBox().inflate(20), CorpsVillager::freeToTravel)) {
			if (v.distanceToSqr(carriage) < 3.4 * 3.4) v.startRiding(carriage, true, true);
			else v.walkTo(door);
			if (++aboard >= 2) return;
		}
	}

	/** Where to next: another village's bell, else home from an outing, else an outing. */
	@Nullable
	private BlockPos next(ServerLevel level) {
		BlockPos here = carriage.blockPosition();
		List<BlockPos> towns = new ArrayList<>(level.getPoiManager().findAll(t -> t.is(PoiTypes.MEETING), p -> far(p, here) > 28, here, REACH, PoiManager.Occupancy.ANY).toList());
		for (CorpsVillager v : level.getEntitiesOfClass(CorpsVillager.class, carriage.getBoundingBox().inflate(REACH), v -> v.corps() == Corps.BLUE && v.leads())) {
			if (far(v.homePos(), here) > 28) towns.add(v.homePos());
		}
		RandomSource random = carriage.getRandom();
		if (!towns.isEmpty()) return towns.get(random.nextInt(towns.size()));
		if (outing && home != null && far(home, here) > 16) {
			outing = false;
			return home;
		}
		// The best of a few directions: the one whose road gets furthest.
		BlockPos best = null;
		double bestFar = 18;
		CarriageHorse h = carriage.horse();
		for (int i = 0; i < 4 && h != null; i++) {
			double a = random.nextDouble() * Math.PI * 2, r = 40 + random.nextInt(24);
			int x = here.getX() + (int) (Math.cos(a) * r), z = here.getZ() + (int) (Math.sin(a) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) continue;
			List<Vec3> road = RoadPlan.plan(level, h.position(), new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5));
			if (road.isEmpty()) continue;
			double got = road.getLast().distanceTo(carriage.position());
			if (got > bestFar) {
				bestFar = got;
				best = BlockPos.containing(road.getLast());
			}
		}
		outing = best != null;
		return best;
	}

	private static double far(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	void save(ValueOutput out) {
		if (home != null) out.store("RouteHome", BlockPos.CODEC, home);
		if (target != null) out.store("RouteTarget", BlockPos.CODEC, target);
		out.putInt("RouteWait", wait);
		out.putBoolean("RouteOuting", outing);
	}

	void load(ValueInput in) {
		home = in.read("RouteHome", BlockPos.CODEC).orElse(null);
		target = in.read("RouteTarget", BlockPos.CODEC).orElse(null);
		wait = in.getIntOr("RouteWait", 100);
		outing = in.getBooleanOr("RouteOuting", false);
	}
}
