package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.mixin.GuiGraphicsAccessor;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 🔧 GUNBENCH: the gun large on the bench's screen: a camera to turn and bring nearer, and the gun drawn through it with its kick. */
final class GunView {
	/** One picture of it. {@code at}: from the gun's own space to the box (metres, y down, its middle in the middle). */
	record State(GunSpec spec, GunBuild build, Rig.Play play, GunDraw.Moves moves, Matrix4f at, int x0, int y0, int x1, int y1, float scale, ScreenRectangle bounds)
			implements PictureInPictureRenderState {
		@Override
		public ScreenRectangle scissorArea() {
			return null;
		}
	}

	private static final class Renderer extends PictureInPictureRenderer<State> {
		@Override
		public Class<State> getRenderStateClass() {
			return State.class;
		}

		@Override
		protected void renderToTexture(State s, PoseStack pose, SubmitNodeCollector out) {
			Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
			pose.mulPose(s.at);
			// Close by, a long gun seen from its end would reach out of the picture's depth: it is pressed flat, which nobody sees.
			Matrix4f m = pose.last().pose();
			m.set(new Matrix4f().scaling(1, 1, 0.2f).mul(m));
			GunDraw.submit(pose, out, s.spec, s.build, s.play, false, s.moves, 0xF000F0, OverlayTexture.NO_OVERLAY);
		}

		@Override
		protected float getTranslateY(int height, int guiScale) {
			return height / 2f;
		}

		@Override
		protected String getTextureLabel() {
			return "lanternring gun bench";
		}
	}

	static final float YAW = -24, PITCH = 12;
	float yaw = YAW, pitch = PITCH, zoom = 1, toward = 1;
	private final Matrix4f at = new Matrix4f();
	private final Vector3f middle = new Vector3f();
	private HitboxLayout.Box room;
	private float scale;
	private boolean placed;

	static void register() {
		PictureInPictureRendererRegistry.register(ctx -> new Renderer());
	}

	/** Puts the camera where it goes now; nearer, it looks at {@code look}. */
	void place(HitboxLayout.Box room, GunSpec s, GunBuild b, Vector3f look, KickSprings kick, float dt) {
		this.room = room;
		float ease = placed ? 1 - (float) Math.exp(-dt * 10) : 1;
		zoom += (toward - zoom) * ease;
		float[] x = GunDraw.bounds(s, b);
		float wide = Math.max(0.2f, x[3] - x[0]), tall = Math.max(0.12f, x[4] - x[1]), k = Mth.clamp((zoom - 1) / 1.2f, 0, 1);
		// Room for the kick and the turn: it never leaves the box at its first size.
		float whole = Math.min(room.w() * 0.93f / wide, room.h() * 0.84f / (tall + wide * 0.1f));
		scale = placed ? scale + (whole * zoom - scale) * ease : whole * zoom;
		Vector3f to = new Vector3f((x[0] + x[3]) / 2, (x[1] + x[4]) / 2, 0).lerp(look, k);
		if (placed) middle.lerp(to, ease);
		else middle.set(to);
		placed = true;
		Vector3f grip = GunModels.of(s).grip();
		at.identity().rotateX(Mth.PI).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(yaw * Mth.DEG_TO_RAD).translate(-middle.x, -middle.y, -middle.z);
		at.translate(-kick.back(), 0, 0).translate(grip).rotateZ(kick.up() * Mth.DEG_TO_RAD).rotateY(kick.side() * Mth.DEG_TO_RAD).rotateX(kick.roll() * Mth.DEG_TO_RAD)
				.translate(-grip.x, -grip.y, -grip.z);
	}

	/** Another gun: it is there at once, not flying in. */
	void jump() {
		placed = false;
	}

	/** Where a spot of the gun is on the screen. */
	Vector3f onScreen(Vector3f p) {
		return at.transformPosition(new Vector3f(p)).mul(scale).add(room.x() + room.w() / 2f, room.y() + room.h() / 2f, 0);
	}

	void draw(GuiGraphicsExtractor g, GunSpec s, GunBuild b, Rig.Play play, GunDraw.Moves moves) {
		ScreenRectangle bounds = PictureInPictureRenderState.getBounds(room.x(), room.y(), room.right(), room.bottom(), null);
		((GuiGraphicsAccessor) g).lanternring$state().addPicturesInPictureState(
				new State(s, b, play, moves, new Matrix4f(at), room.x(), room.y(), room.right(), room.bottom(), scale, bounds));
		g.nextStratum();
	}
}
