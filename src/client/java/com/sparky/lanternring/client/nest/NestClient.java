package com.sparky.lanternring.client.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.BbRig;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.client.moon.life.MoonMobRenderer;
import com.sparky.lanternring.nest.BroodQueen;
import com.sparky.lanternring.nest.Nest;
import com.sparky.lanternring.nest.NestSpit;
import com.sparky.lanternring.nest.Venom;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/** 🕷 The nest on screen: the Queen, sacs, cocoons, web wraps and spit, and what her moves do to each player's view. */
public final class NestClient {
	private static final WeakHashMap<BroodQueen, Integer> SEEN = new WeakHashMap<>();

	private NestClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Nest.QUEEN, c -> new MoonMobRenderer<>(c, "brood_queen", 1.6f, 1, 1, true, NestModels.Queen::new, (q, s, p) -> {
			s.mood(q.mood, p);
			s.bits = q.kind();
			s.a = q.thread();
		}));
		EntityRendererRegistry.register(Nest.SAC, c -> new MoonMobRenderer<>(c, "egg_sac", 0.45f, 1, 1, false, NestModels.Sac::new, (e, s, p) -> {
			s.mood(e.mood, p);
			s.b = e.big() ? 1 : 0;
			s.light = e.state() == com.sparky.lanternring.nest.EggSac.BURNING ? 0.3f : 1;
		}));
		EntityRendererRegistry.register(Nest.COCOON, c -> new MoonMobRenderer<>(c, "silk_cocoon", 0.35f, 1, 1, false, NestModels.Cocoon::new, (e, s, p) -> s.mood(e.mood, p)));
		EntityRendererRegistry.register(Nest.WRAP, c -> new MoonMobRenderer<>(c, "web_wrap", 0, 1, 1, false, NestModels.Wrap::new, (e, s, p) -> {
			s.a = e.hold();
			s.b = e.shaken();
		}));
		EntityRendererRegistry.register(Nest.SPIT, SpitRenderer::new);
		ClientTickEvents.END_CLIENT_TICK.register(NestClient::tick);
		ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
			String n = Venom.tooltip(stack);
			if (n != null) lines.add(Component.translatable("lanternring.nest.venom_coat", n).withStyle(ChatFormatting.GREEN));
		});
	}

	/** What her moves do to the view, weaker with distance: the shriek, the drop's slam, the rumble of a tell, her tread. */
	private static void tick(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.isPaused()) return;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof BroodQueen q)) continue;
			int now = q.state(), was = SEEN.getOrDefault(q, -1);
			SEEN.put(q, now);
			if (now == was) continue;
			if (now == BroodQueen.SHRIEK) feel(me, q, "moon_roar", 30, 1);
			else if (now == BroodQueen.STUNNED && was == BroodQueen.DROP) feel(me, q, "moon_slam", 22, 1.4f);
			else if (now == BroodQueen.REAR || now == BroodQueen.HANG) feel(me, q, "moon_rumble", 16, 0.5f);
		}
	}

	private static void feel(LocalPlayer me, Entity from, String what, double reach, float strength) {
		double near = 1 - me.distanceTo(from) / reach;
		if (near > 0) Feel.post(what, (float) (strength * Math.min(1, near * 1.4)), from.position());
	}

	/** The spit: a little ball of cubes, web white or acid green (the acid glows). */
	static final class SpitRenderer extends EntityRenderer<NestSpit, MoonMobRenderer.State> {
		private final NestModels.Glob web, acid, acidGlow;

		SpitRenderer(EntityRendererProvider.Context context) {
			super(context);
			web = new NestModels.Glob(BbRig.loadWhole("nest_web").solid().bakeRoot());
			acid = new NestModels.Glob(BbRig.loadWhole("nest_acid").solid().bakeRoot());
			acidGlow = new NestModels.Glob(BbRig.loadWhole("nest_acid").glow().bakeRoot());
		}

		@Override
		public MoonMobRenderer.State createRenderState() {
			return new MoonMobRenderer.State();
		}

		@Override
		public void extractRenderState(NestSpit e, MoonMobRenderer.State s, float partial) {
			super.extractRenderState(e, s, partial);
			s.bits = e.acid() ? 1 : 0;
		}

		@Override
		public void submit(MoonMobRenderer.State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
			boolean isAcid = s.bits == 1;
			NestModels.Glob m = isAcid ? acid : web;
			Identifier skin = LanternRing.id("textures/entity/bb/" + (isAcid ? "nest_acid" : "nest_web") + ".png");
			m.setupAnim(s);
			pose.pushPose();
			pose.rotateDegrees(Axis.YP, 180);
			pose.scale(-1, -1, 1);
			pose.translate(0, -1.501f + 0.25f, 0);
			out.submitModel(m, s, pose, RenderTypes.entityCutout(skin), s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
			if (isAcid) {
				acidGlow.setupAnim(s);
				out.submitModel(acidGlow, s, pose, RenderTypes.eyes(skin), 0xF000F0, OverlayTexture.NO_OVERLAY, s.outlineColor);
			}
			pose.popPose();
			super.submit(s, pose, out, camera);
		}
	}
}
