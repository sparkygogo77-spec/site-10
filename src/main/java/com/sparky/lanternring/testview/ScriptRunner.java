package com.sparky.lanternring.testview;

import com.sparky.lanternring.slide.SlideGround;
import com.sparky.lanternring.slide.SlidePhysics;
import com.sparky.lanternring.web.WebGrab;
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
				default -> fail(t, "unknown step " + s.does());
			}
		}
		if (!slid) {
			air = p.onGround() ? 0 : air + 1;
			mostAir = Math.max(mostAir, air);
		}
		for (TestScript.Check c : script.checksAt(t)) check(c, t);
		if (t >= script.ticks) {
			for (TestScript.Check c : script.checksAt(TestScript.END)) check(c, t);
			finished = true;
		}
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
			default -> {
				ok = false;
				seen = "unknown check";
			}
		}
		note("tick " + t + ": " + c.why() + " - " + seen + (ok ? " (ok)" : " (FAIL)"));
		if (!ok) fail(t, c.why() + " (" + seen + ", want " + c.what() + " " + round(c.value()) + ")");
	}

	private boolean fail(int t, String why) {
		if (failure == null) failure = "tick " + t + ": " + why;
		finished = true;
		return false;
	}

	private void note(String s) {
		notes.add(s);
	}

	private static Vec3 forward(ServerPlayer p) {
		double r = Math.toRadians(p.getYRot());
		return new Vec3(-Math.sin(r), 0, Math.cos(r));
	}

	private static String round(double d) {
		return String.valueOf(Math.round(d * 100) / 100.0);
	}

	private static String fmt(Vec3 v) {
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
		return mobs.get(name);
	}
}
