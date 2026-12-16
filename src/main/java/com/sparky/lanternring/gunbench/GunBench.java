package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;

/** 🔧 GUNBENCH: everything the bench can do to a gun, the same on both sides: the screen does it at once, the server for good. */
public final class GunBench {
	/** What {@link #apply} did: nothing, changed the gun, or (also) the numbers every gun of its kind goes by. */
	public enum Did {
		NOTHING, GUN, SETTINGS
	}

	private GunBench() {
	}

	/**
	 * One change. {@code part:<slot>} a part's id ("" as it came); {@code num:<key>} a number; {@code alone} true or false;
	 * {@code reset} the numbers; {@code strip} every part; {@code save}, {@code load}, {@code delete} a preset by name;
	 * {@code dark} true or false. Only who may edit changes numbers; parts are anyone's.
	 */
	public static Did apply(ItemStack stack, HitSettings settings, boolean may, String what, String value) {
		GunSpec base = Guns.of(stack);
		if (base == null) return Did.NOTHING;
		GunBuild b = GunBuild.of(stack);
		int at = what.indexOf(':');
		String key = at < 0 ? "" : what.substring(at + 1);
		switch (at < 0 ? what : what.substring(0, at)) {
			case "part" -> {
				if (!GunParts.allowed(base.id, key, value)) return Did.NOTHING;
				put(stack, base, settings, b.with(key, value.isEmpty() ? null : value), key.equals("mag"));
				return Did.GUN;
			}
			case "look" -> {
				// 🧪 GUNLAB: its camo or which model version it is drawn as; anyone's, like parts.
				if (!GunLooks.allowed(base.id, key, value)) return Did.NOTHING;
				Map<String, String> m = new HashMap<>(b.parts());
				if (value.isEmpty()) m.remove(key);
				else m.put(key, value);
				new GunBuild(m, b.alone(), b.nums(), b.name(), b.dark()).put(stack);
				return Did.GUN;
			}
			case "strip" -> {
				put(stack, base, settings, new GunBuild(looks(b), b.alone(), b.nums(), "", b.dark()), true);
				return Did.GUN;
			}
			case "dark" -> {
				b.dark(value.equals("true")).put(stack);
				return Did.GUN;
			}
			case "num" -> {
				GunNum n = GunNum.byKey(key);
				if (!may || n == null) return Did.NOTHING;
				double v;
				try {
					v = Double.parseDouble(value);
				} catch (NumberFormatException e) {
					return Did.NOTHING;
				}
				if (!Double.isFinite(v)) return Did.NOTHING;
				v = n.clean(v);
				if (n == GunNum.MODE && !HitSettings.allows(GunTuner.bare(base, b, settings), (int) v)) return Did.NOTHING;
				if (!b.alone()) {
					settings.put(base.id, n, v);
					if (n == GunNum.MAGAZINE) fill(stack, settings);
					return Did.SETTINGS;
				}
				Map<String, Double> m = new HashMap<>(b.nums());
				if (Math.abs(v - n.get(GunTuner.fresh(base))) < 1e-6) m.remove(n.key);
				else m.put(n.key, v);
				put(stack, base, settings, b.numbers(true, m), n == GunNum.MAGAZINE);
				return Did.GUN;
			}
			case "alone" -> {
				if (!may) return Did.NOTHING;
				boolean on = value.equals("true");
				if (on == b.alone()) return Did.NOTHING;
				put(stack, base, settings, b.numbers(on, on ? differs(base, GunTuner.bare(base, b, settings)) : Map.of()), true);
				return Did.GUN;
			}
			case "reset" -> {
				if (!may) return Did.NOTHING;
				if (b.alone()) {
					put(stack, base, settings, b.numbers(true, Map.of()), true);
					return Did.GUN;
				}
				settings.resetFeel(base.id);
				fill(stack, settings);
				return Did.SETTINGS;
			}
			case "save" -> {
				String name = value.strip();
				if (!may || name.isEmpty() || name.length() > HitSettings.NAME) return Did.NOTHING;
				// A preset always carries every number with it, so it feels the same whatever the others are set to later.
				settings.preset(base.id, name, new GunBuild(b.parts(), true, differs(base, GunTuner.bare(base, b, settings)), name, false));
				if (!settings.presets(base.id).containsKey(name)) return Did.NOTHING;
				b.named(name).put(stack);
				return Did.SETTINGS;
			}
			case "load" -> {
				GunBuild p = settings.presets(base.id).get(value);
				if (p == null) return Did.NOTHING;
				put(stack, base, settings, p.dark(b.dark()), true);
				return Did.GUN;
			}
			case "delete" -> {
				if (!may || !settings.presets(base.id).containsKey(value)) return Did.NOTHING;
				settings.preset(base.id, value, null);
				return Did.SETTINGS;
			}
			default -> {
				return Did.NOTHING;
			}
		}
	}

	/** 🧪 GUNLAB: its camo and model version stay on when the parts come off. */
	private static Map<String, String> looks(GunBuild b) {
		Map<String, String> m = new HashMap<>();
		for (String k : new String[] {GunLooks.CAMO, GunLooks.MODEL}) if (b.parts().containsKey(k)) m.put(k, b.parts().get(k));
		return m;
	}

	/** What a gun's numbers have that its start numbers have not. */
	private static Map<String, Double> differs(GunSpec base, GunSpec now) {
		GunSpec fresh = GunTuner.fresh(base);
		Map<String, Double> m = new HashMap<>();
		for (GunNum n : GunNum.values()) if (Math.abs(n.get(now) - n.get(fresh)) > 1e-6) m.put(n.key, n.get(now));
		return m;
	}

	private static void put(ItemStack stack, GunSpec base, HitSettings settings, GunBuild b, boolean fill) {
		b.put(stack);
		if (fill) fill(stack, settings);
	}

	/** Another magazine: it comes full. */
	private static void fill(ItemStack stack, HitSettings settings) {
		GunSpec s = GunTuner.of(stack, settings);
		stack.set(ModComponents.ROUNDS, s.magazine(stack.getOrDefault(ModComponents.UPGRADED, false)));
	}
}
