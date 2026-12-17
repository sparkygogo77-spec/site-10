package com.sparky.lanternring.mob;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * SEAPOLISH (J 16 Dec, "every value a setting"): every number of the kraken's and the megalodon's hunt, held by the
 * server for everyone on it and saved to config/lanternring-sea.json. In the game: {@code /sea} lists them (click one to
 * fill in its command), {@code /sea set <name> <value>} changes one at once for every creature in the world.
 */
public final class SeaSettings {
	public static final Map<String, Value> ALL = new LinkedHashMap<>();

	/** One number: a name for the command, words for the list, its range. */
	public static final class Value {
		public final String key, label, unit, group;
		public final double min, max, step, start;
		private volatile double now;

		private Value(String group, String key, String label, String unit, double start, double min, double max, double step) {
			this.group = group;
			this.key = key;
			this.label = label;
			this.unit = unit;
			this.start = start;
			this.now = start;
			this.min = min;
			this.max = max;
			this.step = step;
			ALL.put(key, this);
		}

		public double get() {
			return now;
		}

		public float f() {
			return (float) now;
		}

		public int ticks() {
			return (int) Math.round(now * 20);
		}

		public boolean on() {
			return now > 0;
		}

		public void set(double v) {
			if (Double.isNaN(v)) return;
			now = Math.max(min, Math.min(max, Math.round(v / step) * step));
		}

		public String text() {
			if (unit.equals("%")) return Math.round(now * 100) + "%";
			if (unit.equals("on")) return now > 0 ? "On" : "Off";
			return (step < 1 ? String.valueOf(Math.round(now * 100) / 100.0) : String.valueOf(Math.round(now))) + (unit.isEmpty() ? "" : " " + unit);
		}
	}

	private static Value v(String group, String key, String label, String unit, double start, double min, double max, double step) {
		return new Value(group, key, label, unit, start, min, max, step);
	}

	// ---- both ----
	/** How hard the water holds a sea creature under: its back never stands out of the sea unless it leaps. */
	public static final Value SINK = v("sea", "sink", "Push under when its back breaks the surface", "blocks/s", 1.2, 0, 6, 0.1);
	// ---- the kraken ----
	public static final Value K_GRAB_RANGE = v("kraken", "krakenGrabRange", "Kraken: reach of its grab", "blocks", 14, 4, 40, 1);
	public static final Value K_TELL = v("kraken", "krakenTell", "Kraken: ink and raised arms before a grab", "s", 1.5, 0.2, 6, 0.1);
	public static final Value K_INK_RADIUS = v("kraken", "krakenInkRadius", "Kraken: ink cloud size", "blocks", 7, 2, 20, 0.5);
	public static final Value K_INK_BLIND = v("kraken", "krakenInkBlind", "Kraken: blind inside its ink", "s", 2, 0, 10, 0.5);
	public static final Value K_PULL = v("kraken", "krakenPull", "Kraken: how fast it drags you under", "blocks/s", 4, 0.5, 20, 0.5);
	public static final Value K_DEPTH = v("kraken", "krakenDepth", "Kraken: how far under it takes you", "blocks", 14, 2, 60, 1);
	public static final Value K_SQUEEZE = v("kraken", "krakenSqueeze", "Kraken: squeeze damage each second", "hp", 2, 0, 20, 0.5);
	public static final Value K_HOLD = v("kraken", "krakenHold", "Kraken: longest hold", "s", 20, 2, 120, 1);
	public static final Value K_CUT = v("kraken", "krakenCut", "Kraken: damage that cuts the arm", "hp", 16, 1, 200, 1);
	public static final Value K_SELF_CUT = v("kraken", "krakenSelfCut", "Kraken: share of the held one's own blows", "%", 0.3, 0, 1, 0.05);
	public static final Value K_COOLDOWN = v("kraken", "krakenCooldown", "Kraken: rest after a grab", "s", 10, 0, 120, 1);
	public static final Value K_CRUSH_BOATS = v("kraken", "krakenCrushBoats", "Kraken: crushes the boat it grabs", "on", 1, 0, 1, 1);
	public static final Value K_SINK = v("kraken", "krakenSink", "Kraken: weight in water (settles on the seabed)", "blocks/s", 0.4, 0, 4, 0.1);
	// ---- the megalodon ----
	public static final Value M_BLOOD_RANGE = v("megalodon", "megaBloodRange", "Megalodon: smells blood from", "blocks", 64, 0, 160, 4);
	public static final Value M_BLOOD_TIME = v("megalodon", "megaBloodTime", "Megalodon: blood stays in the water", "s", 12, 1, 60, 1);
	public static final Value M_FRENZY = v("megalodon", "megaFrenzy", "Megalodon: speed with blood in the water", "x", 1.35, 1, 3, 0.05);
	public static final Value M_CIRCLE_RADIUS = v("megalodon", "megaCircleRadius", "Megalodon: circle size", "blocks", 10, 4, 30, 1);
	public static final Value M_CIRCLE_TIME = v("megalodon", "megaCircleTime", "Megalodon: circling before a charge", "s", 5, 0, 30, 0.5);
	public static final Value M_CIRCLE_SPEED = v("megalodon", "megaCircleSpeed", "Megalodon: circling speed", "blocks/s", 6, 1, 20, 0.5);
	public static final Value M_CHARGE = v("megalodon", "megaCharge", "Megalodon: charge speed", "x", 2.2, 1, 5, 0.1);
	public static final Value M_BREACH_SWIMMER = v("megalodon", "megaBreachSwimmer", "Megalodon: breach at a swimmer on the surface", "%", 0.35, 0, 1, 0.05);
	public static final Value M_BREACH_BOAT = v("megalodon", "megaBreachBoat", "Megalodon: breach at a boat", "%", 1, 0, 1, 0.05);
	public static final Value M_BREACH_DEPTH = v("megalodon", "megaBreachDepth", "Megalodon: dives this far under before a breach", "blocks", 9, 3, 30, 1);
	public static final Value M_BREACH_LIFT = v("megalodon", "megaBreachLift", "Megalodon: breach strength", "blocks/s", 24, 6, 60, 1);
	public static final Value M_BITE_BOATS = v("megalodon", "megaBiteBoats", "Megalodon: bites boats apart", "on", 1, 0, 1, 1);
	public static final Value M_THROW = v("megalodon", "megaThrow", "Megalodon: throws a rider from a bitten boat", "blocks/s", 14, 0, 40, 1);
	public static final Value M_SWIM_SOUND = v("megalodon", "megaSwimSound", "Megalodon: tail sound every", "s", 1.6, 0.3, 10, 0.1);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private SeaSettings() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-sea.json");
	}

	public static void load() {
		try {
			if (!Files.exists(file())) {
				save();
				return;
			}
			JsonObject o = GSON.fromJson(Files.readString(file()), JsonObject.class);
			if (o != null) for (Value v : ALL.values()) if (o.has(v.key)) v.set(o.get(v.key).getAsDouble());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("lanternring-sea.json not read, using the usual numbers: {}", e.toString());
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("_readme", "SEAPOLISH: the kraken's and the megalodon's numbers. /sea in the game lists them; /sea set <name> <value> changes one.");
		for (Value v : ALL.values()) o.addProperty(v.key, Math.round(v.now * 1000) / 1000.0);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o));
		} catch (Exception e) {
			LanternRing.LOGGER.warn("lanternring-sea.json not saved: {}", e.toString());
		}
	}

	/** Sets one by name for everyone on the server and saves; false if there is no such name. */
	public static boolean set(String key, double value) {
		Value v = ALL.get(key);
		if (v == null) return false;
		v.set(value);
		save();
		return true;
	}

	static void init() {
		load();
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("sea")
				.executes(c -> list(c.getSource()))
				.then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					for (Value v : ALL.values()) v.set(v.start);
					save();
					return list(c.getSource());
				}))
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> {
							for (String k : ALL.keySet()) if (k.toLowerCase(java.util.Locale.ROOT).startsWith(b.getRemainingLowerCase())) b.suggest(k);
							return b.buildFuture();
						}).then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
							String k = StringArgumentType.getString(c, "name");
							if (!set(k, DoubleArgumentType.getDouble(c, "value"))) return say(c.getSource(), Component.literal("No such setting; /sea lists them all."));
							Value v = ALL.get(k);
							return say(c.getSource(), Component.literal(v.label + ": " + v.text()));
						}))))));
	}

	/** Every number, a line each; clicking one puts its command in the chat box. */
	private static int list(CommandSourceStack to) {
		String group = "";
		for (Value v : ALL.values()) {
			if (!v.group.equals(group)) {
				group = v.group;
				String g = group;
				to.sendSuccess(() -> Component.literal(g.substring(0, 1).toUpperCase() + g.substring(1)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
			}
			MutableComponent line = Component.literal("  " + v.label + ": ").append(Component.literal(v.text()).withStyle(ChatFormatting.AQUA))
					.setStyle(Style.EMPTY.withClickEvent(new ClickEvent.SuggestCommand("/sea set " + v.key + " "))
							.withHoverEvent(new HoverEvent.ShowText(Component.literal(v.key + " (" + trim(v.min) + " to " + trim(v.max) + ")"))));
			to.sendSuccess(() -> line, false);
		}
		return 1;
	}

	private static String trim(double d) {
		return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
	}

	private static int say(CommandSourceStack to, Component what) {
		to.sendSuccess(() -> what, false);
		return 1;
	}
}
