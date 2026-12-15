package com.sparky.lanternring.client.modview;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.client.wound.HitboxScreen;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunNum;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * 🗺 MODVIEW: the facts beside the model, by what it is. An item: its card (what its tooltip says) and how much is left of it;
 * a ring: its power, charge, mode and how many uses that leaves; a gun: its numbers as the gun bench has them; a mob: health,
 * armour, blow, speed, what it does and what it drops; a block: how hard it is, what light it gives and has, what breaks it and
 * what it drops. Drops are rolled by the world's own loot tables, so they come only where this game runs the world.
 */
public final class Facts {
	/** One line: a name and its value, or (with no name) words over as many lines as they need. */
	public record Line(Component label, Component value, int colour) {
		static Line of(String key, Component value) {
			return new Line(say("fact." + key), value, WHITE);
		}

		static Line of(String key, Component value, int colour) {
			return new Line(say("fact." + key), value, colour);
		}

		static Line words(Component text, int colour) {
			return new Line(null, text, colour);
		}

		static Line head(String key) {
			return new Line(say("head." + key), null, HEAD);
		}

		public boolean words() {
			return label == null;
		}

		public boolean head() {
			return value == null;
		}
	}

	static final int WHITE = 0xFFF2F2F2, GREY = 0xFFA6A6A6, GREEN = 0xFF55FF77, AMBER = 0xFFFFC04A, RED = 0xFFFF6A5A, HEAD = 0xFF8FE3A3;
	/** How many times the drops are rolled to say how many and how often. */
	static final int ROLLS = 200;
	/** Drops once rolled, by what they are of; a fresh look at the same thing uses them again. */
	private static final Map<String, List<Line>> DROPS = new HashMap<>();

	private Facts() {
	}

	static Component say(String key, Object... with) {
		return Component.translatable("modview.lanternring." + key, with);
	}

	/** What kind it is, in a word, under its name. */
	public static Component kind(Subject s) {
		return switch (s.kind()) {
			case MOB -> mobKind(s.entity());
			case BLOCK -> say("kind.block");
			case RING -> say(s.dropped() ? "kind.ring.dropped" : "kind.ring");
			case GUN -> say(s.dropped() ? "kind.gun.dropped" : "kind.gun");
			case ITEM -> say(s.dropped() ? "kind.item.dropped" : "kind.item");
			case THING -> say("kind.thing");
		};
	}

	public static List<Line> of(Subject s, Motion motion) {
		Minecraft mc = Minecraft.getInstance();
		List<Line> out = new ArrayList<>();
		switch (s.kind()) {
			case RING -> ring(out, s.stack(), motion);
			case GUN -> gun(out, s.stack());
			case MOB -> mob(out, mc, (LivingEntity) s.entity());
			case BLOCK -> block(out, mc, s.pos(), s.block());
			case THING -> thing(out, s.entity());
			case ITEM -> {
			}
		}
		if (s.kind() == Subject.Kind.ITEM || s.kind() == Subject.Kind.GUN) item(out, mc, s.stack(), s.kind() == Subject.Kind.ITEM);
		if (s.entity() instanceof ItemEntity e) {
			out.add(Line.head("ground"));
			if (e.getItem().getCount() > 1) out.add(Line.of("count", Component.literal(String.valueOf(e.getItem().getCount()))));
			// An item on the ground is gone after five minutes (6000 ticks) unless it never goes.
			int left = 6000 - e.getAge();
			out.add(Line.of("despawn", e.getAge() < -1000 || left <= 0 ? say("never") : say("seconds", left / 20), left < 600 && left > 0 ? AMBER : WHITE));
		}
		return out;
	}

	/* ---------------- a ring ---------------- */

	private static void ring(List<Line> out, ItemStack stack, Motion motion) {
		Corps corps = Corps.of(stack);
		RingMode mode = PowerRingItem.getMode(stack);
		int charge = PowerRingItem.getCharge(stack), percent = Math.round(100f * charge / PowerRingItem.MAX_CHARGE);
		out.add(Line.of("power", say("power.is", Component.translatable("corps.lanternring." + corps.getSerializedName()), corps.emotion()), 0xFF000000 | corps.rgb));
		out.add(Line.of("lit", say(motion.powered() ? "lit.on" : "lit.off"), motion.powered() ? GREEN : GREY));
		out.add(Line.of("charge", say("percent", percent), percent > 25 ? GREEN : percent > 10 ? AMBER : RED));
		out.add(Line.of("mode", corps.modeName(mode)));
		if (mode.cost > 0) {
			out.add(Line.of("cost", say("percent.tenth", number(mode.cost / 10.0))));
			out.add(Line.of("uses", Component.literal(String.valueOf(charge / mode.cost)), charge / mode.cost > 3 ? WHITE : AMBER));
		} else out.add(Line.of("cost", say("free")));
		out.add(Line.of("flight", say(PowerRingItem.isFlightOn(stack) ? "yes" : "no")));
		if (PowerRingItem.overcharge(stack) > 0) out.add(Line.of("overcharge", say("percent", Math.round(100f * PowerRingItem.overcharge(stack) / PowerRingItem.MAX_CHARGE)), AMBER));
		if (PowerRingItem.hopeReserve(stack) > 0) out.add(Line.of("hope", say("percent", Math.round(100f * PowerRingItem.hopeReserve(stack) / PowerRingItem.MAX_CHARGE)), 0xFF66B8FF));
		out.add(Line.words(corps.modeDescription(mode), GREY));
	}

	/* ---------------- a gun ---------------- */

	/** The numbers worth seeing first, in the gun bench's own words and units. */
	private static final List<GunNum> GUN_NUMS = List.of(GunNum.DAMAGE, GunNum.DAMAGE_FAR, GunNum.HEADSHOT, GunNum.RPM, GunNum.MODE, GunNum.MAGAZINE, GunNum.RESERVE,
			GunNum.RELOAD, GunNum.KICK, GunNum.SPREAD_HIP, GunNum.SPREAD_AIM, GunNum.ZOOM, GunNum.SPEED, GunNum.PIERCE, GunNum.FALL_TO);

	private static void gun(List<Line> out, ItemStack stack) {
		GunSpec s = GunTuner.of(stack, HitClient.settings);
		if (s == null) return;
		out.add(Line.head("numbers"));
		for (GunNum n : GUN_NUMS) {
			double v = n.get(s);
			Component value = n == GunNum.MODE ? Component.translatable("hitbox.lanternring.mode." + HitSettings.MODES[Math.clamp((int) v, 0, HitSettings.MODES.length - 1)])
					: Component.translatable("bench.lanternring.unit." + n.key, number(v));
			out.add(new Line(Component.translatable("bench.lanternring.num." + n.key), value, WHITE));
		}
		GunBuild b = GunBuild.of(stack);
		Map<String, String> parts = new LinkedHashMap<>();
		b.parts().forEach((slot, id) -> {
			if (!id.isEmpty() && !id.equals(GunBuild.OFF)) parts.put(slot, id);
		});
		out.add(Line.head("parts"));
		if (parts.isEmpty()) out.add(Line.words(say("parts.none"), GREY));
		parts.forEach((slot, id) -> out.add(new Line(Component.translatable("bench.lanternring.slot." + slot), Component.translatable("bench.lanternring.part." + id), GREEN)));
		if (!b.name().isEmpty()) out.add(Line.of("preset", Component.literal(b.name())));
	}

	/* ---------------- any item ---------------- */

	private static void item(List<Line> out, Minecraft mc, ItemStack stack, boolean card) {
		if (stack.isEmpty()) return;
		out.add(Line.head("item"));
		out.add(Line.of("stack", Component.literal(String.valueOf(stack.getMaxStackSize()))));
		if (stack.isDamageableItem()) {
			int left = stack.getMaxDamage() - stack.getDamageValue();
			out.add(Line.of("durability", say("of", left, stack.getMaxDamage()), left * 4 < stack.getMaxDamage() ? AMBER : WHITE));
		}
		out.add(Line.of("rarity", say("rarity." + stack.getRarity().name().toLowerCase(Locale.ROOT))));
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		out.add(Line.of("from", say(id.getNamespace().equals("minecraft") ? "from.minecraft" : id.getNamespace().equals("lanternring") ? "from.mod" : "from.other", id.getNamespace())));
		if (!card) return;
		// Its card: what its tooltip says, past its name.
		List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
		boolean first = true;
		for (int i = 1; i < lines.size(); i++) {
			if (lines.get(i).getString().isBlank()) continue;
			if (first) out.add(Line.head("card"));
			first = false;
			out.add(Line.words(lines.get(i), GREY));
		}
	}

	/* ---------------- a mob ---------------- */

	private static Component mobKind(Entity e) {
		String k = e instanceof Player ? "player" : e instanceof Enemy ? "hostile" : e instanceof NeutralMob ? "neutral" : "category." + e.getType().getCategory().getName();
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return id.getNamespace().equals("lanternring") ? say("kind.mod", say("kind." + k)) : say("kind." + k);
	}

	/** What a mob does, in a line: its own, or what any mob of its kind does. */
	public static Component does(Entity e) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		String own = "modview.lanternring.does." + id.getNamespace() + "." + id.getPath();
		if (net.minecraft.locale.Language.getInstance().has(own)) return Component.translatable(own);
		String k = e instanceof Enemy ? "hostile" : e instanceof NeutralMob ? "neutral" : "category." + e.getType().getCategory().getName();
		return net.minecraft.locale.Language.getInstance().has("modview.lanternring.does." + k) ? say("does." + k) : say("does.other");
	}

	private static void mob(List<Line> out, Minecraft mc, LivingEntity e) {
		float hp = e.getHealth(), max = e.getMaxHealth();
		out.add(Line.of("health", say("health.is", number(hp), number(max), number(max / 2)), hp < max / 3 ? RED : hp < max ? AMBER : GREEN));
		if (e.getArmorValue() > 0) out.add(Line.of("armour", Component.literal(String.valueOf(e.getArmorValue()))));
		if (e.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
			double hit = e.getAttributeValue(Attributes.ATTACK_DAMAGE);
			if (hit > 0) out.add(Line.of("attack", say("hearts", number(hit), number(hit / 2))));
		}
		// The mod's own mobs move by their own rules (the mammoth's walk clip), so only the game's own get a speed.
		if (e.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED) && !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("lanternring")) {
			// A player's 0.1 is a walk of 4.3 blocks a second. A mob's move control pushes it as hard as it is fast as well
			// (Mob.setSpeed sets its forward push too), so its walk grows with the square: a zombie's 0.23 is about 2.3.
			double a = e.getAttributeValue(Attributes.MOVEMENT_SPEED);
			out.add(Line.of("speed", say("blocks.second", number(e instanceof Player ? a * 43.17 : a * a * 44.05))));
		}
		out.add(Line.of("size", say("size.is", number(e.getBbWidth()), number(e.getBbHeight()))));
		out.add(Line.head("does"));
		out.add(Line.words(does(e), GREY));
		out.add(Line.head("drops"));
		drops(out, mc, "e:" + e.getId(), (server, level, me) -> {
			Entity there = level.getEntity(e.getId());
			if (!(there instanceof LivingEntity live)) return null;
			var key = live.getLootTable();
			if (key.isEmpty()) return List.of();
			LootTable table = server.reloadableRegistries().getLootTable(key.get());
			List<List<ItemStack>> rolls = new ArrayList<>();
			for (int i = 0; i < ROLLS; i++) {
				LootParams.Builder p = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, live).withParameter(LootContextParams.ORIGIN, live.position())
						.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(me));
				p.withOptionalParameter(LootContextParams.ATTACKING_ENTITY, me).withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, me)
						.withOptionalParameter(LootContextParams.LAST_DAMAGE_PLAYER, me).withLuck(me.getLuck());
				rolls.add(table.getRandomItems(p.create(LootContextParamSets.ENTITY)));
			}
			return rolls;
		});
	}

	/* ---------------- a block ---------------- */

	private static void block(List<Line> out, Minecraft mc, BlockPos pos, BlockState state) {
		Level level = mc.level;
		float hard = state.getDestroySpeed(level, pos);
		out.add(Line.of("hardness", hard < 0 ? say("unbreakable") : Component.literal(number(hard)), hard < 0 ? AMBER : WHITE));
		out.add(Line.of("blast", Component.literal(number(state.getBlock().getExplosionResistance()))));
		int light = state.getLightEmission();
		out.add(Line.of("gives_light", light > 0 ? say("of", light, 15) : say("none"), light > 0 ? AMBER : WHITE));
		BlockPos air = pos.above();
		out.add(Line.of("light_here", say("light.is", level.getBrightness(LightLayer.BLOCK, air), level.getBrightness(LightLayer.SKY, air))));
		String tool = state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? "pickaxe" : state.is(BlockTags.MINEABLE_WITH_AXE) ? "axe" : state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? "shovel"
				: state.is(BlockTags.MINEABLE_WITH_HOE) ? "hoe" : "hand";
		out.add(Line.of("tool", say("tool." + tool)));
		out.add(Line.of("needs_tool", say(state.requiresCorrectToolForDrops() ? "yes" : "no")));
		if (Math.abs(state.getBlock().getFriction() - 0.6f) > 0.01f) out.add(Line.of("slippery", Component.literal(number(state.getBlock().getFriction()))));
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		out.add(Line.of("from", say(id.getNamespace().equals("minecraft") ? "from.minecraft" : id.getNamespace().equals("lanternring") ? "from.mod" : "from.other", id.getNamespace())));
		out.add(Line.head("drops.block"));
		drops(out, mc, "b:" + pos.asLong() + ":" + state + ":" + BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()), (server, sl, me) -> {
			BlockState there = sl.getBlockState(pos);
			if (there.isAir()) return null;
			List<List<ItemStack>> rolls = new ArrayList<>();
			for (int i = 0; i < ROLLS / 4; i++) {
				LootParams.Builder p = new LootParams.Builder(sl).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos)).withParameter(LootContextParams.TOOL, me.getMainHandItem());
				p.withOptionalParameter(LootContextParams.THIS_ENTITY, me).withOptionalParameter(LootContextParams.BLOCK_ENTITY, sl.getBlockEntity(pos));
				rolls.add(there.getDrops(p));
			}
			return rolls;
		});
	}

	private static void thing(List<Line> out, Entity e) {
		out.add(Line.of("size", say("size.is", number(e.getBbWidth()), number(e.getBbHeight()))));
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		out.add(Line.of("from", say(id.getNamespace().equals("minecraft") ? "from.minecraft" : id.getNamespace().equals("lanternring") ? "from.mod" : "from.other", id.getNamespace())));
	}

	/* ---------------- drops, rolled where the world runs ---------------- */

	interface Roll {
		/** Every roll's items; null when the thing is gone. Runs on the server's thread. */
		List<List<ItemStack>> roll(MinecraftServer server, ServerLevel level, ServerPlayer me);
	}

	private static void drops(List<Line> out, Minecraft mc, String key, Roll roll) {
		List<Line> known = DROPS.get(key);
		if (known != null) {
			out.addAll(known);
			return;
		}
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null) {
			out.add(Line.words(say("drops.away"), GREY));
			return;
		}
		out.add(Line.words(say("drops.rolling"), GREY));
		DROPS.put(key, List.of(Line.words(say("drops.rolling"), GREY)));
		ResourceKey<Level> dim = mc.level.dimension();
		UUID me = mc.player.getUUID();
		server.execute(() -> {
			List<Line> lines;
			try {
				ServerLevel level = server.getLevel(dim);
				ServerPlayer p = server.getPlayerList().getPlayer(me);
				List<List<ItemStack>> rolls = level == null || p == null ? null : roll.roll(server, level, p);
				lines = rolls == null ? List.of(Line.words(say("drops.gone"), GREY)) : summed(rolls);
			} catch (RuntimeException ex) {
				lines = List.of(Line.words(say("drops.unknown"), GREY));
			}
			List<Line> done = lines;
			mc.execute(() -> DROPS.put(key, done));
		});
	}

	/** Each item it drops: how many at most and at least when it drops, and how often. */
	private static List<Line> summed(List<List<ItemStack>> rolls) {
		Map<Item, int[]> seen = new LinkedHashMap<>();
		Map<Item, ItemStack> look = new HashMap<>();
		for (List<ItemStack> roll : rolls) {
			Map<Item, Integer> once = new LinkedHashMap<>();
			for (ItemStack s : roll) {
				if (s.isEmpty()) continue;
				once.merge(s.getItem(), s.getCount(), Integer::sum);
				look.putIfAbsent(s.getItem(), s);
			}
			for (var e : once.entrySet()) {
				int[] m = seen.computeIfAbsent(e.getKey(), k -> new int[] {Integer.MAX_VALUE, 0, 0});
				m[0] = Math.min(m[0], e.getValue());
				m[1] = Math.max(m[1], e.getValue());
				m[2]++;
			}
		}
		List<Line> out = new ArrayList<>();
		if (seen.isEmpty()) out.add(Line.words(say("drops.none"), GREY));
		for (var e : seen.entrySet()) {
			int[] m = e.getValue();
			Component many = m[0] == m[1] ? Component.literal(String.valueOf(m[0])) : say("range", m[0], m[1]);
			int percent = Math.round(100f * m[2] / rolls.size());
			Component value = percent >= 99 ? many : say("often", many, Math.max(1, percent));
			out.add(new Line(look.get(e.getKey()).getHoverName(), value, percent >= 99 ? WHITE : percent >= 25 ? GREY : AMBER));
		}
		return out;
	}

	/** Drops not yet rolled, for a test. */
	public static boolean rolling() {
		return DROPS.values().stream().anyMatch(l -> l.size() == 1 && l.get(0).words() && l.get(0).value().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
				&& t.getKey().equals("modview.lanternring.drops.rolling"));
	}

	/** A number as you would say it: no more places than it needs. */
	static String number(double v) {
		String s = String.format(Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
		return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
	}
}
