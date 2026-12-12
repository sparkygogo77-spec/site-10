package com.sparky.lanternring.testview;

import com.sparky.lanternring.slide.SlideGround;
import com.sparky.lanternring.slide.SlidePhysics;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebLinePayload;
import com.sparky.lanternring.web.WebCrater;
import com.sparky.lanternring.web.WebGlob;
import com.sparky.lanternring.web.WebGrab;
import com.sparky.lanternring.web.WebRope;
import com.sparky.lanternring.web.WebShooters;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * TESTVIEW: plays one {@link TestScript} tick by tick on a {@link Stage}. The gametest stage is a server test's own
 * space with a mock player; the world stage is a spot beside J in his own world with a stand-in he can watch. Same
 * steps, same checks, same result: one source, two ways to run it.
 */
public final class ScriptRunner {
	/** Where the test happens. Positions given to it are relative to the test's corner. */
	public interface Stage {
		ServerLevel level();

		Vec3 abs(Vec3 rel);

		Vec3 rel(Vec3 abs);

		/** The body the steps move: a mock player in a gametest, a fake player (mirrored by a mannequin) in the world. */
		ServerPlayer standIn();

		/** Called for every mob made, so the stage can clear them later. */
		default void made(Entity e) {
		}
	}

	public final TestScript script;
	public final Stage stage;
	private final Map<String, Entity> mobs = new LinkedHashMap<>();
	private final Map<String, Vec3> mobStart = new LinkedHashMap<>();
	private final List<String> notes = new ArrayList<>();
	private double slideSpeed = -1;
	private int air, mostAir, blocked, throwsAtStart, lastTick;
	private String failure;
	private boolean finished;
	/** WEB6: each hand's anchor once its line stuck; the slam's start height and the crater before it; globs before. */
	private final Vec3[] anchors = new Vec3[2];
	private double slamFrom = Double.NaN;
	private WebCrater.Crater slamCrater;
	private boolean slamLanded;
	private int globsAtStart;
	/** 🧟 ZOMBIEMOD: the zombies words and the test's own zombies game. */
	private final ZombieWords zm = new ZombieWords(this);

	public ScriptRunner(TestScript script, Stage stage) {
		this.script = script;
		this.stage = stage;
	}

	/** Places the scene's blocks, the stand-in and the mobs. Returns false (with {@link #why()}) if a name is wrong. */
	public boolean build() {
		ServerLevel level = stage.level();
		for (TestScript.Box b : script.scene) {
			Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(b.block())).orElse(null);
			if (block == null) return fail(0, "no block called " + b.block());
			for (int x = Math.min(b.from()[0], b.to()[0]); x <= Math.max(b.from()[0], b.to()[0]); x++)
				for (int y = Math.min(b.from()[1], b.to()[1]); y <= Math.max(b.from()[1], b.to()[1]); y++)
					for (int z = Math.min(b.from()[2], b.to()[2]); z <= Math.max(b.from()[2], b.to()[2]); z++)
						level.setBlock(BlockPos.containing(stage.abs(new Vec3(x, y, z))), block.defaultBlockState(), 2);
		}
		ServerPlayer p = stage.standIn();
		Vec3 at = stage.abs(new Vec3(script.standIn[0], script.standIn[1], script.standIn[2]));
		p.snapTo(at.x, at.y, at.z, script.yaw, script.pitch);
		p.setYHeadRot(script.yaw);
		if (!script.mode.isEmpty()) p.setGameMode(net.minecraft.world.level.GameType.byName(script.mode, net.minecraft.world.level.GameType.SURVIVAL));
		if (!script.hold.isEmpty()) {
			var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(script.hold)).orElse(null);
			if (item == null) return fail(0, "no item called " + script.hold);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		}
		for (TestScript.Mob m : script.mobs) {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(m.id())).orElse(null);
			if (type == null) return fail(0, "no mob called " + m.id());
			Vec3 where = stage.abs(new Vec3(m.at()[0], m.at()[1], m.at()[2]));
			Entity e;
			if (m.egg()) {
				// The same way a spawn egg used on a block makes it (MODMOBS2's eggs), so a missing egg fails here.
				var egg = SpawnEggItem.byId(type).orElse(null);
				if (egg == null) return fail(0, m.id() + " has no spawn egg");
				e = type.spawn(level, new ItemStack(egg), null, BlockPos.containing(where), EntitySpawnReason.SPAWN_ITEM_USE, true, false);
			} else {
				e = type.create(level, EntitySpawnReason.COMMAND);
				if (e != null) {
					e.snapTo(where.x, where.y, where.z, 0, 0);
					level.addFreshEntity(e);
				}
			}
			if (e == null) return fail(0, m.id() + " could not be made here");
			e.snapTo(where.x, where.y, where.z, e.getYRot(), 0);
			mobs.put(m.name(), e);
			mobStart.put(m.name(), e.position());
			stage.made(e);
		}
		throwsAtStart = WebGrab.throwsLanded;
		globsAtStart = WebGlob.fired;
		return true;
	}

	/** Runs tick {@code t} (1-based): its steps, then its checks; the end checks after the last tick. */
	public void tick(int t) {
		if (finished) return;
		lastTick = t;
		ServerPlayer p = stage.standIn();
		boolean slid = false;
		for (TestScript.Step s : script.stepsAt(t)) {
			switch (s.does()) {
				case "wait" -> {
				}
				case "slide" -> {
					slid = true;
					slide(p, s, t);
				}
				case "walk" -> {
					Vec3 v = forward(p).scale(s.num("speed", SlidePhysics.SPRINT)).add(0, p.onGround() ? -0.08 : p.getDeltaMovement().y - 0.08, 0);
					p.setDeltaMovement(v);
					p.move(MoverType.SELF, v);
				}
				case "jump" -> {
					if (p.onGround()) {
						Vec3 v = new Vec3(p.getDeltaMovement().x, s.num("power", 0.42), p.getDeltaMovement().z);
						p.setDeltaMovement(v);
						p.move(MoverType.SELF, v);
					}
				}
				case "turn" -> {
					float yaw = p.getYRot() + (float) s.num("yaw", 0);
					float pitch = (float) Math.max(-90, Math.min(90, p.getXRot() + s.num("pitch", 0)));
					if (s.num().containsKey("pitch_min")) pitch = (float) Math.max(s.num("pitch_min", -90), pitch);
					p.setYRot(yaw);
					p.setYHeadRot(yaw);
					p.setXRot(pitch);
				}
				case "grab" -> {
					if (!WebGrab.grab(p, 0, mobs.get(s.mob()))) fail(t, "the " + s.mob() + " could not be grabbed");
				}
				case "let_go" -> WebGrab.letGo(p, 0, true);
				case "mob_walk" -> {
					// Sent on the first tick and again whenever it stopped short (its own goals may stop it).
					if (mobs.get(s.mob()) instanceof Mob mob && (t == s.from() || mob.getNavigation().isDone())) {
						Vec3 to = stage.abs(new Vec3(s.to3()[0], s.to3()[1], s.to3()[2]));
						if (mob.position().distanceTo(to) > 1.5 && !mob.getNavigation().moveTo(to.x, to.y, to.z, s.num("speed", 1.0)) && t == s.from())
							note("the " + s.mob() + " found no path at tick " + t);
					}
					if (mobs.get(s.mob()) instanceof Mob mob && (t - s.from()) % 20 == 0)
						note("tick " + t + ": " + s.mob() + " at " + fmt(stage.rel(mob.position())) + (mob.getNavigation().isInProgress() ? ", walking" : ", standing")
								+ (mob.getTarget() != null ? ", after " + mob.getTarget().getName().getString() : "") + (mob.isNoAi() ? ", no AI" : ""));
				}
				case "shoot" -> {
					if (t == s.from()) shoot(p, s, t);
				}
				case "drop" -> {
					int hand = (int) s.num("hand", 0);
					WebShooters.handle(p, new WebLinePayload(p.getId(), hand, WebLinePayload.DROP, 0, 0, 0));
					anchors[hand] = null;
				}
				case "slam" -> slam(p, s, t);
				case "glob" -> {
					if (t == s.from()) glob(p, s, t);
				}
				default -> {
					String why = zm.step(s, t);
					if (why != null) fail(t, why);
				}
			}
		}
		zm.tick(t);
		if (!slid) {
			air = p.onGround() ? 0 : air + 1;
			mostAir = Math.max(mostAir, air);
		}
		for (TestScript.Check c : script.checksAt(t)) check(c, t);
		if (t >= script.ticks) {
			for (TestScript.Check c : script.checksAt(TestScript.END)) check(c, t);
			finished = true;
		}
		if (finished) zm.end();
	}

	/** The slide, as SLIDESLAM2's server test drives it: along the stand-in's facing, hugging each step down. */
	private void slide(ServerPlayer p, TestScript.Step s, int t) {
		if (slideSpeed < 0) slideSpeed = SlidePhysics.entry(s.num("speed", SlidePhysics.SPRINT));
		if (slideSpeed <= 0) return;
		// "until_x": the slide ends once the stand-in is that far along (the end of the run-out).
		if (s.num().containsKey("until_x") && stage.rel(p.position()).x >= s.num("until_x", 0)) return;
		if (t == s.from()) p.move(MoverType.SELF, new Vec3(0, -0.2, 0));
		Vec3 v = forward(p).scale(slideSpeed).add(0, -0.08, 0);
		if (SlideGround.blockedAhead(p, v)) {
			blocked++;
			note("blocked at tick " + t + " at " + fmt(stage.rel(p.position())));
			slideSpeed = 0;
			return;
		}
		double y0 = p.getY();
		p.setDeltaMovement(v);
		p.move(MoverType.SELF, v);
		if (!p.onGround()) SlideGround.snapDown(p, SlidePhysics.STEP_DOWN);
		air = p.onGround() ? 0 : air + 1;
		mostAir = Math.max(mostAir, air);
		slideSpeed = SlidePhysics.step(slideSpeed, p.getY() - y0);
	}

	/**
	 * WEB6: a line shot as the shooter's client shoots it: along the stand-in's look (or at "target"), the first
	 * block it meets; water gives no anchor (WEB4). The server takes it as from a real client (WebShooters.handle).
	 */
	private void shoot(ServerPlayer p, TestScript.Step s, int t) {
		int hand = (int) s.num("hand", 0);
		if (!WebShooterItem.canShoot(p, hand)) {
			fail(t, "no web-shooter for hand " + hand + " (hold one)");
			return;
		}
		BlockHitResult hit = ray(p, aim(p, s), WebRope.RANGE);
		if (hit.getType() != HitResult.Type.BLOCK) {
			fail(t, "the line met nothing within " + (int) WebRope.RANGE + " blocks");
			return;
		}
		if (!stage.level().getFluidState(hit.getBlockPos()).isEmpty()) {
			note("tick " + t + ": the line went into water at " + fmt(stage.rel(hit.getLocation())) + ": no anchor");
			return;
		}
		Vec3 at = hit.getLocation();
		WebShooters.handle(p, new WebLinePayload(p.getId(), hand, WebLinePayload.STICK, at.x, at.y, at.z));
		if (WebShooters.out(p, hand)) {
			anchors[hand] = at;
			note("tick " + t + ": line " + hand + " stuck at " + fmt(stage.rel(at)) + ", " + round(at.distanceTo(p.getEyePosition())) + " blocks out");
		} else fail(t, "the server refused the line to " + fmt(stage.rel(at)));
	}

	/**
	 * WEB6: the slam as the shooter's client does it: a line shot straight down on the first tick, then dragged down
	 * at "speed" blocks a tick until the feet land; the server lands it (crater, hits). A stand-in the server's player
	 * list does not hold (the world's fake player) is landed here the same way, since the server's tick skips it.
	 */
	private void slam(ServerPlayer p, TestScript.Step s, int t) {
		if (slamLanded) return;
		int hand = (int) s.num("hand", 0);
		if (t == s.from()) {
			if (!WebShooterItem.canShoot(p, hand)) {
				fail(t, "no web-shooter for hand " + hand + " (hold one)");
				return;
			}
			BlockHitResult hit = ray(p, new Vec3(0, -1, 0), WebRope.RANGE);
			if (hit.getType() != HitResult.Type.BLOCK) {
				fail(t, "no ground under the stand-in to slam into");
				return;
			}
			Vec3 at = hit.getLocation();
			WebShooters.handle(p, new WebLinePayload(s.num("breaks", 0) != 0 ? 1 : 0, hand, WebLinePayload.SLAM, at.x, at.y, at.z));
			slamFrom = p.getY();
			slamCrater = WebCrater.last(p);
			note("tick " + t + ": slam line down to " + fmt(stage.rel(at)) + ", " + round(p.getY() - at.y) + " blocks to fall");
			return;
		}
		if (Double.isNaN(slamFrom)) return;
		if (WebCrater.last(p) != slamCrater || !p.onGround() && !WebShooters.slamming(p) && listed(p)) {
			slamLanded = true;
			return;
		}
		if (!p.onGround()) {
			Vec3 v = new Vec3(0, -s.num("speed", 1.2), 0);
			p.setDeltaMovement(v);
			p.move(MoverType.SELF, v);
		}
		if (p.onGround() && !listed(p)) {
			WebShooters.slam(p, slamFrom - p.getY(), s.num("breaks", 0) != 0);
			slamLanded = true;
		}
	}

	/** Whether the server's own tick sees {@code p} (a gametest's mock player yes, the world's fake player no). */
	private boolean listed(ServerPlayer p) {
		return stage.level().getServer().getPlayerList().getPlayer(p.getUUID()) == p;
	}

	/** WEB6: a glob as the shooter's client fires it: at a mob ("height" a share of its height up) or along the look. */
	private void glob(ServerPlayer p, TestScript.Step s, int t) {
		int hand = (int) s.num("hand", 0);
		if (!WebShooterItem.canShoot(p, hand)) {
			fail(t, "no web-shooter for hand " + hand + " (hold one)");
			return;
		}
		Entity target = s.mob().isEmpty() ? null : mobs.get(s.mob());
		Vec3 eye = p.getEyePosition(), hit;
		if (target != null) {
			Vec3 aim = new Vec3(target.getX(), target.getY() + target.getBbHeight() * s.num("height", 0.5), target.getZ());
			BlockHitResult wall = ray(p, aim.subtract(eye), aim.distanceTo(eye));
			if (wall.getType() == HitResult.Type.BLOCK) {
				fail(t, "a block is between the stand-in and the " + s.mob());
				return;
			}
			hit = target.getBoundingBox().clip(eye, aim.add(aim.subtract(eye).normalize())).orElse(aim);
		} else {
			BlockHitResult b = ray(p, aim(p, s), WebRope.RANGE);
			if (b.getType() != HitResult.Type.BLOCK) {
				fail(t, "the glob met nothing");
				return;
			}
			hit = b.getLocation();
		}
		int before = WebGlob.fired;
		WebGlob.fire(p, hand, target == null ? -1 : target.getId(), hit);
		if (WebGlob.fired == before) fail(t, "the glob was not fired (too far?)");
		else note("tick " + t + ": glob fired at " + (target == null ? "the block" : "the " + s.mob()) + " at " + fmt(stage.rel(hit)));
	}

	/** The way a step aims: at its "target" spot, else along the stand-in's look. */
	private Vec3 aim(ServerPlayer p, TestScript.Step s) {
		if (s.to3() == null) return p.getLookAngle();
		return stage.abs(new Vec3(s.to3()[0], s.to3()[1], s.to3()[2])).subtract(p.getEyePosition());
	}

	private BlockHitResult ray(ServerPlayer p, Vec3 dir, double range) {
		Vec3 from = dir.y < -0.99 ? p.position() : p.getEyePosition();
		return stage.level().clip(new ClipContext(from, from.add(dir.normalize().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
	}

	private void check(TestScript.Check c, int t) {
		if (failure != null) return;
		ServerPlayer p = stage.standIn();
		Entity m = c.mob().isEmpty() ? null : mobs.get(c.mob());
		boolean ok;
		String seen;
		switch (c.what()) {
			case "x_at_least" -> {
				double x = stage.rel(p.position()).x;
				ok = x >= c.value();
				seen = "x " + round(x);
			}
			case "max_air_ticks" -> {
				ok = mostAir <= c.value();
				seen = "most air " + mostAir + " tick(s)";
			}
			case "never_blocked" -> {
				ok = blocked == 0;
				seen = blocked + " block(s) in the way";
			}
			case "on_ground" -> {
				ok = p.onGround();
				seen = ok ? "on the ground" : "in the air at " + fmt(stage.rel(p.position()));
			}
			case "held" -> {
				ok = WebGrab.holding(p, 0) == m;
				seen = ok ? "held" : "not held";
			}
			case "reeled_within" -> {
				double d = m.getBoundingBox().getCenter().distanceTo(p.getEyePosition());
				ok = d <= c.value();
				seen = round(d) + " blocks from the eye";
			}
			case "thrown" -> {
				ok = WebGrab.flying(m) || WebGrab.throwsLanded > throwsAtStart;
				seen = ok ? "thrown" : "not thrown";
			}
			case "throw_speed_at_least" -> {
				ok = WebGrab.lastThrowSpeed >= c.value();
				seen = "speed " + round(WebGrab.lastThrowSpeed) + " b/t";
			}
			case "mob_alive" -> {
				ok = m != null && m.isAlive() && !m.isRemoved();
				seen = ok ? "alive" : "gone";
			}
			case "mob_moved_at_least" -> {
				double d = m.position().subtract(mobStart.get(c.mob())).horizontalDistance();
				ok = d >= c.value();
				seen = "moved " + round(d) + " blocks";
			}
			case "line_stuck" -> {
				int hand = (int) c.value();
				ok = anchors[hand] != null;
				seen = ok ? "line " + hand + " stuck at " + fmt(stage.rel(anchors[hand])) : "line " + hand + " not stuck";
			}
			case "line_free" -> {
				int hand = (int) c.value();
				ok = anchors[hand] == null;
				seen = ok ? "line " + hand + " not out" : "line " + hand + " still out";
			}
			case "slammed" -> {
				ok = slamLanded && WebCrater.last(p) != slamCrater;
				seen = ok ? "landed, " + WebShooters.lastSlamHits + " hit" : slamLanded ? "landed but nothing happened" : "still falling";
			}
			case "crater_at_least" -> {
				WebCrater.Crater k = WebCrater.last(p);
				ok = k != null && k != slamCrater && k.radius >= c.value();
				seen = k == null || k == slamCrater ? "no crater" : "crater " + round(k.radius) + " blocks across the middle, " + k.cracks.size() + " cracked";
			}
			case "globbed" -> {
				ok = WebGlob.fired > globsAtStart;
				seen = (WebGlob.fired - globsAtStart) + " glob(s) fired";
			}
			case "mob_webbed" -> {
				ok = m != null && WebGlob.webbed(m);
				seen = ok ? "webbed" : "not webbed";
			}
			default -> {
				ZombieWords.Seen r = zm.check(c, t);
				ok = r.ok();
				seen = r.seen();
			}
		}
		if (c.not()) ok = !ok;
		note("tick " + t + ": " + c.why() + " - " + seen + (ok ? " (ok)" : " (FAIL)"));
		if (!ok) fail(t, c.why() + " (" + seen + ", want " + c.what() + " " + round(c.value()) + ")");
	}

	private boolean fail(int t, String why) {
		if (failure == null) failure = "tick " + t + ": " + why;
		finished = true;
		zm.end();
		return false;
	}

	void note(String s) {
		notes.add(s);
	}

	private static Vec3 forward(ServerPlayer p) {
		double r = Math.toRadians(p.getYRot());
		return new Vec3(-Math.sin(r), 0, Math.cos(r));
	}

	static String round(double d) {
		return String.valueOf(Math.round(d * 100) / 100.0);
	}

	static String fmt(Vec3 v) {
		return round(v.x) + " " + round(v.y) + " " + round(v.z);
	}

	public boolean finished() {
		return finished;
	}

	public boolean passed() {
		return finished && failure == null;
	}

	/** Why it failed, or null. */
	public String why() {
		return failure;
	}

	public int lastTick() {
		return lastTick;
	}

	public List<String> notes() {
		return notes;
	}

	public Entity mob(String name) {
		Entity e = mobs.get(name);
		return e != null ? e : zm.mob(name);
	}
}
