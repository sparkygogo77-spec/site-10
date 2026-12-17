package com.sparky.lanternring.powers.wild.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.guns.wild.GravityGrenade;
import com.sparky.lanternring.guns.wild.Harpoon;
import com.sparky.lanternring.guns.wild.RailSpike;
import com.sparky.lanternring.powers.wild.Wild;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS, client: how the three flying or stuck things are drawn, each from its own blocky item model (tools/wild):
 * the rail spike in its wall (red-hot and glowing round the hole while hot), the harpoon head and its chain of links to the
 * holder's hand (sagging when slack, straight when taut), and the gravity grenade (tumbling as it flies, spinning and swelling,
 * full bright, once open).
 */
public final class WildRenderers {
	/** Full light: lava-bright whatever the light round it. */
	static final int GLOW = 0xF000F0;

	private WildRenderers() {
	}

	/** Turns the pose so +x points along {@code dir}. */
	static void along(PoseStack pose, Vec3 dir) {
		float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG);
		float pitch = (float) (Mth.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * Mth.RAD_TO_DEG);
		pose.rotateDegrees(Axis.YP, -yaw);
		pose.rotateDegrees(Axis.ZP, pitch);
	}

	// ---------------------------------------------------------------- rail spike

	public static class Spike extends EntityRenderer<RailSpike, Spike.State> {
		public static class State extends EntityRenderState {
			final ItemStackRenderState spike = new ItemStackRenderState();
			final ItemStackRenderState rim = new ItemStackRenderState();
			Vec3 dir = new Vec3(0, 0, 1);
			float heat;
		}

		private ItemStack cold, hot, rim; // made on first draw: item components are not bound while renderers are built

		public Spike(EntityRendererProvider.Context ctx) {
			super(ctx);
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void extractRenderState(RailSpike e, State s, float partial) {
			super.extractRenderState(e, s, partial);
			s.heat = e.heat(partial);
			s.dir = e.dir();
			Minecraft mc = Minecraft.getInstance();
			mc.getItemModelResolver().updateForTopItem(s.spike, s.heat > 0.3f ? (hot == null ? hot = new ItemStack(Wild.RAIL_SPIKE_HOT) : hot) : (cold == null ? cold = new ItemStack(Wild.RAIL_SPIKE) : cold), ItemDisplayContext.FIXED, e.level(), null, e.getId());
			mc.getItemModelResolver().updateForTopItem(s.rim, rim == null ? rim = new ItemStack(Wild.HOT_RIM) : rim, ItemDisplayContext.FIXED, e.level(), null, e.getId());
		}

		@Override
		public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
			pose.pushPose();
			along(pose, s.dir);
			// The model runs along +x with its point at +x: point a little into the wall, the rest out of it.
			pose.translate(-0.5 + 0.22, 0, 0);
			s.spike.submit(pose, out, s.heat > 0.3f ? GLOW : s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
			pose.popPose();
			if (s.heat > 0.02f) {
				pose.pushPose();
				along(pose, s.dir);
				pose.translate(-0.012, 0, 0);
				float k = 0.35f + 0.65f * s.heat;
				pose.scale(1, k, k);
				s.rim.submit(pose, out, GLOW, OverlayTexture.NO_OVERLAY, s.outlineColor);
				pose.popPose();
			}
			super.submit(s, pose, out, camera);
		}
	}

	// ---------------------------------------------------------------- harpoon and chain

	public static class Hook extends EntityRenderer<Harpoon, Hook.State> {
		public static class State extends EntityRenderState {
			final ItemStackRenderState head = new ItemStackRenderState();
			final ItemStackRenderState link = new ItemStackRenderState();
			Vec3 headDir = new Vec3(1, 0, 0);
			final List<Vec3> links = new ArrayList<>();
			final List<Vec3> linkDirs = new ArrayList<>();
		}

		private ItemStack head, link; // made on first draw, as above

		public Hook(EntityRendererProvider.Context ctx) {
			super(ctx);
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		protected boolean affectedByCulling(Harpoon e) {
			return false;
		}

		@Override
		public void extractRenderState(Harpoon e, State s, float partial) {
			super.extractRenderState(e, s, partial);
			Minecraft mc = Minecraft.getInstance();
			mc.getItemModelResolver().updateForTopItem(s.head, head == null ? head = new ItemStack(Wild.HARPOON_HEAD) : head, ItemDisplayContext.FIXED, e.level(), null, e.getId());
			mc.getItemModelResolver().updateForTopItem(s.link, link == null ? link = new ItemStack(Wild.CHAIN_LINK) : link, ItemDisplayContext.FIXED, e.level(), null, e.getId());
			Vec3 at = e.getPosition(partial);
			s.links.clear();
			s.linkDirs.clear();
			Entity holder = e.level().getEntity(e.holderId());
			Vec3 hand = holder == null ? at : hand(holder, partial);
			Vec3 span = at.subtract(hand);
			double d = span.length();
			s.headDir = d < 1e-3 ? new Vec3(1, 0, 0) : span.scale(1 / d);
			if (e.state() == Harpoon.FLYING || e.state() == Harpoon.BACK) {
				Vec3 v = e.getDeltaMovement();
				if (v.lengthSqr() > 1e-3) s.headDir = v.normalize();
			}
			if (holder == null || d < 0.3) return;
			// Slack hangs as a curve; taut (reeling, flailing, at its length) runs straight.
			double len = Math.max(d, e.length());
			double slack = e.reeling() ? 0 : Math.sqrt(Math.max(0, len * len - d * d));
			double sag = Math.min(4, slack * 0.5);
			int n = Mth.clamp((int) (d / 0.3), 2, 160);
			Vec3 prev = hand;
			for (int i = 1; i <= n; i++) {
				double t = i / (double) n;
				Vec3 p = hand.add(span.scale(t)).subtract(0, sag * 4 * t * (1 - t), 0);
				s.links.add(p.subtract(at));
				Vec3 dir = p.subtract(prev);
				s.linkDirs.add(dir.lengthSqr() < 1e-6 ? s.headDir : dir.normalize());
				prev = p;
			}
		}

		/** Where the holder's harpoon hand is: in front of the eyes in first person, at the right hand otherwise. */
		static Vec3 hand(Entity holder, float partial) {
			Minecraft mc = Minecraft.getInstance();
			Vec3 eye = holder.getEyePosition(partial);
			float yaw = holder.getViewYRot(partial) * Mth.DEG_TO_RAD;
			Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
			if (holder == mc.player && mc.options.getCameraType().isFirstPerson()) {
				Vec3 look = holder.getViewVector(partial);
				return eye.add(look.scale(0.55)).add(right.scale(0.3)).add(0, -0.3, 0);
			}
			float body = (holder instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : holder.getYRot()) * Mth.DEG_TO_RAD;
			Vec3 bodyRight = new Vec3(-Math.cos(body), 0, -Math.sin(body));
			Vec3 fwd = new Vec3(-Math.sin(body), 0, Math.cos(body));
			return holder.getPosition(partial).add(bodyRight.scale(0.36)).add(fwd.scale(0.45)).add(0, holder.getBbHeight() * 0.68, 0);
		}

		@Override
		public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
			pose.pushPose();
			along(pose, s.headDir);
			s.head.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
			pose.popPose();
			for (int i = 0; i < s.links.size(); i++) {
				Vec3 p = s.links.get(i);
				pose.pushPose();
				pose.translate(p.x, p.y, p.z);
				along(pose, s.linkDirs.get(i));
				// Every other link turned a quarter, as a real chain hangs.
				if (i % 2 == 1) pose.rotateDegrees(Axis.XP, 90);
				s.link.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
				pose.popPose();
			}
			super.submit(s, pose, out, camera);
		}
	}

	// ---------------------------------------------------------------- gravity grenade

	public static class Grenade extends EntityRenderer<GravityGrenade, Grenade.State> {
		public static class State extends EntityRenderState {
			final ItemStackRenderState item = new ItemStackRenderState();
			float open, spin;
			boolean armed;
		}

		public Grenade(EntityRendererProvider.Context ctx) {
			super(ctx);
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void extractRenderState(GravityGrenade e, State s, float partial) {
			super.extractRenderState(e, s, partial);
			Minecraft.getInstance().getItemModelResolver().updateForTopItem(s.item, e.getItem(), ItemDisplayContext.FIXED, e.level(), null, e.getId());
			s.armed = e.armed();
			s.open = e.open(partial);
			s.spin = (e.tickCount + partial) * (s.armed ? 34 : 14);
		}

		@Override
		public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
			pose.pushPose();
			float k = 1;
			if (s.armed) {
				// Swelling as it pulls, a beat every few ticks, the core turning fast.
				k = 1 + Math.min(1, s.open / 30f) * (0.6f + 0.12f * Mth.sin(s.open * 0.9f));
			}
			pose.scale(k, k, k);
			pose.rotateDegrees(Axis.YP, s.spin);
			pose.rotateDegrees(Axis.XP, s.spin * 0.6f);
			s.item.submit(pose, out, s.armed ? GLOW : s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
			pose.popPose();
			super.submit(s, pose, out, camera);
		}
	}
}
