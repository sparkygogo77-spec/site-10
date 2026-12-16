package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModParticles;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.net.SpeedFxPayload;
import com.sparky.lanternring.net.SpeedPayload;
import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedNumbers;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * ⚡ SUPERSPEED's looks, on every client, for every runner (the local one from SuperSpeedClient, others from the server's
 * SpeedFxPayload): afterimages of the runner left along the way ({@code ghosts}), the lightning streak's bolts crackling
 * along the trail ({@code lightning}), dust kicked up, sparks, the water's spray, bits of a wall run up; mobs hit burst.
 * On screen (the runner's own): speed lines from the edges ({@code streaks}), lightning licking at the edges, and the
 * cool tint of the slowed world ({@code tint}). All in the ring's corps colour, never white.
 */
public final class SpeedLooks {
	/** How long the trail is kept (ticks), and how far apart its afterimages are. */
	private static final int TRAIL = 14, GHOST_EVERY = 2;

	/** The runner standing, as boxes about the feet: head, body, two arms, two legs ({centre x, y, z, half x, y, z}, +z ahead). */
	private static final float[][] RUNNER = {
			{0f, 1.6f, 0.08f, 0.25f, 0.25f, 0.25f},
			{0f, 1.05f, 0f, 0.25f, 0.36f, 0.13f},
			{-0.37f, 1.1f, 0.12f, 0.12f, 0.34f, 0.12f},
			{0.37f, 1.1f, -0.12f, 0.12f, 0.34f, 0.12f},
			{-0.13f, 0.36f, 0.15f, 0.12f, 0.36f, 0.12f},
			{0.13f, 0.36f, -0.15f, 0.12f, 0.36f, 0.12f}};

	private record Point(Vec3 pos, Vec3 dir, long time) {
	}

	private static final class Runner {
		final ArrayDeque<Point> trail = new ArrayDeque<>();
		Corps corps = Corps.GREEN;
		SpeedNumbers.Feel feel = SpeedNumbers.Feel.LIGHTNING;
		double share, bps;
		boolean seen;
	}

	/** What the server said of runners near: flags, feel, period, speed, radius, when. */
	private record Remote(int flags, int feel, int period, float bps, float radius, long at) {
	}

	private static final Int2ObjectMap<Runner> RUNNERS = new Int2ObjectOpenHashMap<>();
	private static final Int2ObjectMap<Remote> REMOTE = new Int2ObjectOpenHashMap<>();
	/** Mob hits: where, when, how fast. */
	private record Burst(Vec3 at, long time, float bps, Corps corps) {
	}

	private static final List<Burst> BURSTS = new ArrayList<>();

	private SpeedLooks() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SpeedLooks::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(SpeedLooks::render);
		HudElementRegistry.addFirst(LanternRing.id("super_speed"), SpeedLooks::hud);
	}

	static void handle(SpeedFxPayload fx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		long now = mc.level.getGameTime();
		if (fx.kind() == SpeedFxPayload.STATE) {
			if ((fx.flags() & SpeedPayload.ON) == 0) REMOTE.remove(fx.entity());
			else REMOTE.put(fx.entity(), new Remote(fx.flags(), fx.feel(), fx.period(), fx.value(), fx.radius(), now));
			return;
		}
		// A mob sent flying: a burst where it was hit, felt by the runner and anyone close.
		Vec3 at = new Vec3(fx.x(), fx.y(), fx.z());
		Entity runner = mc.level.getEntity(fx.entity());
		Corps corps = runner instanceof AbstractClientPlayer pl ? FlightTrail.ringCorps(pl) : Corps.GREEN;
		BURSTS.add(new Burst(at, now, fx.value(), corps));
		boolean mine = fx.entity() == mc.player.getId();
		float k = (float) Math.min(1, fx.value() / 50);
		if (mine) {
			Feel.post("speed_hit", 0.5f + 0.5f * k, at);
			SpeedSounds.hit(mc.player, fx.value());
		} else {
			double d = at.distanceTo(mc.player.position());
			if (d < 16) Feel.post("speed_hit", (float) (k * (1 - d / 16)), at);
		}
		RandomSource r = mc.level.getRandom();
		mc.level.addParticle(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 0, 0, 0);
		Corps before = CorpsTint.enter(corps);
		try {
			for (int i = 0; i < 10; i++) {
				Vec3 v = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.6 + 0.4, r.nextGaussian()).scale(0.25 + 0.2 * k);
				LabFx.spawn(ModParticles.SPARK, at, v, 0.9f);
			}
		} finally {
			CorpsTint.restore(before);
		}
	}

	/** Slowed patches round runners near this client (SpeedFields: the client slows what it moves itself). */
	static List<SpeedFields.Field> remoteFields(Minecraft mc) {
		if (REMOTE.isEmpty() || mc.level == null) return List.of();
		List<SpeedFields.Field> out = new ArrayList<>();
		for (Int2ObjectMap.Entry<Remote> e : REMOTE.int2ObjectEntrySet()) {
			Remote r = e.getValue();
			if (r.period <= 1) continue;
			Entity who = mc.level.getEntity(e.getIntKey());
			if (who != null) out.add(new SpeedFields.Field(who.getId(), who.getX(), who.getY(), who.getZ(), r.radius, r.period));
		}
		return out;
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			RUNNERS.clear();
			REMOTE.clear();
			BURSTS.clear();
			return;
		}
		long now = mc.level.getGameTime();
		REMOTE.values().removeIf(r -> now - r.at > 20 || now < r.at);
		BURSTS.removeIf(b -> now - b.time > 12);
		for (Runner r : RUNNERS.values()) r.seen = false;
		RandomSource rand = mc.level.getRandom();
		for (AbstractClientPlayer p : mc.level.players()) {
			boolean local = p == mc.player;
			Remote remote = REMOTE.get(p.getId());
			double bps;
			SpeedNumbers.Feel feel;
			if (local) {
				bps = SuperSpeedClient.speed();
				feel = SuperSpeedClient.feel();
			} else if (remote != null) {
				bps = remote.bps;
				feel = SpeedNumbers.Feel.values()[Mth.clamp(remote.feel, 0, 2)];
			} else continue;
			if (bps < 9) continue;
			Runner r = RUNNERS.computeIfAbsent(p.getId(), k -> new Runner());
			r.seen = true;
			r.corps = FlightTrail.ringCorps(p);
			r.feel = feel;
			r.bps = bps;
			r.share = Mth.clamp(bps / Math.max(1, SuperSpeedClient.numbers().get(feel, SpeedNumbers.TOP)), 0, 1);
			Vec3 pos = p.position();
			Vec3 move = pos.subtract(p.xo, p.yo, p.zo);
			Vec3 dir = move.horizontalDistanceSqr() > 1e-4 ? new Vec3(move.x, 0, move.z).normalize() : r.trail.isEmpty() ? new Vec3(0, 0, 1) : r.trail.peekFirst().dir;
			r.trail.addFirst(new Point(pos, dir, now));
			while (r.trail.size() > TRAIL) r.trail.removeLast();
			bits(mc, p, r, dir, rand, local, remote);
		}
		RUNNERS.values().removeIf(r -> {
			if (r.seen) return false;
			// Let the trail run out behind a runner who stopped.
			if (!r.trail.isEmpty()) r.trail.removeLast();
			return r.trail.isEmpty();
		});
	}

	/** Dust off the heels, sparks of the streak, spray off the water. */
	private static void bits(Minecraft mc, AbstractClientPlayer p, Runner r, Vec3 dir, RandomSource rand, boolean local, Remote remote) {
		Vec3 back = dir.scale(-0.6);
		Vec3 feet = p.position().add(back);
		boolean water = local ? SuperSpeedClient.waterRunning() : remote != null && (remote.flags & SpeedPayload.WATER) != 0;
		if (water) {
			for (int i = 0; i < 3; i++) {
				Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(i == 0 ? 0.4 : -0.4);
				mc.level.addParticle(ParticleTypes.SPLASH, feet.x + side.x, feet.y + 0.1, feet.z + side.z, side.x * 0.6, 0.25 + rand.nextDouble() * 0.2, side.z * 0.6);
			}
			if (p.tickCount % 2 == 0) mc.level.addParticle(ParticleTypes.CLOUD, feet.x, feet.y + 0.1, feet.z, back.x * 0.1, 0.02, back.z * 0.1);
		} else if (p.onGround()) {
			BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
			BlockState ground = mc.level.getBlockState(below);
			if (!ground.isAir()) {
				int n = r.share > 0.6 ? 3 : 1;
				for (int i = 0; i < n; i++) {
					Vec3 v = back.scale(0.15 + rand.nextDouble() * 0.2).add((rand.nextDouble() - 0.5) * 0.2, 0.12 + rand.nextDouble() * 0.15, (rand.nextDouble() - 0.5) * 0.2);
					mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), feet.x, feet.y + 0.05, feet.z, v.x, v.y, v.z);
				}
			}
		}
		float bolt = (float) (SuperSpeedClient.numbers().get(r.feel, SpeedNumbers.LIGHTNING) / 100);
		if (bolt > 0 && r.share > 0.3 && rand.nextFloat() < bolt * (float) r.share) {
			Corps before = CorpsTint.enter(r.corps);
			try {
				Vec3 at = p.position().add(back).add((rand.nextDouble() - 0.5) * 0.5, 0.2 + rand.nextDouble() * 1.4, (rand.nextDouble() - 0.5) * 0.5);
				LabFx.spawn(ModParticles.SPARK, at, new Vec3((rand.nextDouble() - 0.5) * 0.1, 0.05, (rand.nextDouble() - 0.5) * 0.1), 0.7f);
			} finally {
				CorpsTint.restore(before);
			}
		}
	}

	/** Bits off the wall you are running up. */
	static void wallBits(LocalPlayer p, Vec3 dir) {
		if (p.tickCount % 2 != 0) return;
		Vec3 at = p.position().add(dir.scale(0.5));
		BlockPos b = BlockPos.containing(at.x, at.y + 0.3, at.z);
		BlockState wall = p.level().getBlockState(b);
		if (wall.isAir()) return;
		for (int i = 0; i < 3; i++)
			p.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, wall), at.x, at.y + 0.1, at.z, -dir.x * 0.15, -0.1, -dir.z * 0.15);
	}

	private static void render(LevelRenderContext ctx) {
		if (RUNNERS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float partial = ctx.levelState().worldPartialTicks;
		long now = mc.level.getGameTime();
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		// Afterimages: the runner left behind every other tick, fading.
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS), (pose, vc) -> {
			int light = ShaderGlow.light(0.8f);
			for (Runner r : RUNNERS.values()) {
				float ghosts = (float) (SuperSpeedClient.numbers().get(r.feel, SpeedNumbers.GHOSTS) / 100);
				if (ghosts <= 0 || r.trail.size() < 3) continue;
				TextureAtlasSprite s = SuperLandConstruct.sprite(ModRegistry.LIGHT_CONSTRUCT, r.corps);
				float[] tint = PowerLandingFx.bright(PowerLandingFx.tint(r.corps), 0.25f);
				Point[] t = r.trail.toArray(new Point[0]);
				for (int i = GHOST_EVERY; i < t.length; i += GHOST_EVERY) {
					Vec3 at = t[i].pos.lerp(t[i - 1].pos, partial);
					if (at.add(0, 1, 0).distanceToSqr(cam) < 4) continue;
					float fade = 1f - (float) i / t.length;
					float alpha = Math.min(0.5f, 0.2f * ghosts * fade * (float) Math.min(1, r.share * 1.4));
					if (alpha < 0.02f) continue;
					Quaternionf turn = facing(t[i].dir);
					for (float[] part : RUNNER) {
						Vector3f c = turn.transform(new Vector3f(part[0], part[1], part[2]));
						PowerLandingFx.cube(pose, vc, cam, at.add(c.x, c.y, c.z), turn, part[3], part[4], part[5], s, 0f, 0f, 0.5f, tint, alpha, light);
					}
				}
			}
		});
		// The lightning streak: two bolts along the trail (hip and shoulder), jumping every other tick.
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.lightning(), (pose, vc) -> {
			for (Runner r : RUNNERS.values()) {
				float bolt = (float) (SuperSpeedClient.numbers().get(r.feel, SpeedNumbers.LIGHTNING) / 100);
				if (bolt <= 0 || r.share < 0.25 || r.trail.size() < 3) continue;
				float strength = Math.min(1.5f, bolt * (float) Mth.clamp((r.share - 0.25) / 0.5, 0, 1));
				float[] c = colour(r.corps);
				Point[] t = r.trail.toArray(new Point[0]);
				long seed = (now / 2) * 31L + r.hashCode();
				bolt(pose, vc, cam, t, partial, 0.55, seed, c, strength, 0.07f);
				bolt(pose, vc, cam, t, partial, 1.25, seed * 17 + 5, c, strength * 0.8f, 0.05f);
			}
			for (Burst b : BURSTS) {
				float age = (now - b.time + partial) / 12f;
				if (age >= 1) continue;
				float[] c = colour(b.corps);
				RandomSource rr = RandomSource.create(b.time * 7 + (long) (b.at.x * 13));
				for (int i = 0; i < 6; i++) {
					Vec3 out = new Vec3(rr.nextGaussian(), rr.nextGaussian() * 0.5, rr.nextGaussian()).normalize().scale(0.6 + 1.6 * age);
					ribbon(pose, vc, cam, b.at, b.at.add(out), c, (1 - age) * 0.8f, 0.06f);
				}
			}
		});
	}

	/** The corps' colour for a bolt: saturated, a little lifted, never white. */
	private static float[] colour(Corps corps) {
		int rgb = corps.rgb;
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		return new float[] {Math.min(1f, r * 0.85f + 0.08f), Math.min(1f, g * 0.85f + 0.08f), Math.min(1f, b * 0.85f + 0.08f)};
	}

	/** One jagged bolt through the trail at a height: each stretch split in three with sideways kicks. */
	private static void bolt(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Point[] t, float partial, double height, long seed, float[] c, float strength,
			float width) {
		RandomSource r = RandomSource.create(seed);
		Vec3 last = null;
		int n = t.length;
		for (int i = 1; i < n; i++) {
			Vec3 a = t[i].pos.lerp(t[i - 1].pos, partial).add(0, height, 0);
			if (last == null) last = a;
			Vec3 side = new Vec3(-t[i].dir.z, 0, t[i].dir.x);
			for (int k = 1; k <= 3; k++) {
				Vec3 next = i + 1 < n ? t[i + 1].pos.lerp(t[i].pos, partial).add(0, height, 0) : a;
				Vec3 at = a.lerp(next, k / 3.0).add(side.scale((r.nextDouble() - 0.5) * 0.55)).add(0, (r.nextDouble() - 0.5) * 0.4, 0);
				float fade = 1f - (float) i / n;
				ribbon(pose, vc, cam, last, at, c, strength * fade, width * (0.6f + fade));
				// Now and then a short fork.
				if (r.nextFloat() < 0.12f) ribbon(pose, vc, cam, at, at.add(side.scale((r.nextDouble() - 0.5) * 1.2)).add(0, (r.nextDouble() - 0.3) * 0.6, 0), c,
						strength * fade * 0.7f, width * 0.6f);
				last = at;
			}
		}
	}

	/** A flat strip from a to b turned to face the camera: a bright core and a soft wider halo. */
	private static void ribbon(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float[] c, float alpha, float width) {
		if (alpha <= 0.01f) return;
		Vec3 along = b.subtract(a);
		if (along.lengthSqr() < 1e-6) return;
		Vec3 view = a.add(b).scale(0.5).subtract(cam);
		Vec3 side = along.cross(view);
		if (side.lengthSqr() < 1e-8) return;
		side = side.normalize();
		quad(pose, vc, cam, a, b, side.scale(width * 2.6), c, alpha * 0.25f);
		float[] core = {Math.min(1f, c[0] * 0.6f + 0.35f), Math.min(1f, c[1] * 0.6f + 0.35f), Math.min(1f, c[2] * 0.6f + 0.35f)};
		quad(pose, vc, cam, a, b, side.scale(width), core, Math.min(0.9f, alpha));
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 half, float[] c, float alpha) {
		Vec3[] q = {a.subtract(half), a.add(half), b.add(half), b.subtract(half)};
		for (int face = 0; face < 2; face++) {
			for (int k = 0; k < 4; k++) {
				Vec3 v = q[face == 0 ? k : 3 - k];
				vc.addVertex(pose, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).setColor(c[0], c[1], c[2], alpha);
			}
		}
	}

	/** The turn that stands the runner (+z ahead) along dir, upright. */
	private static Quaternionf facing(Vec3 dir) {
		return new Quaternionf().rotationY((float) Math.atan2(dir.x, dir.z));
	}

	/* ---------------- on screen: speed lines, lightning at the edges, the slowed world's tint ---------------- */

	private static float tintNow;
	private static long tintAt = System.nanoTime();

	private static void hud(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		double share = SuperSpeedClient.speed() > 8 ? SuperSpeedClient.share() : 0;
		int period = SuperSpeedClient.period();
		if (share <= 0.05 && period <= 1) {
			tintNow = 0;
			tintAt = System.nanoTime();
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int w = g.guiWidth(), h = g.guiHeight();
		float cx = w / 2f, cy = h / 2f, half = (float) Math.hypot(w, h) / 2f;
		SpeedNumbers.Feel feel = SuperSpeedClient.feel();
		Corps corps = FlightTrail.ringCorps(p);
		float[] c = colour(corps);
		int tintRgb = ((int) (c[0] * 255) << 16) | ((int) (c[1] * 255) << 8) | (int) (c[2] * 255);
		// The slowed world: the whole picture cools and dims a little, more toward the edges; eased in and out.
		float tintGoal = (float) (SuperSpeedClient.num(SpeedNumbers.TINT) / 100) * (period > 1 ? Math.min(1f, (period - 1) / 3f) : 0f);
		long nowNs = System.nanoTime();
		float dt = Math.min(0.1f, (nowNs - tintAt) / 1e9f);
		tintAt = nowNs;
		tintNow += (tintGoal - tintNow) * Math.min(1f, dt * 4f);
		float tint = tintNow;
		if (tint > 0.01f) {
			int cool = 0x1A3A5C;
			g.fill(0, 0, w, h, (Math.round(70 * tint) << 24) | cool);
			int a = Math.round(210 * tint);
			int band = Math.round(h * 0.34f);
			g.fillGradient(0, 0, w, band, (a << 24) | cool, cool);
			g.fillGradient(0, h - band, w, h, cool, (a << 24) | cool);
			int sideBand = Math.round(w * 0.24f);
			g.pose().pushMatrix();
			g.pose().translate(0, h);
			g.pose().rotate(-Mth.HALF_PI);
			g.fillGradient(0, 0, h, sideBand, (a << 24) | cool, cool);
			g.pose().popMatrix();
			g.pose().pushMatrix();
			g.pose().translate(w, 0);
			g.pose().rotate(Mth.HALF_PI);
			g.fillGradient(0, 0, h, sideBand, (a << 24) | cool, cool);
			g.pose().popMatrix();
		}
		// Speed lines: long and thin from the edges toward the middle, more and longer at the top.
		float streaks = (float) (SuperSpeedClient.num(SpeedNumbers.STREAKS) / 100) * Feel.streakScale();
		float s = (float) Mth.clamp((share - 0.2) / 0.7, 0, 1) * streaks;
		if (s > 0.01f) {
			int count = Math.round(40 * Math.min(1.5f, s));
			float time = p.tickCount + partial;
			boolean bolt = feel == SpeedNumbers.Feel.LIGHTNING;
			for (int i = 0; i < count; i++) {
				float seed = i * 7.31f + (float) Math.floor(time * 0.5f + i * 0.37f) * 1.7f;
				float angle = frac(Mth.sin(seed) * 43758.545f) * Mth.TWO_PI;
				float inner = half * (0.62f - 0.18f * Math.min(1f, s)) * (0.9f + 0.2f * frac(Mth.sin(seed * 1.3f) * 1234.5f));
				float len = half * (0.2f + 0.3f * frac(Mth.sin(seed * 2.1f) * 4321.7f)) * (0.6f + 0.6f * Math.min(1f, s));
				int a = Math.round(255 * Math.min(0.45f, 0.18f + 0.25f * s) * (0.5f + 0.5f * frac(Mth.sin(seed * 3.7f) * 999.1f)));
				int rgb = bolt && i % 3 == 0 ? tintRgb : 0xE8F0FF;
				g.pose().pushMatrix();
				g.pose().translate(cx + Mth.cos(angle) * inner, cy + Mth.sin(angle) * inner);
				g.pose().rotate(angle - Mth.HALF_PI);
				g.fillGradient(0, 0, 1, Math.max(2, Math.round(len)), rgb, (a << 24) | rgb);
				g.pose().popMatrix();
			}
		}
		// Lightning licking in at the edges of the view.
		float boltAmt = (float) (SuperSpeedClient.num(SpeedNumbers.LIGHTNING) / 100) * (float) Mth.clamp((share - 0.35) / 0.5, 0, 1);
		if (boltAmt > 0.02f) {
			RandomSource r = RandomSource.create(p.tickCount / 2 * 977L);
			int arcs = 1 + Math.round(4 * Math.min(1f, boltAmt));
			for (int i = 0; i < arcs; i++) {
				float angle = r.nextFloat() * Mth.TWO_PI;
				float x = cx + Mth.cos(angle) * half * 1.02f, y = cy + Mth.sin(angle) * half * 1.02f;
				float steps = 6 + r.nextInt(5);
				int a = Math.round(255 * Math.min(0.85f, 0.4f + 0.4f * boltAmt));
				for (int k = 0; k < steps; k++) {
					float nx = x + (cx - x) * 0.05f + (r.nextFloat() - 0.5f) * 18f, ny = y + (cy - y) * 0.05f + (r.nextFloat() - 0.5f) * 18f;
					line(g, x, y, nx, ny, (a << 24) | tintRgb, 2);
					x = nx;
					y = ny;
				}
			}
		}
	}

	private static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int argb, int thick) {
		float len = (float) Math.hypot(x1 - x0, y1 - y0);
		if (len < 0.5f) return;
		g.pose().pushMatrix();
		g.pose().translate(x0, y0);
		g.pose().rotate((float) Math.atan2(y1 - y0, x1 - x0));
		g.fill(0, -thick / 2, Math.round(len), thick - thick / 2, argb);
		g.pose().popMatrix();
	}

	private static float frac(float v) {
		return v - (float) Math.floor(v);
	}
}
