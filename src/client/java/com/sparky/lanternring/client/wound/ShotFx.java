package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: a gun going off, as everyone near sees it: the round a thin bright streak that flies at its real speed and
 * ends where it stopped, a short light at the muzzle in the dark, smoke curling from the barrel after, the case thrown out to
 * the right, the sound, and for the one who fired the kick.
 */
public final class ShotFx {
	/** A round in the air: it left {@code from} at {@code at} ticks; it ends {@code far} blocks on once the server said where. */
	private static final class Round {
		int id;
		Vec3 from, vel;
		float drop, at;
		double far = Double.MAX_VALUE;
		boolean upgraded;

		Vec3 place(double age) {
			return from.add(vel.scale(age)).add(0, -drop * Math.max(0, age * (age - 1)) / 2, 0);
		}
	}

	/** A barrel that still smokes, and a bolt that has yet to throw its case ({@code caseIn} ticks, 0 thrown). */
	private static final class Barrel {
		int shooter, left, caseIn;
		double smoke = 1;
		GunSpec gun;
	}

	/** One streak to draw: its two ends as the camera sees them. */
	private record Streak(Vec3 a, Vec3 b, boolean upgraded) {
	}

	private static final List<Round> AIR = new ArrayList<>();
	private static final List<Barrel> BARRELS = new ArrayList<>();
	private static final RandomSource R = RandomSource.create();
	private static final Cut.Quads BAR = Cut.box(1, 1, 1, WoundTex.WHITE, 3);
	private static BlockPos lit;
	private static ClientLevel litIn;
	private static int litLeft;

	private ShotFx() {
	}

	/** Rounds in the air now. */
	public static int flying() {
		return AIR.size();
	}

	private static float now(Minecraft mc) {
		return mc.player == null ? 0 : mc.player.tickCount + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
	}

	static void shot(WoundNet.Shot s) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		// 🎯 GUNPLAY: a grenade's pieces fly as rounds (their streaks show) with no gun sound, flash or case of their own.
		boolean piece = s.gun().equals("shrapnel");
		if (!piece) GunSounds.shot(s);
		Round r = new Round();
		r.id = s.id();
		r.from = s.from();
		r.vel = s.vel();
		r.drop = s.drop();
		r.at = now(mc);
		r.upgraded = s.upgraded();
		AIR.add(r);
		while (AIR.size() > 120) AIR.remove(0);
		if (piece) return;
		var held = com.sparky.lanternring.client.gunbench.GunClient.of(mc.level.getEntity(s.shooter()), s.gun());
		if (held == null) return;
		GunSpec gun = held.spec();
		if (s.shooter() == mc.player.getId()) GunKick.shot(gun);
		if (gun.flash > 0.25) light(mc, s.from());
		if (!(mc.level.getEntity(s.shooter()) instanceof LivingEntity)) return;
		BARRELS.removeIf(b -> b.shooter == s.shooter() && b.caseIn == 0);
		Barrel b = new Barrel();
		b.shooter = s.shooter();
		b.gun = gun;
		b.smoke = gun.smoke;
		b.left = 18;
		// A bolt gun throws its case when the bolt is drawn, the others at once.
		b.caseIn = gun.rpm_max < 100 ? 16 : 0;
		BARRELS.add(b);
		// 🔍 VIEWMODEL: a revolver keeps its cases in the cylinder until it is reloaded (cases()).
		if (b.caseIn == 0 && !keepsCases(gun)) brass(mc, b);
	}

	static void stop(WoundNet.Stop s) {
		for (Round r : AIR) if (r.id == s.id()) r.far = s.at().distanceTo(r.from);
	}

	/** Where this one's muzzle is: beside the eye, in front when it aims (as the server has it). */
	private static Vec3 muzzle(LivingEntity e, float ahead, float side, float down) {
		Vec3 look = e.getLookAngle(), right = look.cross(new Vec3(0, 1, 0));
		right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
		boolean aims = e.isUsingItem();
		double hand = e.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		return e.getEyePosition().add(look.scale(ahead)).add(right.scale((aims ? 0.02 : side) * hand)).add(right.cross(look).scale(aims ? -0.06 : -down));
	}

	private static void brass(Minecraft mc, Barrel b) {
		if (!(mc.level.getEntity(b.shooter) instanceof LivingEntity e)) return;
		Vec3 look = e.getLookAngle(), right = look.cross(new Vec3(0, 1, 0));
		if (right.lengthSqr() < 1e-4) return;
		right = right.normalize().scale(e.getMainArm() == HumanoidArm.RIGHT ? 1 : -1);
		boolean rifle = GunModels.rifle(b.gun);
		Vec3 at = muzzle(e, rifle ? 0.5f : 0.62f, 0.26f, 0.13f).add(right.scale(0.05));
		Vec3 v = right.scale(0.15 + R.nextFloat() * 0.07).add(0, 0.15 + R.nextFloat() * 0.06, 0).add(look.scale(-0.02 - R.nextFloat() * 0.04)).add(e.getDeltaMovement());
		Gibs.Piece p = Gibs.chip(at, v, rifle ? 0.062f : 0.04f, 0.018f, 0.018f, WoundTex.BRASS, 0xFFFFFFFF, 260);
		p.brass = true;
		p.bounce = 0.46f;
		p.spin = 0.9f;
		thrown++;
	}

	/* ---------------- 🔍 VIEWMODEL: a revolver's cases on reload, and the look-over's sounds ---------------- */

	/** Cases thrown out when a shot went off, and cases dropped out of a cylinder on a reload (for tests). */
	public static int thrown, dropped;

	/** guns.json {@code "ejects": "reload"}: a revolver, whose cases stay in until it is opened. */
	public static boolean keepsCases(GunSpec gun) {
		return gun != null && "reload".equals(gun.ejects);
	}

	/** What each player near was last seen doing with the gun in hand (its clip and when it began), so each start is heard once. */
	private static final java.util.Map<Integer, Long> SEEN = new java.util.HashMap<>();

	/** Something due a few ticks on: a sound or cases falling, for one player. */
	private static final class Later {
		final int who;
		int in;
		final Runnable run;

		Later(int who, int in, Runnable run) {
			this.who = who;
			this.in = in;
			this.run = run;
		}
	}

	private static final List<Later> LATER = new ArrayList<>();

	/** Each tick: every player near, their gun's clip; a new reload of a revolver drops its spent cases, a new look-over is heard. */
	private static void watch(Minecraft mc) {
		for (Iterator<Later> it = LATER.iterator(); it.hasNext(); ) {
			Later l = it.next();
			if (l.in-- > 0) continue;
			it.remove();
			if (mc.level.getEntity(l.who) instanceof LivingEntity) l.run.run();
		}
		for (var p : mc.level.players()) {
			if (p.distanceToSqr(mc.player) > 48 * 48) continue;
			var stack = p.getMainHandItem();
			GunSpec gun = com.sparky.lanternring.client.gunbench.GunClient.spec(stack);
			if (gun == null) {
				SEEN.remove(p.getId());
				continue;
			}
			com.sparky.lanternring.zombies.GunAnim a = GunModels.anim(stack);
			long key = a.start() * 8 + a.clip();
			Long was = SEEN.put(p.getId(), key);
			if (was == null || was == key) continue;
			int ticks = Math.max(1, a.ticks());
			if (a.clip() == com.sparky.lanternring.zombies.GunAnim.INSPECT) heard(p.getId(), ticks);
			else if ((a.clip() == com.sparky.lanternring.zombies.GunAnim.RELOAD || a.clip() == com.sparky.lanternring.zombies.GunAnim.RELOAD_EMPTY) && keepsCases(gun)) {
				// The cylinder swings out about a quarter of the way in and the spent ones slide out under it.
				int spent = a.clip() == com.sparky.lanternring.zombies.GunAnim.RELOAD_EMPTY ? gun.magazine(false) : Math.max(1, gun.magazine(false) - GunModels.rounds(stack));
				int id = p.getId();
				LATER.add(new Later(id, Math.round(ticks * 0.26f), () -> cases(mc, id, spent)));
			}
		}
		SEEN.keySet().removeIf(id -> mc.level.getEntity(id) == null);
	}

	/** The spent cases of a revolver, slid out of its cylinder: they fall, ring on the floor and lie there. */
	private static void cases(Minecraft mc, int who, int n) {
		if (!(mc.level.getEntity(who) instanceof LivingEntity e)) return;
		Vec3 look = e.getLookAngle(), right = look.cross(new Vec3(0, 1, 0));
		if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
		right = right.normalize().scale(e.getMainArm() == HumanoidArm.RIGHT ? 1 : -1);
		Vec3 at = muzzle(e, 0.42f, 0.16f, 0.24f);
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2 / Math.max(1, n);
			Vec3 spot = at.add(right.scale(Math.cos(a) * 0.012)).add(0, Math.sin(a) * 0.012, 0);
			Vec3 v = new Vec3((R.nextFloat() - 0.5) * 0.03, -0.02 - R.nextFloat() * 0.03, (R.nextFloat() - 0.5) * 0.03).add(look.scale(-0.01)).add(e.getDeltaMovement());
			Gibs.Piece p = Gibs.chip(spot, v, 0.034f, 0.017f, 0.017f, WoundTex.BRASS, 0xFFFFFFFF, 300);
			p.brass = true;
			p.bounce = 0.4f;
			p.spin = 0.5f;
			dropped++;
		}
		mc.level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.CHAIN_HIT, net.minecraft.sounds.SoundSource.PLAYERS, 0.35f, 1.9f, false);
	}

	/** The look-over is heard: a hand on the grip, the weight turned in the hand, a click, the weight back. */
	private static void heard(int who, int ticks) {
		Object[][] when = {{0f, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.5f, 1.2f}, {0.22f, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON.value(), 0.35f, 1.5f},
				{0.47f, net.minecraft.sounds.SoundEvents.LEVER_CLICK, 0.3f, 1.9f}, {0.6f, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.35f, 1.3f},
				{0.86f, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON.value(), 0.35f, 1.15f}};
		for (Object[] w : when) {
			net.minecraft.sounds.SoundEvent sound = (net.minecraft.sounds.SoundEvent) w[1];
			float volume = (float) w[2], pitch = (float) w[3];
			LATER.add(new Later(who, Math.round((float) w[0] * ticks), () -> {
				Minecraft mc = Minecraft.getInstance();
				if (!(mc.level.getEntity(who) instanceof LivingEntity e)) return;
				Vec3 at = e.getEyePosition().add(e.getLookAngle().scale(0.4));
				mc.level.playLocalSound(at.x, at.y, at.z, sound, net.minecraft.sounds.SoundSource.PLAYERS, volume, pitch + (R.nextFloat() - 0.5f) * 0.08f, false);
				inspectSounds++;
			}));
		}
	}

	/** Look-over sounds played (for tests). */
	public static int inspectSounds;

	/* ---------------- the light at the muzzle ---------------- */

	/** A light block in this client's own world for a blink (as LanternLight does it), only where it is dark enough to be seen; held on while a gun keeps firing. */
	private static void light(Minecraft mc, Vec3 at) {
		if (mc.player.distanceToSqr(at) > 24 * 24) return;
		BlockPos p = BlockPos.containing(at);
		if (lit != null && litIn == mc.level && lit.distManhattan(p) <= 2) {
			litLeft = 2;
			return;
		}
		if (mc.level.getBrightness(LightLayer.BLOCK, p) > 8 || mc.level.getMaxLocalRawBrightness(p) > 9 || !mc.level.getBlockState(p).isAir()) return;
		dark();
		mc.level.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11), 3);
		lit = p;
		litIn = mc.level;
		litLeft = 2;
	}

	private static void dark() {
		if (lit != null && litIn != null && litIn == Minecraft.getInstance().level && litIn.getBlockState(lit).is(Blocks.LIGHT)) litIn.setBlock(lit, Blocks.AIR.defaultBlockState(), 3);
		lit = null;
		litIn = null;
	}

	static void clear() {
		AIR.clear();
		BARRELS.clear();
		SEEN.clear();
		LATER.clear();
		lit = null;
		litIn = null;
	}

	static void tick(Minecraft mc) {
		if (lit != null && --litLeft <= 0) dark();
		if (mc.level != null && mc.player != null) watch(mc);
		float t = now(mc);
		AIR.removeIf(r -> t - r.at > 70 || t < r.at - 1 || r.far < Double.MAX_VALUE && (t - r.at) * r.vel.length() > r.far + tail(r) + 2);
		for (Iterator<Barrel> it = BARRELS.iterator(); it.hasNext(); ) {
			Barrel b = it.next();
			if (--b.left < 0 || !(mc.level.getEntity(b.shooter) instanceof LivingEntity e)) {
				it.remove();
				continue;
			}
			if (b.caseIn > 0 && --b.caseIn == 0 && !keepsCases(b.gun)) brass(mc, b);
			Vec3 at = muzzle(e, GunModels.rifle(b.gun) ? 1.25f : 1.0f, 0.22f, 0.12f);
			if (b.left >= 16) {
				// The puff the shot pushes out.
				Vec3 d = e.getLookAngle();
				for (int i = 0; i < Math.round(2 * b.smoke); i++) puff(mc, at.add(d.scale(0.25)), new Vec3(d.x * 0.09 + (R.nextFloat() - 0.5) * 0.03, d.y * 0.09 + 0.01, d.z * 0.09 + (R.nextFloat() - 0.5) * 0.03), 0.4f);
			} else if (b.left % 3 == 0 && b.smoke > 0.1) {
				// What curls up from it after: round and round as it climbs.
				double a = b.left * 0.9;
				puff(mc, at, new Vec3(Math.cos(a) * 0.01, 0.022, Math.sin(a) * 0.01), (float) (0.22 * Math.sqrt(b.smoke)));
			}
		}
	}

	/** One small pale wisp. */
	static void puff(Minecraft mc, Vec3 at, Vec3 vel, float size) {
		Particle p = mc.particleEngine.createParticle(ParticleTypes.WHITE_SMOKE, at.x, at.y, at.z, vel.x, vel.y, vel.z);
		if (p != null) p.scale(size);
	}

	/* ---------------- the streak ---------------- */

	private static double tail(Round r) {
		return Math.min(4.5, r.vel.length() * 0.3);
	}

	static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (AIR.isEmpty() || mc.player == null) return;
		float t = now(mc);
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		List<Streak> lines = new ArrayList<>();
		for (Round r : AIR) {
			double speed = r.vel.length(), head = (t - r.at) * speed + 0.4, back = Math.max(0, head - tail(r));
			if (back >= r.far) continue;
			head = Math.min(head, r.far);
			if (head - back > 0.05) lines.add(new Streak(r.place(back / speed).subtract(cam), r.place(head / speed).subtract(cam), r.upgraded));
		}
		if (lines.isEmpty()) return;
		IrisIds.cleared(() -> ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(WoundTex.ID), (pose, vc) -> {
			for (Streak l : lines) streak(pose, vc, l);
		}));
	}

	/** A long thin box, hot in the front half, dimmer behind. */
	private static void streak(PoseStack.Pose pose, VertexConsumer vc, Streak l) {
		Vec3 d = l.b.subtract(l.a);
		Quaternionf way = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), d.normalize().toVector3f());
		for (int front = 0; front < 2; front++) {
			Vec3 mid = l.a.add(d.scale(front == 0 ? 0.25 : 0.75));
			float thick = front == 0 ? 0.008f : 0.016f;
			Matrix4f m = new Matrix4f().translation((float) mid.x, (float) mid.y, (float) mid.z).rotate(way).scale(thick, thick, (float) d.length() / 2);
			int tint = l.upgraded ? front == 0 ? 0xFF5A2A88 : 0xFFC888FF : front == 0 ? 0xFF8A6224 : 0xFFFFE2A0;
			BAR.draw(m, pose, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, tint);
		}
	}
}
