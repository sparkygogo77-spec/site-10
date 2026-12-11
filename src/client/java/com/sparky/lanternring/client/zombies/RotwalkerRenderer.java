package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.BbRig;
import com.sparky.lanternring.zombies.Rotwalker;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * 🧟 ZOMBIEMOD: draws the Rotwalker, the rigged Blockbench cubes of {@code bbmodel/rotwalker.bbmodel} with its pixel
 * texture, posed by {@link RotwalkerModel} for its tier, its state and its last move.
 */
public class RotwalkerRenderer extends MobRenderer<Rotwalker, RotwalkerRenderer.State, RotwalkerModel> {
	private static final Identifier TEXTURE = LanternRing.id("textures/entity/bb/rotwalker.png");
	private static BbRig.Layers layers;

	public static class State extends LivingEntityRenderState {
		public int tier = 2, state, variant;
		/** 0 still under the ground, 1 fully out. */
		public float risen = 1;
		/** Ticks since its last swipe or torn board (big when long ago). */
		public float sinceAction = 99;
		public int idSeed;
	}

	private static BbRig.Layers layers() {
		if (layers == null) layers = BbRig.load("rotwalker");
		return layers;
	}

	public RotwalkerRenderer(EntityRendererProvider.Context context) {
		super(context, new RotwalkerModel(layers().solid().bakeRoot()), 0.45f);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Rotwalker z, State s, float partialTicks) {
		super.extractRenderState(z, s, partialTicks);
		s.tier = z.tierIndex();
		s.state = z.state();
		s.variant = z.variant();
		s.idSeed = z.getId();
		float age = z.tickCount + partialTicks;
		s.risen = s.state == Rotwalker.RISE ? Math.min(1f, age / 20f) : 1f;
		// Each new swipe or torn board restarts its move once.
		if (z.action() != z.seenAction) {
			z.seenAction = z.action();
			z.actionAt = z.tickCount;
		}
		s.sinceAction = z.actionAt < 0 ? 99 : age - z.actionAt;
	}
}
