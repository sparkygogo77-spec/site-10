package com.sparky.lanternring.client;

import com.sparky.lanternring.Corps;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * A Blockbench model (Modded Entity, box UV) read from assets/lanternring/bbmodel/<name>.bbmodel,
 * textured with textures/entity/bb/<name>.png. Cubes named "glow..." are drawn full-bright,
 * glowing in the dark; "core..." cubes glow too and can be swelled about their centre (the
 * Nebula battery's orb); "glass..." cubes are drawn see-through and full-bright. Drawn in Blockbench's own coordinates (+Y up, 1 unit = 1/16 of a block) relative to
 * the current pose; tools/blockbench_models.py generates the shipped models.
 */
public final class BbModel {
	private static final int FULL_BRIGHT = 0xF000F0;

	private final Identifier texture;
	private final ModelPart solid;
	private final ModelPart glow;
	private final ModelPart core;
	private final ModelPart glass;
	/** Solid, glow and core with every face, made the first time {@link #renderAura} needs them: its bigger see-through shell shows buried faces. */
	private final java.util.function.Supplier<ModelPart[]> whole;
	/** The middle of the core cubes, in Blockbench units. */
	private final float[] coreCentre;

	private BbModel(Identifier texture, ModelPart solid, ModelPart glow, ModelPart core, ModelPart glass, float[] coreCentre,
			java.util.function.Supplier<ModelPart[]> whole) {
		this.whole = whole;
		this.texture = texture;
		this.solid = solid;
		this.glow = glow;
		this.core = core;
		this.glass = glass;
		this.coreCentre = coreCentre;
	}

	public static BbModel load(String name) {
		// One copy for every corps: forCorps and retextured share its parts, so a new ring colour costs no second load.
		BbModel m = LOADED.computeIfAbsent(name, n -> load(n, i -> true));
		return new BbModel(m.texture, m.solid, m.glow, m.core, m.glass, m.coreCentre, m.whole);
	}

	/** Loads the biggest held models beside the game's own start, so the first one you hold does not stop a frame. */
	static void warmUp() {
		Thread t = new Thread(() -> {
			for (String name : new String[] {"dark_lantern", "red_battery", "dark_lantern_glow", "orange_lantern", "blue_lantern", "red_lantern"}) {
				try {
					load(name);
				} catch (RuntimeException e) {
					LanternRing.LOGGER.warn("Could not load {} ahead of time", name, e);
				}
			}
		}, "Lantern Ring model warm-up");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	private static final java.util.Map<String, BbModel> LOADED = new java.util.concurrent.ConcurrentHashMap<>();
	/** The files read lately: a lantern is loaded in many pieces from one file. Freed when memory runs short. */
	private static final java.util.Map<String, java.lang.ref.SoftReference<JsonObject>> FILES = new java.util.concurrent.ConcurrentHashMap<>();

	private static JsonObject read(String name) {
		var kept = FILES.get(name);
		JsonObject json = kept == null ? null : kept.get();
		if (json != null) return json;
		String path = "/assets/" + LanternRing.MOD_ID + "/bbmodel/" + name + ".bbmodel";
		try (InputStream in = BbModel.class.getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("missing " + path);
			json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			throw new IllegalStateException("Couldn't read " + path, e);
		}
		FILES.put(name, new java.lang.ref.SoftReference<>(json));
		return json;
	}

	/** Only the elements whose name passes {@code keep} (e.g. one glow group of a lantern), with the model's own texture. */
	public static BbModel loadNamed(String name, java.util.function.Predicate<String> keep) {
		java.util.List<String> names = new java.util.ArrayList<>();
		for (JsonElement e : read(name).getAsJsonArray("elements")) names.add(str(e.getAsJsonObject(), "name", ""));
		return load(name, i -> keep.test(names.get(i)));
	}

	/** Only the elements whose index in the file's element list passes {@code keep} (see RiggedBb). */
	public static BbModel load(String name, java.util.function.IntPredicate keep) {
		BbModel lean = build(name, keep, true);
		ModelPart[][] made = new ModelPart[1][];
		return new BbModel(lean.texture, lean.solid, lean.glow, lean.core, lean.glass, lean.coreCentre, () -> {
			if (made[0] == null) {
				BbModel full = build(name, keep, false);
				made[0] = new ModelPart[] {full.solid, full.glow, full.core};
			}
			return made[0];
		});
	}

	/** The model's parts; {@code lean} leaves out the faces nobody can see (see HiddenFaces). */
	static BbModel build(String name, java.util.function.IntPredicate keep, boolean lean) {
		JsonObject json = read(name);
		JsonObject resolution = json.getAsJsonObject("resolution");
		int texW = resolution.get("width").getAsInt();
		int texH = resolution.get("height").getAsInt();

		java.util.List<java.util.Set<net.minecraft.core.Direction>> faces = lean ? visibleFaces(name, json, keep) : null;

		MeshDefinition solidMesh = new MeshDefinition();
		MeshDefinition glowMesh = new MeshDefinition();
		MeshDefinition coreMesh = new MeshDefinition();
		MeshDefinition glassMesh = new MeshDefinition();
		float[] coreCentre = new float[3];
		int cores = 0;
		// A flame ("core_flame..." cubes) grows up from its foot rather than about its middle.
		float flameBase = Float.MAX_VALUE;
		int i = 0;
		int index = -1;
		for (JsonElement e : json.getAsJsonArray("elements")) {
			JsonObject el = e.getAsJsonObject();
			index++;
			if (!keep.test(index)) continue;
			if (!"cube".equals(str(el, "type", "cube")) || (el.has("visibility") && !el.get("visibility").getAsBoolean())) continue;
			float[] from = vec(el, "from");
			float[] to = vec(el, "to");
			float[] origin = el.has("origin") ? vec(el, "origin") : new float[3];
			float[] rot = el.has("rotation") ? vec(el, "rotation") : new float[3];
			float[] uv = el.has("uv_offset") ? vec(el, "uv_offset") : new float[2];
			float inflate = el.has("inflate") ? el.get("inflate").getAsFloat() : 0f;

			// Blockbench is +Y up; entity model space is the same turned 180 degrees about Z
			// (x and y negated). render() turns it back, so the model shows as authored.
			float px = -origin[0];
			float py = -origin[1];
			float pz = origin[2];
			java.util.Set<net.minecraft.core.Direction> shown = faces == null || inflate != 0 ? java.util.EnumSet.allOf(net.minecraft.core.Direction.class) : faces.get(i);
			CubeListBuilder cube = CubeListBuilder.create().texOffs((int) uv[0], (int) uv[1]);
			if (shown.size() == 6) {
				cube.addBox(-to[0] - px, -to[1] - py, from[2] - pz, to[0] - from[0], to[1] - from[1], to[2] - from[2], new CubeDeformation(inflate));
			} else if (!shown.isEmpty()) {
				cube.addBox(-to[0] - px, -to[1] - py, from[2] - pz, to[0] - from[0], to[1] - from[1], to[2] - from[2], shown);
			}
			PartPose pose = PartPose.offsetAndRotation(px, py, pz,
					-rot[0] * Mth.DEG_TO_RAD, -rot[1] * Mth.DEG_TO_RAD, rot[2] * Mth.DEG_TO_RAD);
			String cubeName = str(el, "name", "");
			MeshDefinition mesh = cubeName.startsWith("glow") ? glowMesh : cubeName.startsWith("core") ? coreMesh
					: cubeName.startsWith("glass") ? glassMesh : solidMesh;
			if (mesh == coreMesh) {
				for (int k = 0; k < 3; k++) coreCentre[k] += (from[k] + to[k]) / 2f;
				cores++;
				if (cubeName.startsWith("core_flame")) flameBase = Math.min(flameBase, Math.min(from[1], to[1]));
			}
			PartDefinition root = mesh.getRoot();
			if (!shown.isEmpty()) root.addOrReplaceChild("c" + i, cube, pose);
			i++;
		}
		Identifier texture = LanternRing.id("textures/entity/bb/" + name + ".png");
		if (cores > 0) for (int k = 0; k < 3; k++) coreCentre[k] /= cores;
		if (flameBase != Float.MAX_VALUE) coreCentre[1] = flameBase;
		return new BbModel(texture,
				LayerDefinition.create(solidMesh, texW, texH).bakeRoot(),
				LayerDefinition.create(glowMesh, texW, texH).bakeRoot(),
				LayerDefinition.create(coreMesh, texW, texH).bakeRoot(),
				LayerDefinition.create(glassMesh, texW, texH).bakeRoot(), coreCentre, null);
	}

	/** Per kept cube, in the order {@link #build} makes them: the faces to draw. Solid cubes may hide any cube but the core, which swells. */
	private static java.util.List<java.util.Set<net.minecraft.core.Direction>> visibleFaces(String name, JsonObject json, java.util.function.IntPredicate keep) {
		String covers = HiddenFaces.covers(name);
		java.util.List<HiddenFaces.Box> boxes = new java.util.ArrayList<>();
		java.util.List<Boolean> core = new java.util.ArrayList<>();
		int index = -1;
		for (JsonElement e : json.getAsJsonArray("elements")) {
			JsonObject el = e.getAsJsonObject();
			index++;
			if (!keep.test(index)) continue;
			if (!"cube".equals(str(el, "type", "cube")) || (el.has("visibility") && !el.get("visibility").getAsBoolean())) continue;
			String cube = str(el, "name", "");
			boolean solid = !cube.startsWith("glow") && !cube.startsWith("core") && !cube.startsWith("glass");
			boxes.add(box(el, solid && index < covers.length() && covers.charAt(index) == '1'));
			core.add(cube.startsWith("core"));
		}
		java.util.List<java.util.Set<net.minecraft.core.Direction>> out = HiddenFaces.visible(boxes);
		for (int i = 0; i < out.size(); i++) if (core.get(i)) out.set(i, java.util.EnumSet.allOf(net.minecraft.core.Direction.class));
		return out;
	}

	/** A cube as entity model space has it (x and y turned over). */
	static HiddenFaces.Box box(JsonObject el, boolean covers) {
		float[] from = vec(el, "from"), to = vec(el, "to");
		float[] origin = el.has("origin") ? vec(el, "origin") : new float[3];
		float[] rot = el.has("rotation") ? vec(el, "rotation") : new float[3];
		float inflate = el.has("inflate") ? el.get("inflate").getAsFloat() : 0f;
		// "0f -" keeps a turn of 0 from becoming -0, which would not compare equal.
		return new HiddenFaces.Box(new float[] {-to[0], -to[1], from[2]}, new float[] {-from[0], -from[1], to[2]},
				new float[] {-origin[0], -origin[1], origin[2]}, new float[] {0f - rot[0], 0f - rot[1], 0f + rot[2]}, inflate, covers);
	}

	/** The same model with another texture, e.g. a corps' recoloured one (see CorpsTint.texture). */
	public BbModel retextured(Identifier texture) {
		return new BbModel(texture, solid, glow, core, glass, coreCentre, whole);
	}

	/** This model's texture in the corps' colour. */
	public BbModel forCorps(Corps corps) {
		if (corps == Corps.GREEN) return this;
		Identifier tinted = CorpsTint.texture(texture, corps);
		// Some models (the square and crown rings) have no corps textures yet: keep the green one
		// rather than drawing the missing-texture magenta.
		boolean exists = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(tinted).isPresent();
		return exists ? retextured(tinted) : this;
	}

	/**
	 * This model's texture in the corps' colour, recoloured on load when the jar has none (see
	 * CorpsTint.textureOrMade). For the rings: the square, crown and round-face ones ship green only.
	 */
	public BbModel forCorpsRecoloured(Corps corps) {
		Identifier tinted = CorpsTint.textureOrMade(texture, corps);
		return tinted.equals(texture) ? this : retextured(tinted);
	}

	/** Draws the model; {@code glowColor} (ARGB) tints the glowing cubes, so darker means dimmer. */
	public void render(PoseStack poseStack, SubmitNodeCollector collector, int light, int glowColor) {
		render(poseStack, collector, light, glowColor, 1f);
	}

	/** Draws the model with its core cubes swelled {@code coreScale} times about their centre. */
	public void render(PoseStack poseStack, SubmitNodeCollector collector, int light, int glowColor, float coreScale) {
		// eyes draws black boxes under shader packs, so this goes through the pack-safe path.
		renderPackSafe(poseStack, collector, light, glowColor, coreScale, 1f);
	}

	/**
	 * Draws the model as {@link #render(PoseStack, SubmitNodeCollector, int, int, float)}, but with
	 * the glow cubes in a type that still glows under shader packs, marked with the Lantern Ring
	 * shader glow at {@code strength} (0..1) so the patched pack blooms them that much.
	 */
	public void renderPackSafe(PoseStack poseStack, SubmitNodeCollector collector, int light, int glowColor, float coreScale, float strength) {
		boolean pack = SoulSight.shaderPackOn();
		render(poseStack, collector, light, glowColor, coreScale,
				pack ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.eyes(texture), pack ? ShaderGlow.light(strength) : FULL_BRIGHT);
	}

	/**
	 * Draws the model lit up from inside: the solid cubes full-bright too, and the glow cubes in a
	 * type that still glows under shader packs ({@code eyes} draws black on the first-person hand
	 * there). For the ring worn on the hand.
	 */
	public void renderLit(PoseStack poseStack, SubmitNodeCollector collector, int glowColor) {
		render(poseStack, collector, FULL_BRIGHT, glowColor, 1f,
				SoulSight.shaderPackOn() ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.eyes(texture), ShaderGlow.light());
	}

	private void render(PoseStack poseStack, SubmitNodeCollector collector, int light, int glowColor, float coreScale,
			RenderType glowType, int glowLight) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.ZP, 180f);
		if (has(solid)) collector.submitModelPart(solid, poseStack, RenderTypes.entityCutout(texture), light, OverlayTexture.NO_OVERLAY, null);
		if ((glowColor & 0xFFFFFF) != 0) {
			if (has(glow)) collector.submitModelPart(glow, poseStack, glowType, glowLight, OverlayTexture.NO_OVERLAY, null, glowColor);
			if (has(core) && coreScale > 0.001f) {
				// Entity model space is Blockbench's turned 180 degrees about Z: x and y flip.
				poseStack.pushPose();
				poseStack.translate(-coreCentre[0] / 16f, -coreCentre[1] / 16f, coreCentre[2] / 16f);
				poseStack.scale(coreScale, coreScale, coreScale);
				poseStack.translate(coreCentre[0] / 16f, coreCentre[1] / 16f, -coreCentre[2] / 16f);
				// The core never dims: it is the one very bright point inside the dark glass.
				collector.submitModelPart(core, poseStack, glowType, glowLight, OverlayTexture.NO_OVERLAY, null, -1);
				poseStack.popPose();
			}
		}
		if (has(glass)) {
			collector.submitModelPart(glass, poseStack, RenderTypes.entityTranslucent(texture), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
		}
		poseStack.popPose();
	}

	/**
	 * A soft shell of light round the whole model: every cube again, {@code grow} times bigger, in
	 * {@code type} (an additive or see-through glow) tinted {@code color}.
	 */
	public void renderAura(PoseStack poseStack, SubmitNodeCollector collector, RenderType type, int color, float grow) {
		// A soft glint: under the Lantern Ring shader pack it glows, but less than the ring itself.
		int light = ShaderGlow.light(0.6f);
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.ZP, 180f);
		poseStack.scale(grow, grow, grow);
		for (ModelPart part : whole.get()) {
			if (has(part)) collector.order(1).submitModelPart(part, poseStack, type, light, OverlayTexture.NO_OVERLAY, null, color);
		}
		poseStack.popPose();
	}

	/** Draws only the glowing cubes, e.g. a second time on top for extra brightness. */
	public void renderGlow(PoseStack poseStack, SubmitNodeCollector collector, int glowColor) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.ZP, 180f);
		boolean pack = SoulSight.shaderPackOn();
		collector.submitModelPart(glow, poseStack, pack ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.eyes(texture),
				pack ? ShaderGlow.light() : FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null, glowColor);
		poseStack.popPose();
	}

	/** A grey of the given brightness, 0..1, as a glow tint. */
	public static int glow(float brightness) {
		int v = Mth.clamp((int) (brightness * 255), 0, 255);
		return 0xFF000000 | v << 16 | v << 8 | v;
	}

	/** Whether a baked root holds any cubes (they sit in its children; the root itself has none). */
	private static boolean has(ModelPart root) {
		return root.getAllParts().size() > 1;
	}

	private static float[] vec(JsonObject o, String key) {
		JsonArray a = o.getAsJsonArray(key);
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
		return out;
	}

	private static String str(JsonObject o, String key, String fallback) {
		return o.has(key) ? o.get(key).getAsString() : fallback;
	}

	private record Plate(ModelPart part, boolean glows, float height) {
	}

	private java.util.List<Plate> plates;

	/**
	 * Draws the model lit up from inside as {@link #renderLit} does, but only the first {@code built}
	 * (0..1) of its cubes, from the bottom of the model up: the Fear Nuke assembling plate by plate
	 * on the fist. The newest plate flashes white as it locks on.
	 */
	public void renderBuilt(PoseStack poseStack, SubmitNodeCollector collector, int glowColor, float built) {
		if (plates == null) {
			java.util.List<Plate> all = new java.util.ArrayList<>();
			// Every face: a half-built model shows the sides its missing plates will cover.
			ModelPart[] full = whole.get();
			for (ModelPart root : new ModelPart[] {full[0], full[1]}) {
				// Children are named c0, c1... across all the meshes, so each mesh has gaps.
				for (int i = 0; i < 4096; i++) {
					if (!root.hasChild("c" + i)) continue;
					ModelPart part = root.getChild("c" + i);
					ModelPart.Cube cube = part.getRandomCube(net.minecraft.util.RandomSource.create(0));
					// Entity model space has y down, so the bottom of the model is the largest y.
					all.add(new Plate(part, root == full[1], part.y + (cube.minY + cube.maxY) / 2f));
				}
			}
			all.sort((a, b) -> Float.compare(b.height(), a.height()));
			plates = all;
		}
		int shown = Mth.clamp(Math.round(built * plates.size()), 0, plates.size());
		boolean pack = SoulSight.shaderPackOn();
		RenderType glowType = pack ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.eyes(texture);
		int glowLight = pack ? ShaderGlow.light() : FULL_BRIGHT;
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.ZP, 180f);
		for (int i = 0; i < shown; i++) {
			Plate p = plates.get(i);
			boolean fresh = shown < plates.size() && i >= shown - 3;
			if (p.glows() || fresh) {
				collector.submitModelPart(p.part(), poseStack, glowType, glowLight, OverlayTexture.NO_OVERLAY, null, fresh ? -1 : glowColor);
			} else {
				collector.submitModelPart(p.part(), poseStack, RenderTypes.entityCutout(texture), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
			}
		}
		poseStack.popPose();
	}
}
