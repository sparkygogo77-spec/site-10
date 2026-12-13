package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.zombies.GunSpec;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ToDoubleFunction;

/** 🔧 GUNBENCH: every number of a gun J has under his hand: what it is called, how far it goes and where it sits in a {@link GunSpec}. */
public enum GunNum {
	// how it kicks
	KICK("kick", Group.KICK, 0, 25, 0.1, s -> s.kick_deg, (s, v) -> s.kick_deg = v),
	PUSH("push", Group.KICK, 0, 0.4, 0.005, s -> s.push, (s, v) -> s.push = v),
	SETTLE("settle", Group.KICK, 0.08, 2, 0.01, s -> s.settle, (s, v) -> s.settle = v),
	BOUNCE("bounce", Group.KICK, 0, 0.6, 0.01, s -> s.bounce, (s, v) -> s.bounce = v),
	SIDE("side", Group.KICK, 0, 2, 0.05, s -> s.side, (s, v) -> s.side = v),
	VIEW("view", Group.KICK, 0, 6, 0.05, s -> s.view, (s, v) -> s.view = v),
	CLIMB("climb", Group.KICK, 0, 3, 0.02, s -> s.climb, (s, v) -> s.climb = v),
	// how it aims
	SPREAD_HIP("spread_hip", Group.AIM, 0, 10, 0.05, s -> s.spread_hip, (s, v) -> s.spread_hip = v),
	SPREAD_AIM("spread_aim", Group.AIM, 0, 5, 0.01, s -> s.spread_aim, (s, v) -> s.spread_aim = v),
	SPREAD_GROW("spread_grow", Group.AIM, 0, 4, 0.02, s -> s.spread_grow, (s, v) -> s.spread_grow = v),
	ZOOM("zoom", Group.AIM, 1, 12, 0.05, s -> s.zoom, (s, v) -> s.zoom = v),
	AIM_TIME("aim_time", Group.AIM, 0.05, 1.5, 0.01, s -> s.aim_s, (s, v) -> s.aim_s = v),
	SWAY("sway", Group.AIM, 0, 3, 0.05, s -> s.sway, (s, v) -> s.sway = v),
	// how it fires
	RPM("rpm", Group.FIRE, 20, 1200, 1, s -> s.rpm_max, (s, v) -> s.rpm_max = v),
	MODE("mode", Group.FIRE, 0, 2, 1, s -> s.mode, (s, v) -> s.mode = (int) v),
	BURST("burst", Group.FIRE, 2, 8, 1, s -> s.burst, (s, v) -> s.burst = (int) Math.round(v)),
	MAGAZINE("magazine", Group.FIRE, 1, 200, 1, s -> s.magazine, (s, v) -> s.magazine = Math.max(1, Math.round(v))),
	RESERVE("reserve", Group.FIRE, 0, 900, 1, s -> s.reserve, (s, v) -> s.reserve = Math.round(v)),
	RELOAD("reload", Group.FIRE, 0.2, 8, 0.05, s -> s.reload_s, (s, v) -> s.reload_s = v),
	RELOAD_EMPTY("reload_empty", Group.FIRE, 0.2, 8, 0.05, s -> s.reload_empty_s, (s, v) -> s.reload_empty_s = v),
	// what the round does
	DAMAGE("damage", Group.ROUND, 1, 2000, 1, s -> s.damage, (s, v) -> s.damage = v),
	DAMAGE_FAR("damage_far", Group.ROUND, 1, 2000, 1, s -> s.damage_min, (s, v) -> s.damage_min = v),
	FALL_FROM("fall_from", Group.ROUND, 0, 200, 1, s -> s.falloff_start_blocks, (s, v) -> s.falloff_start_blocks = v),
	FALL_TO("fall_to", Group.ROUND, 1, 220, 1, s -> s.falloff_end_blocks, (s, v) -> s.falloff_end_blocks = v),
	HEADSHOT("headshot", Group.ROUND, 1, 10, 0.1, s -> s.headshot_x, (s, v) -> s.headshot_x = v),
	SPEED("speed", Group.ROUND, 40, 1200, 1, s -> s.speed, (s, v) -> s.speed = v),
	DROP("drop", Group.ROUND, 0, 8, 0.05, s -> s.drop, (s, v) -> s.drop = v),
	PUNCH("punch", Group.ROUND, 0.1, 8, 0.05, s -> s.punch, (s, v) -> s.punch = v),
	PIERCE("pierce", Group.ROUND, 1, 12, 1, s -> s.pierce, (s, v) -> s.pierce = (int) Math.round(v)),
	// what is heard and seen
	LOUD("loud", Group.SOUND, 0.05, 1.5, 0.01, s -> s.sound_volume, (s, v) -> s.sound_volume = v),
	PITCH("pitch", Group.SOUND, 0.5, 2, 0.01, s -> s.pitch, (s, v) -> s.pitch = v),
	HEARD("heard", Group.SOUND, 0, 160, 1, s -> s.sound_range_blocks, (s, v) -> s.sound_range_blocks = v),
	FLASH("flash", Group.SOUND, 0, 3, 0.05, s -> s.flash, (s, v) -> s.flash = v),
	SMOKE("smoke", Group.SOUND, 0, 3, 0.05, s -> s.smoke, (s, v) -> s.smoke = v),
	LIGHT_REACH("light_reach", Group.SOUND, 4, 64, 1, s -> s.light_reach, (s, v) -> s.light_reach = v),
	LIGHT_WIDE("light_wide", Group.SOUND, 5, 100, 1, s -> s.light_wide, (s, v) -> s.light_wide = v),
	LASER_REACH("laser_reach", Group.SOUND, 4, 128, 1, s -> s.laser_reach, (s, v) -> s.laser_reach = v);

	public enum Group {
		KICK, AIM, FIRE, ROUND, SOUND;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		public java.util.List<GunNum> nums() {
			return java.util.Arrays.stream(GunNum.values()).filter(n -> n.group == this).toList();
		}
	}

	public final String key;
	public final Group group;
	public final double least, most, step;
	private final ToDoubleFunction<GunSpec> get;
	private final ObjDoubleConsumer<GunSpec> set;

	GunNum(String key, Group group, double least, double most, double step, ToDoubleFunction<GunSpec> get, ObjDoubleConsumer<GunSpec> set) {
		this.key = key;
		this.group = group;
		this.least = least;
		this.most = most;
		this.step = step;
		this.get = get;
		this.set = set;
	}

	public double get(GunSpec s) {
		return get.applyAsDouble(s);
	}

	public void set(GunSpec s, double v) {
		if (Double.isFinite(v)) set.accept(s, clean(v));
	}

	/** Inside what this number allows, on one of its steps. */
	public double clean(double v) {
		if (!Double.isFinite(v)) return least;
		v = Math.max(least, Math.min(most, v));
		return Math.round(Math.round(v / step) * step * 1000) / 1000.0;
	}

	/** Where a value sits on its slider, 0 to 1: the small values get more of the room. */
	public double place(double v) {
		return Math.sqrt(Math.max(0, Math.min(1, (v - least) / (most - least))));
	}

	public double at(double place) {
		return clean(least + (most - least) * place * place);
	}

	public static GunNum byKey(String key) {
		for (GunNum n : values()) if (n.key.equals(key)) return n;
		return null;
	}
}
