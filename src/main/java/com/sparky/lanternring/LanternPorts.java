package com.sparky.lanternring;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where on each lantern model the ring meets the port: {x, y, z} in the model's Blockbench px (front = -z), read by
 * the first-person lantern looks (LanternFirstPerson.Look) and checked against the models by a gametest with no
 * window. 🏮 PORTFIT (7 Dec 2026) cast a ray through every port into its .bbmodel: 11 of 13 sat on the face; two
 * were moved here (GAMEANIMMAP3):
 * <ul>
 * <li>red_battery: was z -13.5, the front of the stone cover that crumbles away; the lit port behind it
 * (glow_port_2387) is at -11.5, so the ring stopped 2 px short once the cover was gone.
 * <li>blue_lantern: was z -7.0, 1.5 px inside the domed emblem glow (glow_emblem_29, front at -8.5): the ring sank
 * into the emblem. Now it sits on the dome.
 * </ul>
 */
public final class LanternPorts {
	public static final Map<String, float[]> PORTS = new LinkedHashMap<>();

	static {
		PORTS.put("power_lantern", new float[] {0f, 8f, -5.55f});
		PORTS.put("dark_lantern", new float[] {0f, 11f, -5.0f});
		PORTS.put("classic_lantern", new float[] {0f, 9.5f, -7.05f});
		PORTS.put("red_lantern", new float[] {0f, 11f, -7.05f});
		PORTS.put("red_battery", new float[] {0f, 24f, -11.5f});
		PORTS.put("blue_lantern", new float[] {0f, 11.4f, -8.5f});
		PORTS.put("yellow_lantern", new float[] {0f, 8f, -4.65f});
		PORTS.put("violet_lantern", new float[] {0f, 11.9f, -5.15f});
		PORTS.put("orange_lantern", new float[] {0f, 8.5f, -5.4f});
		PORTS.put("stone_lantern", new float[] {0f, 7f, -4.52f});
		PORTS.put("torus_lantern", new float[] {0f, 10f, -4.75f});
		PORTS.put("nebula_lantern", new float[] {0f, 11.5f, -5.05f});
		PORTS.put("compact_lantern", new float[] {0f, 7f, -4.25f});
	}

	private LanternPorts() {
	}

	/** The port of the lantern model {@code name} (a copy), or null for an unknown one. */
	public static float[] port(String name) {
		float[] p = PORTS.get(name);
		return p == null ? null : p.clone();
	}
}
