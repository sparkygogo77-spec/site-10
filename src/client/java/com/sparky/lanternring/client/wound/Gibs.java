package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HeadGrid;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.RotwalkerMoves;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: everything that flies off: the very blocks of a head a round took (with the body's own picture outside and raw
 * inside), limbs, splinters, chips, sparks and brass. A piece flies along the round's line, turns over, bounces, comes to lie
 * flat, stays a while and shrinks away. At most {@link #MAX} at once; the oldest goes first.
 */
public final class Gibs {
	public static final int MAX = 160;
	private static final float GRAVITY = 0.04f;

	/** Draws a part of a piece in its own space, moved by {@code at}. */
	interface Draw {
		void draw(Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light);
	}

	static final class Piece {
		/** Drawn with {@code picture}, and with the wounds' own one; either may be null. */
		Identifier picture;
		Draw skin, raw;
		/** Its own space to blocks: its middle, its size (and the game's models' upside down). */
		final Matrix4f local = new Matrix4f();
		final Vector3f half = new Vector3f(0.03f);
		Vec3 at, was, vel;
		final Quaternionf turn = new Quaternionf(), turnWas = new Quaternionf();
		final Vector3f axis = new Vector3f(1, 0, 0);
		float spin, bounce = 0.36f, fall = GRAVITY;
		int age, life = 600, light = 0xF000F0;
		boolean bright, lies, brass, rang;
		/** Already laid flat: the turn it ends in. */
		Quaternionf flat;
	}

	private static final List<Piece> LIVE = new ArrayList<>();
	private static final RandomSource R = RandomSource.create();

	private Gibs() {
	}

	/** Pieces there are now. */
	public static int count() {
		return LIVE.size();
	}

	static void clear() {
		LIVE.clear();
	}

	static Piece add(Piece p) {
		p.was = p.at;
		p.turnWas.set(p.turn);
		Minecraft mc = Minecraft.getInstance();
		if (!p.bright && mc.level != null) p.light = light(mc.level, p.at);
		LIVE.add(p);
		while (LIVE.size() > MAX) LIVE.remove(0);
		return p;
	}

	static int light(ClientLevel level, Vec3 at) {
		BlockPos b = BlockPos.containing(at);
		return level.getBrightness(LightLayer.BLOCK, b) << 4 | level.getBrightness(LightLayer.SKY, b) << 20;
	}

	private static float r(float lo, float hi) {
		return lo + R.nextFloat() * (hi - lo);
	}

	/** A little box of one tile, tinted: a splinter, a chip, a spark, a case. */
	static Piece chip(Vec3 at, Vec3 vel, float x, float y, float z, int tile, int tint, int life) {
		Piece p = new Piece();
		Cut.Quads q = Cut.box(x, y, z, tile, R.nextInt(256));
		p.raw = (m, pose, vc, light) -> q.draw(m, pose, vc, light, OverlayTexture.NO_OVERLAY, tint);
		p.half.set(x / 2, y / 2, z / 2);
		p.at = at;
		p.vel = vel;
		p.turn.rotationXYZ(r(0, 6), r(0, 6), r(0, 6));
		p.axis.set(r(-1, 1), r(-1, 1), r(-1, 1) + 0.01f).normalize();
		p.spin = r(0.3f, 1.1f);
		p.life = life;
		return add(p);
	}

	/* ---------------- what a hit body throws ---------------- */

	/** The body's picture, and the shape of one of its limbs. */
	private record Source(Identifier picture, WoundDraw.Shape shape, BodyMap.Vol vol, boolean flip) {
	}

	private static Source source(LivingEntity e, int limb) {
		for (BodyMap.Vol v : BodyMap.volumes(e)) {
			if (v.limb() != limb) continue;
			if (e instanceof Rotwalker z) {
				TexModel m = TexModel.get(RotwalkerMoves.LOOKS[Math.floorMod(z.look(), RotwalkerMoves.LOOKS.length)]);
				return new Source(m.texture, RigWounds.shape(m.rig, v.node()), v, false);
			}
			WoundedModel.Look l = WoundedModel.look(e, limb);
			return l == null ? null : new Source(l.picture(), l.shape(), v, true);
		}
		return null;
	}

	/** The jaw that just came off a Rotwalker is no longer among its boxes: it hangs under the head. */
	private static Source jaw(Rotwalker z) {
		TexModel m = TexModel.get(RotwalkerMoves.LOOKS[Math.floorMod(z.look(), RotwalkerMoves.LOOKS.length)]);
		Rig rig = m.rig;
		Matrix4f[] world = rig.frames();
		rig.pose(z.moves().play(z, 1), z.moves().mod(z, 1), world);
		for (int i = 0; i < rig.n; i++) if (RigWounds.limb(rig, i) == BodyMap.JAW && rig.box(i) != null) {
			Matrix4f to = BodyMap.stance(z, true).scale(z.getScale()).mul(world[i]);
			return new Source(m.texture, RigWounds.shape(rig, i), new BodyMap.Vol(BodyMap.JAW, i, rig.box(i), to, new Matrix4f(to).invert()), false);
		}
		return null;
	}

	/** Puts a piece where it was on the body: {@code lo}..{@code hi} is its box in the part's own space. */
	private static Piece off(LivingEntity e, Source s, Vector3f lo, Vector3f hi) {
		Piece p = new Piece();
		Vector3f mid = new Vector3f(lo).add(hi).mul(0.5f), size = s.vol.to().getScale(new Vector3f());
		p.half.set(hi).sub(lo).mul(0.5f * size.x);
		p.local.scale(size.x);
		Vector3f at = new Vector3f(mid);
		if (s.flip) {
			p.local.scale(-1, -1, 1);
			at.mul(-1, -1, 1);
			// A four-legged head is placed by its middle, people by their neck and shoulders.
			if (BodyMap.shape(e) != BodyMap.Shape.PERSON) {
				float[] a = s.vol.box(), b = s.shape.skin.box();
				at.add((a[0] + a[3]) / 2 + (b[0] + b[3]) / 2, (a[1] + a[4]) / 2 + (b[1] + b[4]) / 2, (a[2] + a[5]) / 2 - (b[2] + b[5]) / 2);
			}
		}
		p.local.translate(-mid.x, -mid.y, -mid.z);
		s.vol.to().transformPosition(at);
		p.at = e.position().add(at.x, at.y, at.z);
		s.vol.to().getNormalizedRotation(p.turn);
		p.picture = s.picture;
		return p;
	}

	private static void send(Piece p, LivingEntity e, Vec3 dir, float power, float share) {
		float k = r(0.2f, 0.36f) * Math.min(1.9f, power) * share;
		p.vel = dir.scale(k).add(r(-0.07f, 0.07f), r(0.1f, 0.22f), r(-0.07f, 0.07f)).add(e.getDeltaMovement().scale(0.5));
		p.axis.set((float) dir.z, r(-0.4f, 0.4f), (float) -dir.x);
		if (p.axis.lengthSquared() < 1e-3f) p.axis.set(1, 0, 0);
		p.axis.normalize();
		p.spin = r(0.25f, 0.6f);
	}

	static void hit(WoundNet.BodyHit h, LivingEntity e) {
		long gone = h.headNow() & ~h.headWas();
		if (gone != 0) head(h, e, gone);
		int off = h.cameOff();
		if (e instanceof Rotwalker z && (off & 1 << BodyPart.JAW.ordinal()) != 0) {
			Source s = jaw(z);
			if (s != null && s.shape != null) {
				float[] b = s.shape.skin.box();
				Piece p = off(e, s, new Vector3f(b[0], b[1], b[2]), new Vector3f(b[3], b[4], b[5]));
				Cut.Quads q = Cut.whole(s.shape.skin);
				p.skin = (m, pose, vc, light) -> q.draw(m, pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
				send(p, e, h.dir(), h.power(), 0.9f);
				add(p);
			}
		}
		limb(h, e, off, BodyMap.ARM_L, BodyPart.LOWER_ARM_LEFT, BodyPart.HAND_LEFT);
		limb(h, e, off, BodyMap.ARM_R, BodyPart.LOWER_ARM_RIGHT, BodyPart.HAND_RIGHT);
		limb(h, e, off, BodyMap.LEG_L, BodyPart.LOWER_LEG_LEFT, BodyPart.FOOT_LEFT);
		limb(h, e, off, BodyMap.LEG_R, BodyPart.LOWER_LEG_RIGHT, BodyPart.FOOT_RIGHT);
		// Crumbs of what it is made of, the way the round went on.
		boolean bleeds = (h.flags() & WoundNet.BLEEDS) != 0;
		crumbs(h, e, gone, bleeds);
	}

	/** 🩹 WOUNDSALL: what flies off is what it is made of: meat, shell, bone, light, jelly; a bird loses feathers. */
	static void crumbs(WoundNet.BodyHit h, net.minecraft.world.entity.Entity e, long gone, boolean bleeds) {
		com.sparky.lanternring.wound.Creatures.Creature made = com.sparky.lanternring.wound.Creatures.of(e);
		BodyPart part = BodyPart.ALL[Math.floorMod(h.part(), BodyPart.ALL.length)];
		int tile = WoundTex.chip(made, bleeds), ink = tile == WoundTex.PALE_FRESH ? made.stuff() == com.sparky.lanternring.wound.Creatures.Stuff.SLIME ? e instanceof net.minecraft.world.entity.animal.golem.SnowGolem ? 0xFFFFFFFF : e.getType() == net.minecraft.world.entity.EntityTypes.MAGMA_CUBE ? 0xFFE0702A : 0xFF7BC05E : WoundTex.bright(made.blood()) : 0xFFFFFFFF;
		boolean feathers = e instanceof net.minecraft.world.entity.animal.chicken.Chicken || e instanceof net.minecraft.world.entity.animal.parrot.Parrot;
		if (feathers) for (int i = 0; i < 7; i++) {
			Piece p = chip(h.at(), h.dir().scale(r(0.02f, 0.12f)).add(r(-0.08f, 0.08f), r(0.05f, 0.16f), r(-0.08f, 0.08f)), 0.02f, 0.12f, 0.05f, WoundTex.WHITE, e instanceof net.minecraft.world.entity.animal.parrot.Parrot ? i % 3 == 0 ? 0xFF2F6FD0 : 0xFFD0342C : 0xFFF2F0EA, 120);
			p.spin = r(0.1f, 0.3f);
		}
		if ((h.flags() & WoundNet.STOPPED) != 0 && gone == 0) {
			// The round itself, flat, falls back off the hide.
			chip(h.at(), h.dir().scale(-0.07).add(r(-0.05f, 0.05f), 0.08, r(-0.05f, 0.05f)), 0.035f, 0.035f, 0.015f, WoundTex.BRASS, 0xFFFFFFFF, 90);
			return;
		}
		if (h.matter() != 0) {
			matter(h, e, gone, bleeds, made);
			return;
		}
		int n = gone != 0 ? 9 : part.wing() || part == BodyPart.HORN || part == BodyPart.SHELL ? 6 : 3;
		for (int i = 0; i < n; i++) {
			boolean bone = gone != 0 && i % 3 == 0;
			float a = r(0.02f, 0.045f);
			Vec3 v = h.dir().scale(r(0.08f, 0.4f)).add(r(-0.1f, 0.1f), r(0.02f, 0.2f), r(-0.1f, 0.1f));
			chip(h.at(), v, a, a, a * r(0.6f, 1.4f), bone ? WoundTex.BONE : tile, bone ? 0xFFFFFFFF : ink, 60 + R.nextInt(80));
		}
	}

	/**
	 * 🧲 MODMERGE: the little blocks of what was inside, as the server counted them: brain in soft lumps, skull and ribs in flakes,
	 * teeth small. Never smaller than a pixel of the body, so they read as blocks; bigger from a bigger round and a bigger body.
	 * When many lie about already, a hit throws half.
	 */
	private static void matter(WoundNet.BodyHit h, net.minecraft.world.entity.Entity e, long gone, boolean wet, com.sparky.lanternring.wound.Creatures.Creature made) {
		float big = (0.85f + 0.15f * h.power()) * Mth.clamp(Mth.sqrt(e.getBbHeight() / 1.95f), 0.75f, 2f);
		boolean crowded = LIVE.size() > MAX * 5 / 8, red = WoundTex.red(made);
		int i = 0;
		for (com.sparky.lanternring.wound.Matter m : com.sparky.lanternring.wound.Matter.ALL) for (int c = m.count(h.matter()); c > 0; c--) {
			if (crowded && i++ % 2 == 1) continue;
			float a = switch (m) {
				case TEETH -> 0.075f;
				case BONE -> r(0.095f, 0.135f);
				case EYE -> 0.1f;
				case BRAIN -> r(0.11f, 0.165f);
				default -> r(0.095f, 0.145f);
			} * big;
			boolean flake = m == com.sparky.lanternring.wound.Matter.BONE, meat = m == com.sparky.lanternring.wound.Matter.MEAT;
			int tile = wet && meat && !red ? WoundTex.PALE_FRESH : WoundTex.matter(m, wet);
			int ink = wet ? meat && !red ? WoundTex.bright(made.blood()) : 0xFFFFFFFF : m.ordinal() >= com.sparky.lanternring.wound.Matter.LUNG.ordinal() ? 0xFFC8C0AC : 0xFFFFFFFF;
			// Out of the far side, in a cone round the way the round went.
			Vec3 at = h.at().add(h.dir().scale((gone != 0 ? 0.3 : 0.22) * Math.min(2, e.getBbWidth() / 0.6))).add(r(-0.11f, 0.11f), r(-0.09f, 0.11f), r(-0.11f, 0.11f));
			Vec3 v = h.dir().scale(r(0.06f, 0.27f) * Math.min(1.8f, 0.4f + 0.6f * h.power())).add(r(-0.09f, 0.09f), r(0.04f, 0.2f), r(-0.09f, 0.09f));
			Piece p = chip(at, v, a, flake ? a * 0.6f : a * r(0.8f, 1f), a, tile, ink, 260 + R.nextInt(240));
			// Soft things do not bounce.
			p.bounce = flake || m == com.sparky.lanternring.wound.Matter.TEETH ? 0.4f : 0.08f;
		}
	}

	/** The blocks that just went, in a few lumps that hold together. */
	private static void head(WoundNet.BodyHit h, LivingEntity e, long gone) {
		Source s = source(e, BodyMap.HEAD);
		if (s == null || s.shape == null) return;
		Cut.Head cut = s.shape.head();
		long left = gone;
		for (int lump = 0; lump < 7 && left != 0; lump++) {
			int want = 2 + R.nextInt(6);
			long mask = seed(left);
			for (int got = 1; got < want; got++) {
				long grown = grow(mask) & left & ~mask;
				if (grown == 0) break;
				mask |= seed(grown);
			}
			left &= ~mask;
			if (lump == 6) mask |= left;
			Vector3f lo = new Vector3f(9), hi = new Vector3f(-9);
			for (int i = 0; i < 64; i++) if ((mask >>> i & 1) != 0) {
				float w = (cut.box[3] - cut.box[0]) / 8, t = (cut.box[4] - cut.box[1]) / 8, d = (cut.box[5] - cut.box[2]) / 8;
				Vector3f c = cut.middle[i];
				lo.min(new Vector3f(c.x - w, c.y - t, c.z - d));
				hi.max(new Vector3f(c.x + w, c.y + t, c.z + d));
			}
			long show = mask;
			Piece p = off(e, s, lo, hi);
			p.skin = (m, pose, vc, light) -> cut.skin(show, m, pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
			p.raw = (m, pose, vc, light) -> cut.raw(show, m, pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
			send(p, e, h.dir(), h.power(), r(0.7f, 1.25f));
			// Out from the middle of the head too, so the lumps part.
			Vec3 out = p.at.subtract(h.at().add(h.dir().scale(0.25)));
			p.vel = p.vel.add(out.scale(0.25));
			add(p);
		}
	}

	private static long seed(long of) {
		int n = R.nextInt(Long.bitCount(of));
		for (int i = 0; i < n; i++) of &= of - 1;
		return Long.lowestOneBit(of);
	}

	private static long grow(long m) {
		long out = m;
		for (int z = 0; z < 4; z++) for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
			if ((m & HeadGrid.bit(x, y, z)) == 0) continue;
			if (x > 0) out |= HeadGrid.bit(x - 1, y, z);
			if (x < 3) out |= HeadGrid.bit(x + 1, y, z);
			if (y > 0) out |= HeadGrid.bit(x, y - 1, z);
			if (y < 3) out |= HeadGrid.bit(x, y + 1, z);
			if (z > 0) out |= HeadGrid.bit(x, y, z - 1);
			if (z < 3) out |= HeadGrid.bit(x, y, z + 1);
		}
		return out;
	}

	private static void limb(WoundNet.BodyHit h, LivingEntity e, int off, int limb, BodyPart lower, BodyPart end) {
		boolean low = (off & 1 << lower.ordinal()) != 0, tip = (off & 1 << end.ordinal()) != 0;
		if (!low && !tip) return;
		Source s = source(e, limb);
		if (s == null || s.shape == null) return;
		float from = low ? BodyMap.ELBOW : BodyMap.WRIST, to = low && !tip ? BodyMap.WRIST : 1;
		float[] b = s.shape.skin.box();
		boolean flip = s.shape.skin.flip();
		float top = flip ? b[1] : b[4], bottom = flip ? b[4] : b[1], y0 = top + (bottom - top) * from, y1 = top + (bottom - top) * to;
		Piece p = off(e, s, new Vector3f(b[0], Math.min(y0, y1), b[2]), new Vector3f(b[3], Math.max(y0, y1), b[5]));
		Cut.Quads q = Cut.piece(s.shape.skin, from, to), raw = s.shape.limb(from).stump();
		p.skin = (m, pose, vc, light) -> q.draw(m, pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
		p.raw = (m, pose, vc, light) -> raw.draw(m, pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
		send(p, e, h.dir(), h.power(), 0.7f);
		add(p);
	}

	/* ---------------- flying and lying ---------------- */

	static void tick(ClientLevel level) {
		for (java.util.Iterator<Piece> it = LIVE.iterator(); it.hasNext(); ) {
			Piece p = it.next();
			if (++p.age > p.life) {
				it.remove();
				continue;
			}
			p.was = p.at;
			p.turnWas.set(p.turn);
			if (p.lies) {
				if (p.flat != null) p.turn.slerp(p.flat, 0.45f);
				// What it lay on is gone: it falls on.
				if (p.age % 16 == 0 && level.clip(new ClipContext(p.at, p.at.add(0, -0.4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS) {
					p.lies = false;
					p.flat = null;
					p.vel = Vec3.ZERO;
				}
				continue;
			}
			fly(level, p);
			if (!p.bright) p.light = light(level, p.at);
		}
	}

	private static void fly(ClientLevel level, Piece p) {
		p.vel = new Vec3(p.vel.x * 0.985, p.vel.y - p.fall, p.vel.z * 0.985);
		p.turn.premul(new Quaternionf().rotationAxis(p.spin, p.axis));
		float low = Math.min(p.half.x, Math.min(p.half.y, p.half.z));
		Vec3 to = p.at.add(p.vel), ahead = to.add(p.vel.normalize().scale(low));
		BlockHitResult b = level.clip(new ClipContext(p.at, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (b.getType() == HitResult.Type.MISS) {
			p.at = to;
			return;
		}
		Direction f = b.getDirection();
		p.at = b.getLocation().add(f.getStepX() * low, f.getStepY() * low + (f == Direction.UP ? 0.001 : 0), f.getStepZ() * low);
		double in = p.vel.x * f.getStepX() + p.vel.y * f.getStepY() + p.vel.z * f.getStepZ();
		Vec3 n = new Vec3(f.getStepX(), f.getStepY(), f.getStepZ());
		p.vel = p.vel.subtract(n.scale(in)).scale(0.62).add(n.scale(-in * p.bounce));
		p.spin *= 0.6f;
		if (p.brass && !p.rang) {
			p.rang = true;
			GunSounds.caseLands(p.at);
		}
		if (f == Direction.UP && p.vel.length() < 0.085) lie(p);
	}

	/** Onto its nearest flat side. */
	private static void lie(Piece p) {
		p.lies = true;
		p.vel = Vec3.ZERO;
		Vector3f best = null;
		int k = 1;
		for (int i = 0; i < 3; i++) {
			Vector3f a = p.turn.transform(new Vector3f(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0));
			// Long things fall over: an end that is taller than wide does not stand.
			float lean = Math.abs(a.y) / (0.02f + p.half.get(i));
			if (best == null || lean > Math.abs(best.y) / (0.02f + p.half.get(k))) {
				best = a;
				k = i;
			}
		}
		Vector3f up = new Vector3f(0, best.y < 0 ? -1 : 1, 0);
		p.flat = new Quaternionf().rotationTo(best, up).mul(p.turn);
		p.at = new Vec3(p.at.x, p.at.y - Math.min(p.half.x, Math.min(p.half.y, p.half.z)) + p.half.get(k), p.at.z);
	}

	static void render(LevelRenderContext ctx) {
		if (LIVE.isEmpty()) return;
		float part = ctx.levelState().worldPartialTicks;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		Map<Identifier, List<Runnable2>> by = new HashMap<>();
		for (Piece p : LIVE) {
			float left = p.life - p.age - part, size = Mth.clamp(left / 14, 0, 1);
			if (size <= 0) continue;
			Vec3 at = p.was.lerp(p.at, part).subtract(cam);
			if (at.lengthSqr() > 96 * 96) continue;
			Matrix4f m = new Matrix4f().translation((float) at.x, (float) at.y, (float) at.z).rotate(new Quaternionf(p.turnWas).slerp(p.turn, part)).scale(size).mul(p.local);
			int light = p.light;
			if (p.skin != null) by.computeIfAbsent(p.picture, k -> new ArrayList<>()).add((pose, vc) -> p.skin.draw(m, pose, vc, light));
			if (p.raw != null) by.computeIfAbsent(WoundTex.ID, k -> new ArrayList<>()).add((pose, vc) -> p.raw.draw(m, pose, vc, light));
		}
		IrisIds.cleared(() -> by.forEach((picture, list) -> ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(picture), (pose, vc) -> {
			for (Runnable2 r : list) r.draw(pose, vc);
		})));
	}

	private interface Runnable2 {
		void draw(PoseStack.Pose pose, VertexConsumer vc);
	}
}
