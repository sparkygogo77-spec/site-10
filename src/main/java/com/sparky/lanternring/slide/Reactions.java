package com.sparky.lanternring.slide;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;

/**
 * How each body type takes our moves (REACTMAP's file, J 6 Dec: "give each type of body figure appropriate
 * reactions"). Read from every data pack's {@code data/<namespace>/reactions/*.json}, so another mod's mobs can be
 * added by a data pack: its {@code mobs} map (entity id to type) and {@code types} rows are merged over ours.
 * An entity not listed gets a type from its size and health ({@link #typeOf}). The numbers are REACTMAP's
 * first guesses (BELIEVED), to be tuned in play.
 */
public final class Reactions {
	/** One row: how a type takes one move. Missing numbers fall back to a plain stand-in. */
	public record Move(String reaction, double staggerS, double dizzyS, boolean pinnable, double damageScale, double bounce,
			double slideBlocks, double rollBlocks, double reboundBlocks) {
		static final Move PLAIN = new Move("plain", 0.6, 0.8, true, 1, 0.2, 0, 0, 0);
	}

	/** zombie box 0.6 x 0.6 x 1.95 (MEASURED): smaller bodies are thrown about more. */
	private static final double REFERENCE_VOLUME = 0.702;

	private static final Map<String, String> MOBS = new HashMap<>();
	private static final Map<String, Map<String, Move>> TYPES = new HashMap<>();
	private static final Map<String, Move> SWIMMER_ON_LAND = new HashMap<>();
	/** How many files were read at the last reload (tests). */
	public static int files;

	private Reactions() {
	}

	public static void register() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(LanternRing.id("reactions"),
				(ResourceManagerReloadListener) Reactions::reload);
	}

	static void reload(ResourceManager manager) {
		MOBS.clear();
		TYPES.clear();
		SWIMMER_ON_LAND.clear();
		files = 0;
		Map<Identifier, Resource> found = manager.listResources("reactions", id -> id.getPath().endsWith(".json"));
		// Ours first, so another namespace's file can add to it and override it.
		found.entrySet().stream()
				.sorted((a, b) -> Boolean.compare(!a.getKey().getNamespace().equals(LanternRing.MOD_ID), !b.getKey().getNamespace().equals(LanternRing.MOD_ID)))
				.forEach(e -> {
					try (Reader r = e.getValue().openAsReader()) {
						read(JsonParser.parseReader(r).getAsJsonObject());
						files++;
					} catch (Exception ex) {
						LanternRing.LOGGER.warn("Reactions file {} not read: {}", e.getKey(), ex.toString());
					}
				});
		LanternRing.LOGGER.info("Reactions: {} files, {} mobs, {} types", files, MOBS.size(), TYPES.size());
	}

	private static void read(JsonObject root) {
		if (root.has("mobs")) for (Map.Entry<String, JsonElement> m : root.getAsJsonObject("mobs").entrySet()) {
			if (m.getValue().isJsonPrimitive()) MOBS.put(m.getKey(), m.getValue().getAsString());
		}
		if (root.has("ours")) for (Map.Entry<String, JsonElement> m : root.getAsJsonObject("ours").entrySet()) {
			if (m.getValue().isJsonObject() && m.getValue().getAsJsonObject().has("type")) MOBS.put(m.getKey(), m.getValue().getAsJsonObject().get("type").getAsString());
		}
		if (root.has("types")) for (Map.Entry<String, JsonElement> t : root.getAsJsonObject("types").entrySet()) {
			Map<String, Move> rows = TYPES.computeIfAbsent(t.getKey(), k -> new HashMap<>());
			for (Map.Entry<String, JsonElement> row : t.getValue().getAsJsonObject().entrySet()) {
				if (!row.getValue().isJsonObject()) continue;
				JsonObject o = row.getValue().getAsJsonObject();
				rows.put(row.getKey(), move(o));
				if (t.getKey().equals("swimmer") && o.has("on_land") && o.get("on_land").isJsonObject()) {
					JsonObject land = o.getAsJsonObject("on_land").deepCopy();
					for (Map.Entry<String, JsonElement> f : o.entrySet()) if (!land.has(f.getKey()) && !f.getKey().equals("on_land")) land.add(f.getKey(), f.getValue());
					SWIMMER_ON_LAND.put(row.getKey(), move(land));
				}
			}
		}
	}

	private static Move move(JsonObject o) {
		Move p = Move.PLAIN;
		return new Move(str(o, "reaction", p.reaction()), num(o, "stagger_s", p.staggerS()), num(o, "dizzy_s", p.dizzyS()),
				o.has("pinnable") ? o.get("pinnable").getAsBoolean() : p.pinnable(), num(o, "damage_scale", p.damageScale()),
				num(o, "bounce", p.bounce()), num(o, "slide_blocks", 0), num(o, "roll_blocks", 0), num(o, "player_rebound_blocks", 0));
	}

	private static double num(JsonObject o, String k, double d) {
		return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsJsonPrimitive().isNumber() ? o.get(k).getAsDouble() : d;
	}

	private static String str(JsonObject o, String k, String d) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : d;
	}

	/** The body type: listed by id in a reactions file, or else REACTMAP's fallback rules in order. */
	public static String typeOf(LivingEntity e) {
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
		String listed = MOBS.get(id);
		double hp = e.getMaxHealth();
		double vol = volume(e);
		if (listed != null) {
			// "big_hp_gate": a listed non-boss with 100 health or more is big all the same.
			return !listed.equals("boss") && hp >= 100 ? "big" : listed;
		}
		double kb = e.getAttributes().hasAttribute(Attributes.KNOCKBACK_RESISTANCE) ? e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
		if (hp >= 150) return "boss";
		if (vol >= 5 || hp >= 100 || kb >= 0.75) return "big";
		if (id.contains("slime") || id.contains("magma_cube")) return "blob";
		MobCategory cat = e.getType().getCategory();
		if (cat == MobCategory.WATER_CREATURE || cat == MobCategory.WATER_AMBIENT || cat == MobCategory.UNDERGROUND_WATER_CREATURE) return "swimmer";
		if (e.isNoGravity()) return "flyer";
		if (id.contains("spider") || id.contains("silverfish") || id.contains("endermite")) return "arthropod";
		if (e.getBbHeight() / Math.max(0.1, e.getBbWidth()) >= 2.2 || e instanceof Monster && e.getBbHeight() > e.getBbWidth() * 1.5) return "humanoid";
		return "quadruped";
	}

	private static double volume(LivingEntity e) {
		return e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
	}

	/** Whether nothing pins it: big bodies and bosses take the hit, stagger a step, and you bounce off. */
	public static boolean resists(String type) {
		return type.equals("big") || type.equals("boss");
	}

	/**
	 * How {@code e} takes {@code move} ("pin_kick", "landing_on", "slam"...), with the size scale applied: smaller
	 * bodies stagger, stay dizzy and are thrown about more (clamp((0.702 / volume)^0.33, 0.5, 1.5)), not big ones.
	 */
	public static Move of(LivingEntity e, String move) {
		String type = typeOf(e);
		Move m = null;
		if (type.equals("swimmer") && !e.isInWater()) m = SWIMMER_ON_LAND.get(move);
		if (m == null) {
			Map<String, Move> rows = TYPES.get(type);
			m = rows == null ? null : rows.get(move);
		}
		if (m == null) m = resists(type) ? new Move("resist", 0.3, 0.3, false, 0.6, 0.8, 0, 0, 3) : Move.PLAIN;
		if (resists(type)) return new Move(m.reaction(), m.staggerS(), m.dizzyS(), false, m.damageScale(), m.bounce(), m.slideBlocks(), m.rollBlocks(),
				m.reboundBlocks() > 0 ? m.reboundBlocks() : 3);
		double s = Math.max(0.5, Math.min(1.5, Math.cbrt(REFERENCE_VOLUME / Math.max(0.01, volume(e)))));
		return new Move(m.reaction(), m.staggerS() * s, m.dizzyS() * s, m.pinnable(), m.damageScale(), m.bounce() * s, m.slideBlocks(), m.rollBlocks(), m.reboundBlocks());
	}

	/** The web-shooter ground slam's {damage scale, bounce} for {@code e} (WEBSHOOTER2's slam reads it here). */
	public static double[] slamRow(LivingEntity e) {
		Move m = of(e, "slam");
		return new double[] {m.damageScale(), m.bounce()};
	}
}
