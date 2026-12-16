package com.sparky.lanternring.client.modview;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.mixin.GuiGraphicsAccessor;
import com.sparky.lanternring.client.wound.HitboxLayout;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🗺 MODVIEW: the model large on the viewer, drawn into its own picture over the world (which shows round it): a camera that
 * turns with the mouse, comes nearer with the wheel and slowly turns by itself until it is taken in hand.
 */
public final class ViewPicture {
	/** Whatever draws the model, in its own space (blocks, y up), its middle where {@link #place} was told. */
	public interface Draw {
		void draw(PoseStack pose, SubmitNodeCollector out);
	}

	record State(Draw draw, Lighting.Entry light, Matrix4f at, int x0, int y0, int x1, int y1, float scale, ScreenRectangle bounds)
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
			Minecraft.getInstance().gameRenderer.lighting().setupFor(s.light);
			pose.mulPose(s.at);
			// Pressed flat toward the eye, so nothing reaches past the picture's depth however near it comes; nobody sees it.
			Matrix4f m = pose.last().pose();
			m.set(new Matrix4f().scaling(1, 1, 0.25f).mul(m));
			s.draw.draw(pose, out);
		}

		@Override
		protected float getTranslateY(int height, int guiScale) {
			return height / 2f;
		}

		@Override
		protected String getTextureLabel() {
			return "lanternring model viewer";
		}
	}

	static final float YAW = 210, PITCH = 14;
	/** Degrees a second it turns by itself. */
	static final float SPIN = 24;
	public float yaw = YAW, pitch = PITCH, zoom = 1, toward = 1;
	public boolean spins = true;
	private final Matrix4f at = new Matrix4f();
	private final Vector3f middle = new Vector3f();
	private HitboxLayout.Box room;
	private float scale, radius = 1;
	private boolean placed;

	public static void register() {
		PictureInPictureRendererRegistry.register(ctx -> new Renderer());
	}

	/** Another thing: it is there at once, at its own size, not flying in. */
	public void jump() {
		placed = false;
	}

	/**
	 * Puts the camera where it goes this frame: round {@code mid}, so the whole of something {@code radius} blocks from its
	 * middle to its farthest corner fits the box from every side at zoom 1.
	 */
	public void place(HitboxLayout.Box room, Vector3f mid, float radius, float dt) {
		this.room = room;
		float ease = placed ? 1 - (float) Math.exp(-dt * 10) : 1;
		if (spins) yaw = (yaw + SPIN * dt) % 360;
		zoom += (toward - zoom) * ease;
		this.radius = Math.max(0.05f, radius);
		float whole = Math.min(room.w(), room.h()) * 0.36f / this.radius;
		scale = placed ? scale + (whole * zoom - scale) * ease : whole * zoom;
		if (placed) middle.lerp(mid, ease);
		else middle.set(mid);
		placed = true;
		at.identity().rotateX(Mth.PI).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(yaw * Mth.DEG_TO_RAD).translate(-middle.x, -middle.y, -middle.z);
	}

	/** Where a spot of the model is on the screen. */
	Vector3f onScreen(Vector3f p) {
		return at.transformPosition(new Vector3f(p)).mul(scale).add(room.x() + room.w() / 2f, room.y() + room.h() / 2f, 0);
	}

	float scale() {
		return scale;
	}

	public void draw(GuiGraphicsExtractor g, Draw draw, Lighting.Entry light) {
		ScreenRectangle bounds = PictureInPictureRenderState.getBounds(room.x(), room.y(), room.right(), room.bottom(), null);
		((GuiGraphicsAccessor) g).lanternring$state().addPicturesInPictureState(
				new State(draw, light, new Matrix4f(at), room.x(), room.y(), room.right(), room.bottom(), scale, bounds));
		g.nextStratum();
	}
}
