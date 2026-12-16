package com.sparky.lanternring.body;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/**
 * 🩸 BODIES: everything in this package started at once, and {@code /bodies}: {@code on|off} (bodies stay), {@code hordes
 * on|off} (the dead everywhere), {@code clear} (every body that stays is gone), {@code sheet} (every creature's body, hide,
 * weight, speed, weak points, digging, food and mind written to {@code lanternring/mob-sheet.json} for the Builder).
 */
public final class Bodies {
	private Bodies() {
	}

	public static void register() {
		Corpses.register();
		BodyHits.register();
		Balance.register();
		Skinning.register();
		SwordCatch.register();
		Hordes.register();
		CommandRegistrationCallback.EVENT.register((d, r, env) -> d.register(Commands.literal("bodies").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("on").executes(c -> stay(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> stay(c.getSource(), false)))
				.then(Commands.literal("hordes").then(Commands.literal("on").executes(c -> hordes(c.getSource(), true))).then(Commands.literal("off").executes(c -> hordes(c.getSource(), false))))
				.then(Commands.literal("clear").executes(c -> clear(c.getSource())))
				.then(Commands.literal("sheet").executes(c -> sheet(c.getSource())))));
	}

	private static int stay(CommandSourceStack s, boolean on) {
		Corpses.enabled = on;
		s.sendSuccess(() -> Component.literal("Bodies stay: " + (on ? "on" : "off")), true);
		return 1;
	}

	private static int hordes(CommandSourceStack s, boolean on) {
		Hordes.enabled = on;
		s.sendSuccess(() -> Component.literal("The dead everywhere: " + (on ? "on" : "off")), true);
		return 1;
	}

	private static int clear(CommandSourceStack s) {
		int n = 0;
		for (ServerLevel level : s.getServer().getAllLevels()) for (Entity e : level.getAllEntities()) if (Corpses.is(e)) {
			e.discard();
			n++;
		}
		int gone = n;
		s.sendSuccess(() -> Component.literal(gone + " bodies cleared"), true);
		return n;
	}

	private static int sheet(CommandSourceStack s) {
		try {
			Path to = s.getServer().getServerDirectory().resolve("lanternring").resolve("mob-sheet.json");
			int n = write(s.getLevel(), to);
			s.sendSuccess(() -> Component.literal(n + " creatures written to " + to), false);
			return n;
		} catch (Exception e) {
			s.sendFailure(Component.literal("Not written: " + e));
			return 0;
		}
	}

	/** Every living creature the game and the mod have, as the Builder reads it. Returns how many. */
	public static int write(ServerLevel level, Path to) throws java.io.IOException {
		JsonObject root = new JsonObject();
		root.addProperty("_readme", "🩸 BODIES mob sheet: one row per creature. creature: what creatures.json says (plan, hide a round must beat, flinch, stuff, blood, brain). traits: mob_traits.json (weight kg, speed blocks/s, armour, turns, weak parts, burrows, eats, thinks, leather per skinning stage; written=false when weighed by size). hearts: what a 1911 round up close takes at each part. Written by /bodies sheet.");
		JsonObject all = new JsonObject();
		int n = 0;
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			Entity made;
			try {
				made = type.create(level, EntitySpawnReason.COMMAND);
			} catch (Exception e) {
				continue;
			}
			if (!(made instanceof LivingEntity e)) {
				if (made != null) made.discard();
				continue;
			}
			all.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), row(e));
			e.discard();
			n++;
		}
		root.add("creatures", all);
		Files.createDirectories(to.getParent());
		Files.writeString(to, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root), StandardCharsets.UTF_8);
		return n;
	}

	static JsonObject row(LivingEntity e) {
		JsonObject o = new JsonObject();
		Creatures.Creature c = Creatures.of(e);
		JsonObject cr = new JsonObject();
		cr.addProperty("plan", c.plan().name().toLowerCase(java.util.Locale.ROOT));
		cr.addProperty("hide", c.hide());
		cr.addProperty("flinch", c.flinch());
		cr.addProperty("stuff", c.stuff().name().toLowerCase(java.util.Locale.ROOT));
		cr.addProperty("blood", c.bleeds() ? String.format("%06X", c.blood()) : "none");
		cr.addProperty("brain", c.brain());
		cr.addProperty("known", Creatures.known(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
		o.add("creature", cr);
		MobTraits.Traits t = MobTraits.of(e);
		JsonObject tr = new JsonObject();
		tr.addProperty("weight", t.weight());
		tr.addProperty("speed", t.speed());
		tr.addProperty("armour", t.armour());
		tr.addProperty("turns", t.turns());
		JsonArray weak = new JsonArray();
		t.weak().forEach(weak::add);
		tr.add("weak", weak);
		tr.addProperty("burrows", t.burrows());
		tr.addProperty("eats", t.eats());
		tr.addProperty("thinks", t.thinks());
		JsonArray leather = new JsonArray();
		for (int l : t.leather()) leather.add(l);
		tr.add("leather", leather);
		tr.addProperty("written", t.written());
		o.add("traits", tr);
		HitProfile p = HitSettings.SERVER.of(e);
		JsonObject hearts = new JsonObject();
		for (BodyPart part : BodyPart.ALL) if (p.hearts(part) > 0) hearts.addProperty(part.key(), p.hearts(part));
		o.add("hearts", hearts);
		o.addProperty("kind", HitSettings.kind(e).key());
		o.addProperty("brain", p.brain == null ? "none" : p.brain.key());
		o.addProperty("health", e.getMaxHealth());
		o.addProperty("keepsBody", Corpses.keeps(e));
		o.addProperty("skinnable", Skinning.hides(e));
		return o;
	}
}
