package com.sparky.lanternring.zombies.kino;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 🧟 ZOMBIEPOI: every round-based place, by name. A plan is drawn once, the first time it is wanted (a command, a test, or the
 * first chunk of one growing in the world), and kept.
 */
public final class ZmPlaces {
	private static final Map<String, Supplier<ZmPlan>> MAKE = new LinkedHashMap<>();
	private static final Map<String, ZmPlan> MADE = new java.util.concurrent.ConcurrentHashMap<>();

	static {
		MAKE.put("kino", KinoPlan::new);
		MAKE.put("playhouse", PlayhousePlan::new);
		MAKE.put("thornhold", ThornholdPlan::new);
		MAKE.put("shearline", ShearlinePlan::new);
	}

	private ZmPlaces() {
	}

	/** The places that grow in the world on their own (the theatre is only raised by command). */
	public static final List<String> WORLD = List.of("playhouse", "thornhold", "shearline");

	public static ZmPlan plan(String id) {
		ZmPlan p = MADE.get(id);
		if (p != null) return p;
		synchronized (ZmPlaces.class) {
			p = MADE.get(id);
			if (p == null) {
				Supplier<ZmPlan> m = MAKE.get(id);
				if (m == null) throw new IllegalArgumentException("no place " + id);
				p = m.get();
				MADE.put(id, p);
			}
			return p;
		}
	}

	public static List<String> ids() {
		return List.copyOf(MAKE.keySet());
	}

	public static List<ZmPlan> all() {
		return MAKE.keySet().stream().map(ZmPlaces::plan).toList();
	}
}
