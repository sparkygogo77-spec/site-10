package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * What the panel remembers between frames and screens (J, 2026-12-06): the live feed, the half-written note, the
 * picked options, the picture a snap or the markup attached. It replaces the old book's draft; the book is gone.
 */
public final class PanelDraft {
	/** The panel's pages. */
	public enum Tab {
		NEW("New"), CHATS("Chats"), ASK("Ask"), NOTES("Notes"), TRY("Try"), LAB("Lab"), ANIM("Anims");

		public final String label;

		Tab(String label) {
			this.label = label;
		}

		/** Chats, Ask and Notes come from the Polio Helper; the other pages are saved on this PC and work without it. */
		public boolean needsHelper() {
			return this == CHATS || this == ASK || this == NOTES;
		}

		public static Tab of(String name) {
			for (Tab t : values()) if (t.name().equals(name)) return t;
			return CHATS;
		}
	}

	public Tab tab() {
		return Tab.of(PanelSettings.get().tab);
	}

	public void setTab(Tab t) {
		PanelSettings.get().tab = t.name();
		PanelSettings.get().save();
	}

	public static final PanelDraft DRAFT = new PanelDraft();

	public String note = "";
	/** The chat a note goes to (an id); empty means the coordinator, else the shown chat. */
	public String target = "";
	/** Which chat's pane shows: the newest status, or the one J stepped to. */
	public final PanelCore.Pane pane = new PanelCore.Pane();
	public String selectedQuestion = "";
	public final Set<String> picked = new LinkedHashSet<>();
	public String picture;
	public String pictureInfo = "";
	public int pictureW, pictureH;
	public String where = "";
	public String status = "";
	public int statusColour = 0xFF9A8A6A;
	public long statusAt;
	public CoordHelper.Feed feed = CoordHelper.Feed.failed("reading the Helper...");
	public long fedAt;
	public String selectedTry = "";
	public List<CoordDisk.Try> tries = List.of();
	public List<CoordDisk.Running> running = List.of();
	public final java.util.Map<String, String> verdicts = new java.util.HashMap<>();
	/** True while the note box takes the keyboard. */
	public boolean typing;
	public boolean sending;

	/** Where the player is and what is held: sent with every note so the coordinator can find the spot. */
	public static String where(Minecraft mc) {
		if (mc.player == null) return "in the menus";
		var p = mc.player.blockPosition();
		String held = mc.player.getMainHandItem().isEmpty() ? "empty hand" : mc.player.getMainHandItem().getHoverName().getString();
		return "x " + p.getX() + " y " + p.getY() + " z " + p.getZ() + " - holding " + held;
	}

	public void say(String text, int colour) {
		status = text;
		statusColour = colour;
		statusAt = System.currentTimeMillis();
	}

	// ---- the snap: the panel steps aside, the game is captured, the panel comes back with the picture attached

	/** Takes the picture a few ticks after the screen has gone, then brings the panel back on the Notes page. */
	public static final class Snap {
		private static int wait = -1;

		private Snap() {
		}

		public static void start() {
			wait = 4;
		}

		public static void tick(Minecraft mc) {
			if (wait < 0) return;
			if (mc.gui.screen() != null) return;
			if (--wait > 0) return;
			wait = -1;
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
				try (img) {
					encode(img);
				} catch (RuntimeException e) {
					DRAFT.say("The picture failed: " + e.getMessage(), 0xFFFF6A6A);
				}
				mc.execute(() -> mc.setScreenAndShow(new PanelFocusScreen()));
			});
		}

		/** Scales to at most 1280 wide and saves as JPEG under the Helper's 2 MB limit. */
		static void encode(NativeImage img) {
			encodeBuffered(ShotCapture.toBuffered(img));
		}

		/** The same, for a picture already in Java form (the markup's burned-in strokes). */
		public static void encodeBuffered(BufferedImage full) {
			int w = full.getWidth(), h = full.getHeight();
			int tw = Math.min(w, 1280), th = Math.max(1, h * tw / w);
			BufferedImage out = full;
			if (tw != w) {
				out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
				var g = out.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(full, 0, 0, tw, th, null);
				g.dispose();
			}
			for (float q = 0.82f; q > 0.2f; q -= 0.15f) {
				byte[] bytes = jpeg(out, q);
				if (bytes.length * 4 / 3 + 8 < 1_900_000) {
					DRAFT.picture = Base64.getEncoder().encodeToString(bytes);
					DRAFT.pictureW = tw;
					DRAFT.pictureH = th;
					DRAFT.pictureInfo = tw + "x" + th + ", " + (bytes.length / 1024) + " KB";
					DRAFT.say("Picture taken.", 0xFF6AE29A);
					return;
				}
			}
			DRAFT.say("The picture is too big to send.", 0xFFFF6A6A);
		}

		private static byte[] jpeg(BufferedImage image, float quality) {
			try {
				ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
				ImageWriteParam param = writer.getDefaultWriteParam();
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				param.setCompressionQuality(quality);
				ByteArrayOutputStream bytes = new ByteArrayOutputStream();
				try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
					writer.setOutput(out);
					writer.write(null, new IIOImage(image, null, null), param);
				}
				writer.dispose();
				return bytes.toByteArray();
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
