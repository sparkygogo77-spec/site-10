package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.net.SpeedFxPayload;
import com.sparky.lanternring.net.SpeedPayload;
import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedMath;
import com.sparky.lanternring.speed.SpeedNumbers;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * ⚡ SUPERSPEED (J, 16 Dec: "give me super speed attempt"): super speed on a key (C). Tap it: on or off. Hold it: the run
 * builds to the top speed (let go and it settles back to a cruise). Shift + tap: the next feel (smooth sprint,
 * lightning streak, time-slow), live. Shift while running fast: a skid stop. Ctrl stays sneak (🎯 GUNFEEL).
 *
 * <p>The run is the client's, like every move: before the game moves the player ({@link #beforeMove}) this sets the
 * speed along the run's heading; after ({@link #afterMove}) it reads what the move hit. A wall met fast enough is run up;
 * water is run across; a wall you cannot run stops you where you are (you never carry on sliding at full speed); a
 * stop brakes along the way you were going, so it never slides through blocks (the game's own collision moves you).
 * Chunks: the run never goes faster than keeps {@code chunk_lead} seconds of loaded ground ahead.
 * Every number is a slider on the Super speed page ({@link SuperSpeedScreen}); each feel keeps its own set.
 */
public final class SuperSpeedClient {
	private static KeyMapping key;
	private static SpeedNumbers nums;
	private static Path file;

	private static boolean on, keyWas, shiftAtPress, shiftWas;
	private static int held;
	private static double build, bps, cap = Double.POSITIVE_INFINITY;
	private static @Nullable Vec3 dir;
	private static boolean wall, water, wasWater, wasTop, holding, controlled, skidHold;
	private static int wallTicks, skid, period = 1, lastPeriod = 1, sendTimer, message;
	private static double climb, wallEntry, wallStartY;
	private static float roll, prevRoll, fov, prevFov, yawWas;
	private static @Nullable Vec3 lastPos;
	private static double measured;

	/** Tests and the handover: what the last runs did. */
	public static double topMeasured, wallClimbed, slowestCap = Double.POSITIVE_INFINITY;
	public static int capTicks, wallRuns, waterTicks, skids, runTicks;

	private SuperSpeedClient() {
	}

	public static void register(KeyMapping.Category category) {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.super_speed", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, category));
		file = FabricLoader.getInstance().getConfigDir().resolve("lanternring-superspeed.json");
		nums = SpeedNumbers.load(file);
		ClientTickEvents.START_CLIENT_TICK.register(SuperSpeedClient::keys);
		ClientTickEvents.END_CLIENT_TICK.register(SuperSpeedClient::after);
		ClientPlayNetworking.registerGlobalReceiver(SpeedFxPayload.TYPE, (payload, context) -> SpeedLooks.handle(payload));
		SpeedLooks.register();
	}

	/** The Super speed key (tests press it). */
	public static KeyMapping key() {
		return key;
	}

	public static SpeedNumbers numbers() {
		return nums;
	}

	public static void save() {
		nums.feel = feel();
		nums.save(file);
	}

	/** The feel now (the Ring Lab's Movement row, so J can rate the three). */
	public static SpeedNumbers.Feel feel() {
		return SpeedNumbers.Feel.valueOf(LabSettings.get().speedFeel.name());
	}

	public static void setFeel(SpeedNumbers.Feel f) {
		LabSettings.get().speedFeel = LabSettings.SpeedFeel.valueOf(f.name());
		LabSettings.get().save();
		save();
	}

	static double num(String key) {
		return nums.get(feel(), key);
	}

	public static boolean on() {
		return on;
	}

	/** The run's speed now, blocks a second (what the run asks for; {@link #measured} is what the move made). */
	public static double speed() {
		return bps;
	}

	public static double measured() {
		return measured;
	}

	/** 0..1 of the top speed. */
	public static double share() {
		return Mth.clamp(bps / Math.max(1, num(SpeedNumbers.TOP)), 0, 1);
	}

	public static int period() {
		return period;
	}

	public static boolean wallRunning() {
		return wall;
	}

	public static boolean waterRunning() {
		return water;
	}

	public static boolean skidding() {
		return skid > 0;
	}

	/** Super speed has the run (the slide and the sneak's crouch leave Shift to it). */
	public static boolean owns() {
		return on && bps > 8 || skid > 0;
	}

	/** The run sets the move this tick: the movement keys' own push is left out (LocalPlayerMixin.modifyInput), so the speed is the run's. */
	public static boolean steers() {
		return controlled;
	}

	/** Super speed's line is on the action bar now (C held, or just after a change): other bars wait. */
	public static boolean barShown() {
		return on && (message > 0 || holding);
	}

	/** Tests: on or off without the key. */
	public static void set(boolean value) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		if (value && !on) turnOn(p);
		if (!value && on) turnOff(p);
	}

	/** Tests: hold the build (as if the key were held). */
	public static void hold(boolean value) {
		forcedHold = value;
	}

	private static boolean forcedHold;

	private static void keys(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			on = wall = water = false;
			bps = build = 0;
			skid = 0;
			dir = null;
			lastPos = null;
			SpeedFields.setWaterRunner(null);
			SpeedFields.setFastRunner(null);
			SpeedFields.setClient(List.of());
			return;
		}
		boolean down = key.isDown() && mc.gui.screen() == null;
		int clicks = 0;
		while (key.consumeClick()) clicks++;
		int tap = (int) Math.round(num(SpeedNumbers.TAP) * 20);
		if (down && !keyWas || clicks > 0 && !down && !keyWas) {
			held = 0;
			shiftAtPress = LanternShift.down();
			if (shiftAtPress) LanternShift.used();
		}
		if (down) {
			held++;
			// Held from off: on, and building.
			if (!on && held == tap + 1 && !shiftAtPress) turnOn(p);
		}
		boolean quick = clicks > 0 && !down && !keyWas;
		if (!down && keyWas || quick) {
			if (held <= tap) {
				if (shiftAtPress) nextFeel(p);
				else if (on) turnOff(p);
				else turnOn(p);
			}
		}
		keyWas = down;
		holding = on && (down && held > tap || forcedHold);
		// Shift while running fast: a skid stop, low and quick, along the way you were going.
		boolean shift = LanternShift.down();
		if (shift && !shiftWas && on && bps > 12 && p.onGround() && !wall && skid == 0) {
			skid = (int) Math.round(num(SpeedNumbers.SKID) * 20) + 2;
			skidHold = true;
			skids++;
			Feel.post("speed_skid", (float) Math.min(1, bps / 40));
			SpeedSounds.skid(p, bps);
		}
		// Shift still held after a skid keeps you planted; let go of it to run again.
		if (!shift) skidHold = false;
		shiftWas = shift;
	}

	private static void turnOn(LocalPlayer p) {
		if (chargedRing(p) == null) {
			p.sendOverlayMessage(Component.translatable("speed.lanternring.needs_ring").withStyle(ChatFormatting.GRAY));
			return;
		}
		on = true;
		double flat = p.getDeltaMovement().horizontalDistance() * 20;
		bps = Math.max(bps, flat);
		build = SpeedMath.buildFor(bps, num(SpeedNumbers.TOP));
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		dir = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		message = 40;
		Feel.post("speed_on", 1f);
		SpeedSounds.on(p, true);
		WhatsNewClient.tell("super_speed");
	}

	private static void turnOff(LocalPlayer p) {
		on = false;
		message = 30;
		Feel.post("speed_off", (float) Math.max(0.3, share()));
		SpeedSounds.on(p, false);
		send(p);
	}

	private static void nextFeel(LocalPlayer p) {
		LanternShift.used();
		setFeel(feel().next());
		message = 50;
		Feel.post("speed_feel", 1f);
		SpeedSounds.feel(p);
		WhatsNewClient.tell("super_speed.feel");
	}

	private static @Nullable ItemStack chargedRing(LocalPlayer p) {
		var inventory = p.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.getItem() instanceof PowerRingItem && PowerRingItem.getCharge(stack) > 0) return stack;
		}
		ItemStack worn = com.sparky.lanternring.RingSlot.worn(p);
		return worn.getItem() instanceof PowerRingItem && PowerRingItem.getCharge(worn) > 0 ? worn : null;
	}

	private static boolean able(LocalPlayer p) {
		return chargedRing(p) != null && !p.getAbilities().flying && !p.isFallFlying() && !p.isPassenger() && !p.isSpectator() && !p.isSleeping()
				&& !SuperJumpInput.airborne() && !PowerSlide.locked() && !(p.isInWater() && !nearSurface(p)) && p.isAlive();
	}

	private static boolean nearSurface(LocalPlayer p) {
		return p.getFluidHeight(FluidTags.WATER) < 0.8;
	}

	/** LocalPlayer.aiStep, before the game moves the player: the run's speed along its heading. */
	public static void beforeMove(LocalPlayer p) {
		Minecraft mc = Minecraft.getInstance();
		controlled = false;
		if (!able(p)) {
			if (bps > 0 || wall) {
				bps = build = 0;
				wall = false;
				skid = 0;
			}
			SpeedFields.setWaterRunner(null);
			SpeedFields.setFastRunner(null);
			return;
		}
		double top = num(SpeedNumbers.TOP);
		if (!on && bps <= SpeedMath.SPRINT_BPS + 0.5) {
			bps = build = 0;
			wall = false;
			SpeedFields.setWaterRunner(null);
			SpeedFields.setFastRunner(null);
			return;
		}
		controlled = true;
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), left = new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
		boolean screen = mc.gui.screen() != null;
		double fwd = screen ? 0 : (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
		double str = screen ? 0 : (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
		Vec3 want = ahead.scale(fwd).add(left.scale(str));
		boolean input = want.lengthSqr() > 1e-4;
		if (dir == null) dir = ahead;
		if (wall) {
			wallStep(p, fwd > 0);
			return;
		}
		boolean braking = !on || !input || skid > 0 || skidHold || input && want.normalize().dot(dir) < -0.5 && bps > 8;
		if (braking) {
			bps = SpeedMath.brake(bps, top, skid > 0 || skidHold ? num(SpeedNumbers.SKID) : num(SpeedNumbers.BRAKE));
			build = SpeedMath.buildFor(bps, top);
			if (skid > 0 && --skid == 0) Feel.post("speed_skid_end", 1f);
		} else {
			want = want.normalize();
			double share = bps / Math.max(1, top);
			// The run turns toward where you steer: quicker slow, heavier fast; hardly at all in the air.
			double grip = Mth.clamp(num(SpeedNumbers.GRIP) / 100 * (1.25 - 0.6 * share), 0.02, 1) * (p.onGround() || water ? 1 : 0.3);
			Vec3 turned = dir.add(want.subtract(dir).scale(grip));
			dir = turned.lengthSqr() < 1e-4 ? want : turned.normalize();
			if (p.onGround() || water) build = SpeedMath.build(build, true, holding, num(SpeedNumbers.CRUISE) / 100, num(SpeedNumbers.BUILD), num(SpeedNumbers.BRAKE));
			double target = SpeedMath.speed(build, top);
			if (target > cap) {
				target = cap;
				capTicks++;
				slowestCap = Math.min(slowestCap, cap);
			}
			bps = target >= bps ? target : Math.max(target, SpeedMath.brake(bps, top, num(SpeedNumbers.BRAKE)));
			build = Math.min(build, SpeedMath.buildFor(bps, top));
			runTicks++;
		}
		// Water holds you while you are fast enough; climb back out of a shallow dip.
		double waterFrom = num(SpeedNumbers.WATER_FROM);
		boolean waterOk = bps >= waterFrom && waterFrom < SpeedNumbers.num(SpeedNumbers.WATER_FROM).max() - 1e-3;
		SpeedFields.setWaterRunner(waterOk ? p : null);
		SpeedFields.setFastRunner(bps > 12 ? p : null);
		Vec3 v = p.getDeltaMovement();
		double vy = v.y;
		if (waterOk && p.isInWater() && nearSurface(p)) vy = Math.max(vy, 0.28);
		double perTick = bps / 20;
		p.setDeltaMovement(dir.x * perTick, vy, dir.z * perTick);
		if (on && input && !braking && bps > 7) p.setSprinting(true);
		if (bps <= 0.01 && !on) {
			bps = build = 0;
			p.setDeltaMovement(0, vy, 0);
		}
	}

	/** LocalPlayer.aiStep, after the game moved the player: what the move hit. */
	public static void afterMove(LocalPlayer p) {
		Vec3 pos = p.position();
		// On a wall the climb counts too (the bar shows how fast you go up it).
		double moved = lastPos == null ? 0 : wall ? pos.distanceTo(lastPos) : Math.hypot(pos.x - lastPos.x, pos.z - lastPos.z);
		lastPos = pos;
		if (moved > 30) moved = 0;
		measured = moved * 20;
		if (!controlled || wall) return;
		topMeasured = Math.max(topMeasured, measured);
		if (p.horizontalCollision && bps > SpeedMath.SPRINT_BPS) {
			if (canWallRun(p)) startWall(p);
			else {
				// Whatever you could not run through stops you here: the run keeps only what the move made.
				double made = measured;
				if (made < bps * 0.85) {
					if (bps > 18 && made < bps * 0.5) {
						Feel.post("speed_bump", (float) Math.min(1, bps / 60));
						SpeedSounds.bump(p, bps);
					}
					bps = Math.max(0, made);
					build = SpeedMath.buildFor(bps, num(SpeedNumbers.TOP));
				}
			}
		}
		boolean onWater = p.onGround() && p.level().getFluidState(BlockPos.containing(pos.x, pos.y - 0.2, pos.z)).is(FluidTags.WATER);
		water = onWater;
		if (water) waterTicks++;
		if (water && !wasWater) Feel.post("speed_water", (float) Math.min(1, bps / 30));
		wasWater = water;
	}

	private static boolean solidAhead(LocalPlayer p, double up, double reach) {
		Vec3 at = p.position().add(dir.scale(reach)).add(0, up, 0);
		BlockPos b = BlockPos.containing(at);
		return !p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty();
	}

	private static boolean canWallRun(LocalPlayer p) {
		double from = num(SpeedNumbers.WALL_FROM);
		if (from >= SpeedNumbers.num(SpeedNumbers.WALL_FROM).max() - 1e-3 || bps < from || dir == null) return false;
		Minecraft mc = Minecraft.getInstance();
		if (!mc.options.keyUp.isDown()) return false;
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		return ahead.dot(dir) > 0.5 && solidAhead(p, 0.5, 0.75) && solidAhead(p, 1.5, 0.75);
	}

	private static void startWall(LocalPlayer p) {
		wall = true;
		wallTicks = 0;
		wallEntry = bps;
		wallStartY = p.getY();
		climb = SpeedMath.wallClimb(bps, num(SpeedNumbers.WALL_CLIMB) / 100);
		wallRuns++;
		Feel.post("speed_wall", (float) Math.min(1, bps / 40));
		SpeedSounds.wall(p);
	}

	/** Up the wall: pressed to it, climbing as the run carried you, until over the top, out of grip or W let go. */
	private static void wallStep(LocalPlayer p, boolean forward) {
		wallTicks++;
		boolean chest = solidAhead(p, 1.4, 0.75), feet = solidAhead(p, 0.2, 0.75);
		boolean ceiling = p.verticalCollision && p.getDeltaMovement().y > 0 && wallTicks > 2;
		wallClimbed = Math.max(wallClimbed, p.getY() - wallStartY);
		if (!feet && !chest) {
			// Over the top: on, at what is left of the run.
			wall = false;
			bps = Math.max(SpeedMath.SPRINT_BPS + 1, wallEntry * 0.6);
			build = SpeedMath.buildFor(bps, num(SpeedNumbers.TOP));
			p.setDeltaMovement(dir.x * bps / 20, 0.42, dir.z * bps / 20);
			Feel.post("speed_wall_top", 1f);
			return;
		}
		if (!forward || wallTicks > num(SpeedNumbers.WALL_GRIP) * 20 || climb < 0.15 || ceiling) {
			// Out of grip: off the wall, a little push back.
			wall = false;
			bps = 0;
			build = 0;
			p.setDeltaMovement(-dir.x * 0.15, Math.min(0, p.getDeltaMovement().y), -dir.z * 0.15);
			return;
		}
		climb *= 0.93;
		p.setDeltaMovement(dir.x * 0.12, climb, dir.z * 0.12);
		SpeedLooks.wallBits(p, dir);
	}

	private static void after(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return;
		double top = num(SpeedNumbers.TOP);
		double share = Mth.clamp(bps / Math.max(1, top), 0, 1);
		// Chunks: the first one ahead not loaded on this client sets how fast the run may go.
		if (controlled && dir != null && p.tickCount % 2 == 0) {
			double lead = num(SpeedNumbers.CHUNK_LEAD), look = top * lead + 32, ahead = Double.POSITIVE_INFINITY;
			for (double d = 4; d <= look; d += 6) {
				Vec3 at = p.position().add(dir.scale(d));
				if (!mc.level.hasChunk(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4)) {
					ahead = Math.max(0, d - 6);
					break;
				}
			}
			cap = SpeedMath.chunkCap(ahead, lead);
		} else if (!controlled) cap = Double.POSITIVE_INFINITY;
		// The top, and the world slowing round you.
		boolean top95 = on && share > 0.95;
		if (top95 && !wasTop) Feel.post("speed_top", 1f);
		wasTop = on && share > 0.9;
		period = on && controlled ? SpeedMath.worldPeriod(share, num(SpeedNumbers.SLOW_FROM) / 100, num(SpeedNumbers.WORLD)) : 1;
		if (period > 1 && lastPeriod == 1) {
			Feel.post("speed_slow_in", 1f);
			SpeedSounds.slow(p, true);
		} else if (period == 1 && lastPeriod > 1) {
			Feel.post("speed_slow_out", 1f);
			SpeedSounds.slow(p, false);
		}
		lastPeriod = period;
		List<SpeedFields.Field> fields = new ArrayList<>(SpeedLooks.remoteFields(mc));
		if (period > 1) fields.add(new SpeedFields.Field(p.getId(), p.getX(), p.getY(), p.getZ(), num(SpeedNumbers.SLOW_RADIUS), period));
		SpeedFields.setClient(fields);
		// The view: wider with speed, a lean into turns, level on a wall.
		prevFov = fov;
		float fovGoal = controlled ? (float) (num(SpeedNumbers.FOV) / 100 * SpeedMath.smooth(share)) : 0f;
		fov += (fovGoal - fov) * 0.25f;
		prevRoll = roll;
		float yawNow = p.getYRot();
		float turn = Mth.wrapDegrees(yawNow - yawWas);
		yawWas = yawNow;
		float rollGoal = controlled && !wall && p.onGround() ? (float) SpeedMath.lean(turn, share, num(SpeedNumbers.LEAN)) : 0f;
		if (skid > 0) rollGoal += 4f;
		roll += (rollGoal - roll) * 0.2f;
		// Tell the server (and through it everyone near).
		if (on || controlled) {
			if (++sendTimer >= 2) send(p);
		}
		// The action bar: the feel and the speed while the key is held or just after a change.
		if (message > 0 || holding) {
			if (message > 0) message--;
			String feelName = Component.translatable("lab.lanternring.speed_feel." + feel().id()).getString();
			Component line = on ? Component.translatable("speed.lanternring.bar", feelName, Math.round(measured), Math.round(top))
					: Component.translatable("speed.lanternring.bar_off", feelName);
			p.sendOverlayMessage(line.copy().withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY));
		}
		SpeedSounds.tick(mc, p);
	}

	private static void send(LocalPlayer p) {
		sendTimer = 0;
		if (!ClientPlayNetworking.canSend(SpeedPayload.TYPE)) return;
		int flags = (on ? SpeedPayload.ON : 0) | (wall ? SpeedPayload.WALL : 0) | (water ? SpeedPayload.WATER : 0) | (skid > 0 ? SpeedPayload.SKID : 0);
		float[] n = new float[SpeedPayload.COUNT];
		n[SpeedPayload.RADIUS] = (float) num(SpeedNumbers.SLOW_RADIUS);
		n[SpeedPayload.HIT_FROM] = (float) num(SpeedNumbers.HIT_FROM);
		n[SpeedPayload.LAUNCH] = (float) (num(SpeedNumbers.LAUNCH) / 100);
		n[SpeedPayload.HEARTS] = (float) num(SpeedNumbers.HIT_HEARTS);
		n[SpeedPayload.TOP] = (float) num(SpeedNumbers.TOP);
		n[SpeedPayload.STEP] = (float) num(SpeedNumbers.STEP_UP);
		n[SpeedPayload.SAFE_FALL] = (float) num(SpeedNumbers.SAFE_FALL);
		n[SpeedPayload.AHEAD] = (float) num(SpeedNumbers.CHUNK_AHEAD);
		ClientPlayNetworking.send(new SpeedPayload(flags, (float) bps, (float) share(), feel().ordinal(), period, n));
	}

	/** The view's width multiplier (1 = none), for AbstractClientPlayerMixin. */
	public static float fov(float partial) {
		return 1f + Mth.lerp(partial, prevFov, fov);
	}

	/** The lean into turns and the skid, degrees (CameraMixin). */
	public static float roll(float partial) {
		return Mth.lerp(partial, prevRoll, roll);
	}

	/** Tests: forget what the last runs did. */
	public static void clearStats() {
		topMeasured = wallClimbed = 0;
		slowestCap = Double.POSITIVE_INFINITY;
		capTicks = wallRuns = waterTicks = skids = runTicks = 0;
	}

	/** Tests: the cap the chunks put on the run now (b/s; infinite when nothing ahead is missing). */
	public static double chunkCap() {
		return cap;
	}
}
