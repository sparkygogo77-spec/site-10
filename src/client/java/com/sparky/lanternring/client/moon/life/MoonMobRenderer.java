package com.sparky.lanternring.client.moon.life;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.BbRig;
import com.sparky.lanternring.moon.life.BorerSegment;
import com.sparky.lanternring.moon.life.Mood;
import com.sparky.lanternring.moon.life.TubeBorer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.LivingEntityEmissiveLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;

/** Draws every moon creature: its cubes, then the ones that glow once more at full light. */
public final class MoonMobRenderer<T extends Mob> extends MobRenderer<T, MoonMobRenderer.State, MoonMobModels.Rig> {
	/** What a creature's model needs to know this frame. */
	public static final class State extends LivingEntityRenderState {
		/** Weight of each of its states, and ticks in the one playing. */
		public final float[] w = new float[8];
		public float since;
		/** The creature's own two numbers (in the air and rising; roused and rising; moving and its place in the body). */
		public float a, b;
		public int bits;
		/** 0 to 1: just hit; dying. */
		public float hurt, dead, light = 1, pitch;

		public void mood(Mood m, float partial) {
			float sum = 0;
			for (int i = 0; i < m.now.length; i++) sum += w[i] = m.get(i, partial);
			for (int i = 0; i < m.now.length; i++) w[i] /= Math.max(0.001f, sum);
			since = m.since + partial;
		}
	}

	/** Copies what is special about one kind of creature into the state. */
	public interface Reader<T> {
		void read(T mob, State s, float partial);
	}

	private static final Map<String, BbRig.Layers> RIGS = new HashMap<>();
	private final Identifier texture;
	private final Reader<T> reader;
	private final float size, baby;
	private final boolean flips;

	public MoonMobRenderer(EntityRendererProvider.Context context, String name, float shadow, float size, float baby, boolean flips,
			Function<ModelPart, MoonMobModels.Rig> model, Reader<T> reader) {
		super(context, model.apply(rig(name).solid().bakeRoot()), shadow);
		texture = texture(name);
		this.reader = reader;
		this.size = size;
		this.baby = baby;
		this.flips = flips;
		addLayer(new LivingEntityEmissiveLayer<>((RenderLayerParent<State, MoonMobModels.Rig>) this, s -> texture, (s, age) -> s.light, model.apply(rig(name).glow().bakeRoot()), RenderTypes::eyes, false));
	}

	static BbRig.Layers rig(String name) {
		return RIGS.computeIfAbsent(name, n -> BbRig.loadWhole(n));
	}

	static Identifier texture(String name) {
		return LanternRing.id("textures/entity/bb/" + name + ".png");
	}

	@Override
	public Identifier getTextureLocation(State s) {
		return texture;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(T mob, State s, float partial) {
		super.extractRenderState(mob, s, partial);
		s.hurt = mob.hurtTime > 0 ? Math.max(0, (mob.hurtTime - partial) / 10f) : 0;
		s.dead = mob.deathTime > 0 ? Math.min(1, (mob.deathTime + partial) / (flips ? 14f : 34f)) : 0;
		s.light = 1 - s.dead;
		reader.read(mob, s, partial);
	}

	@Override
	protected float getFlipDegrees() {
		return flips ? 90 : 0;
	}

	@Override
	protected void scale(State s, PoseStack pose) {
		float k = size * (s.isBaby ? baby : 1);
		pose.scale(k, k, k);
	}

	@Override
	protected void setupRotations(State s, PoseStack pose, float bodyRot, float scale) {
		super.setupRotations(s, pose, bodyRot, scale);
		if (s.pitch != 0) {
			pose.translate(0, 1.5f, 0);
			pose.rotateDegrees(Axis.XP, -s.pitch);
			pose.translate(0, -1.5f, 0);
		}
	}

	/** One ring of the borer: not a living thing of its own, but drawn with its head's moods. */
	public static final class Segment extends EntityRenderer<BorerSegment, State> {
		private final MoonMobModels.BorerRing ring, ringGlow, tail, tailGlow;

		public Segment(EntityRendererProvider.Context context) {
			super(context);
			ring = new MoonMobModels.BorerRing(rig("borer_segment").solid().bakeRoot());
			ringGlow = new MoonMobModels.BorerRing(rig("borer_segment").glow().bakeRoot());
			tail = new MoonMobModels.BorerRing(rig("borer_tail").solid().bakeRoot());
			tailGlow = new MoonMobModels.BorerRing(rig("borer_tail").glow().bakeRoot());
			shadowRadius = 1.5f;
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void extractRenderState(BorerSegment e, State s, float partial) {
			super.extractRenderState(e, s, partial);
			TubeBorer head = e.head();
			s.b = e.place() + 1;
			s.bits = e.last() ? 1 : 0;
			s.bodyRot = Mth.rotLerp(partial, e.yRotO, e.getYRot());
			s.pitch = Mth.lerp(partial, e.xRotO, e.getXRot());
			s.scale = e.thick() * TubeBorer.SCALE;
			double dx = e.getX() - e.xo, dz = e.getZ() - e.zo;
			s.a += ((float) Math.min(1, Math.sqrt(dx * dx + dz * dz) * 4) - s.a) * 0.2f;
			if (head == null) return;
			s.mood(head.mood, partial);
			s.hurt = head.hurtTime > 0 ? (head.hurtTime - partial) / 10f : 0;
			s.hasRedOverlay = head.hurtTime > 0 || head.deathTime > 0;
			s.dead = head.deathTime > 0 ? Math.min(1, (head.deathTime + partial) / 34f) : 0;
			s.light = 1 - s.dead;
		}

		@Override
		public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
			pose.pushPose();
			pose.rotateDegrees(Axis.YP, 180 - s.bodyRot);
			pose.translate(0, 1.5f, 0);
			pose.rotateDegrees(Axis.XP, -s.pitch);
			pose.translate(0, -1.5f, 0);
			pose.scale(-s.scale, -s.scale, s.scale);
			pose.translate(0, -1.501f, 0);
			boolean last = s.bits == 1;
			Identifier skin = texture(last ? "borer_tail" : "borer_segment");
			int overlay = OverlayTexture.pack(0, s.hasRedOverlay ? 3 : 10);
			out.submitModel(last ? tail : ring, s, pose, RenderTypes.entityCutout(skin), s.lightCoords, overlay, s.outlineColor);
			if (s.light > 0.05f) out.submitModel(last ? tailGlow : ringGlow, s, pose, RenderTypes.eyes(skin), 0xF000F0, overlay, s.outlineColor);
			pose.popPose();
			super.submit(s, pose, out, camera);
		}
	}
}
