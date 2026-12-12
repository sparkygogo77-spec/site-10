package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * 💚 GREENPOWER: the one material of every green construct that isn't a block: the Shield, the Shockwave's dome, the
 * Saw, the Hammer, the Lasso's bubble, the ram barrier. They were all drawn in the old pale cracked jade with white
 * edges, while J's blocks moved on to his kept looks (H1 neon hex and the rest); now they wear the construct look
 * picked in the Ring Lab, dark and saturated, with neon edges (his rules: "darker, smoother, slower", never white
 * lines on jade, never washed to white).
 *
 * <p>{@link #glass} is a sheet of 8 x 8 cells: 63 frames of the picked strip, blended so it glides instead of stepping
 * the way an entity texture otherwise would, and a last cell of plain white ({@link #SOLID}) that an edge drawn in
 * {@link #edge} samples, so faces and edges share one draw. Other corps keep their own glass in the same layout.
 */
public final class HardLight {
	private static final Identifier OLD = LanternRing.id("textures/entity/shockwave_glass.png");
	public static final int GRID = 8, FRAMES = GRID * GRID - 1;
	/** The sheet cell (column and row) that is plain white, for edges. */
	private static final int CELL = 128;
	/** A point in the middle of the plain cell. */
	public static final float SOLID = (GRID - 0.5f) / GRID;
	/** Ticks each frame shows: a loop of about 8 seconds. */
	private static final float FRAME_TICKS = 2.5f;
	/** Edges glow saturated green, never white (J's Standard + Bloom rule for the same colours in Blender). */
	private static final float[] EDGE = {0.24f, 1f, 0.42f};

	private static final Map<String, Identifier> MADE = new HashMap<>();

	private HardLight() {
	}

	public static void register() {
		// Make the sheet while the world is still coming up, not on the first Shield: it takes a few hundredths of a second.
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level != null && mc.player != null) glass(Corps.GREEN);
		});
	}

	/** The sheet for a corps' constructs, made on first use and again when the Ring Lab pick changes. */
	public static Identifier glass(Corps corps) {
		String strip = corps == Corps.GREEN ? LabSettings.get().constructLook.strip : null;
		String key = strip != null ? strip : "glass_" + corps.getSerializedName();
		Identifier made = MADE.get(key);
		if (made != null) return made;
		Identifier old = CorpsTint.texture(OLD, corps);
		try {
			Identifier id = LanternRing.id("dynamic/hard_light_" + key);
			NativeImage sheet = strip != null ? blend(LanternRing.id("textures/block/construct_ripples_" + strip + ".png")) : copy(old);
			for (int y = CELL * (GRID - 1); y < CELL * GRID; y++) for (int x = CELL * (GRID - 1); x < CELL * GRID; x++) sheet.setPixel(x, y, 0xFFFFFFFF);
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "lanternring hard light " + key, sheet));
			made = id;
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't make the {} hard light", key, e);
			made = old;
		}
		MADE.put(key, made);
		return made;
	}

	/** The frame showing at {@code time} ticks. */
	public static int frame(float time) {
		return Math.floorMod((int) (time / FRAME_TICKS), FRAMES);
	}

	/** {r, g, b} of a construct's glowing edge. */
	public static float[] edge(Corps corps) {
		return CorpsTint.apply(corps, EDGE[0], EDGE[1], EDGE[2]);
	}

	/** {r, g, b} a construct's face is drawn with: the green strip as it is, the other corps' glass a touch tinted as before. */
	public static float[] face(Corps corps) {
		return corps == Corps.GREEN ? new float[] {1f, 1f, 1f} : CorpsTint.apply(corps, 0.80f, 1f, 0.85f);
	}

	private static NativeImage copy(Identifier from) throws Exception {
		return read(from);
	}

	/** FRAMES cells, each the two nearest frames of the strip mixed, so the loop glides and closes. */
	private static NativeImage blend(Identifier from) throws Exception {
		try (NativeImage strip = read(from)) {
			int size = strip.getWidth(), frames = Math.max(1, strip.getHeight() / size);
			NativeImage out = new NativeImage(CELL * GRID, CELL * GRID, false);
			for (int f = 0; f < FRAMES; f++) {
				float at = f * frames / (float) FRAMES;
				int a = (int) at % frames, b = (a + 1) % frames, mix = Math.round((at - (int) at) * 256);
				int ox = f % GRID * CELL, oy = f / GRID * CELL;
				for (int y = 0; y < CELL; y++) {
					int sy = y * size / CELL;
					for (int x = 0; x < CELL; x++) {
						int sx = x * size / CELL;
						out.setPixel(ox + x, oy + y, mix(strip.getPixel(sx, a * size + sy), strip.getPixel(sx, b * size + sy), mix));
					}
				}
			}
			return out;
		}
	}

	private static int mix(int a, int b, int t) {
		int out = 0;
		for (int s = 0; s < 32; s += 8) {
			int ca = a >>> s & 0xFF, cb = b >>> s & 0xFF;
			out |= (ca + ((cb - ca) * t >> 8) & 0xFF) << s;
		}
		return out;
	}

	private static NativeImage read(Identifier id) throws Exception {
		try (InputStream in = Minecraft.getInstance().getResourceManager().open(id)) {
			return NativeImage.read(in);
		}
	}
}
