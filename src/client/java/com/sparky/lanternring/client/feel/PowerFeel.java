package com.sparky.lanternring.client.feel;

import com.sparky.lanternring.BlackHoles;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.client.PortalFx;
import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.net.RingFxPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 💚 GREENPOWER: how every ring power feels to the one using it and to anyone near (J, 6 Dec: "if there is a change
 * the player needs to feel it"). Two sources, so no power needs code of its own: the server's {@link RingFxPayload}s
 * ({@link #effect}) and the local player's own hold of the ring ({@link #tick}: a Dome or Shield coming up and going
 * down has no effect packet). What each event does is a line in feel.json, like every other change.
 *
 * <p>Blows are felt by distance (full strength at the spot, nothing past their reach); what only the bearer does
 * (aiming, forming) is felt by the bearer alone. {@code RingShake.shot} already kicks for the Beam, the Blast's launch
 * and the Shockwave, so their lines here only widen the view and draw wind.
 */
public final class PowerFeel {
	/** Ticks without an aim marker before the next one counts as aiming afresh (markers come every other tick). */
	private static final int AIM_GAP = 8;
	/** A power that keeps working (the drill, the saw, a black hole) is felt again this often. */
	private static final int RUMBLE_EVERY = 5;

	/** A black hole this client was told of: it pulls on the view of anyone near until it goes off. */
	private record Hole(Vec3 at, double reach, int from, int until) {
	}

	private static final List<Hole> HOLES = new ArrayList<>();
	/** When each repeating event last spoke. */
	private static final Map<String, Integer> LAST = new HashMap<>();
	private static int clock;
	/** The power the local player is holding up, and where they were last tick. */
	private static RingMode held;
	private static Vec3 lastPos;
	private static int lastTools = -1;

	private PowerFeel() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(PowerFeel::tick);
	}

	/** A ring effect arrived. */
	public static void effect(RingFxPayload fx) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		boolean mine = fx.bearer() == p.getId();
		Vec3 at = fx.from();
		double size = fx.to().distanceTo(fx.from());
		switch (fx.kind()) {
			case ANVIL_MARK, DELUGE_MARK, BLACK_HOLE_MARK, ALLY_MARK, BRIDGE_MARK -> {
				if (mine && fresh("aim", AIM_GAP)) Feel.post("power_aim", 1f);
			}
			case CONSTRUCT -> {
				if (mine) formed(PowerRingItem.getMode(ring(p)));
			}
			case BEAM -> {
				if (mine) Feel.post("beam_fire", 1f);
			}
			case BEAM_CHARGED -> {
				if (mine) Feel.post("beam_charged", 1f);
				blow("beam_blast", fx.to(), 1f, 26);
			}
			case PUSH -> blow("shockwave", at, 1f, 14);
			// Heavier anvils (the drill tank, the anchor, the ship) come down harder and are felt from further off.
			case ANVIL_IMPACT -> blow("anvil_land", at, (float) Math.min(1.5, 0.75 + size * 0.035), 30 + size * 2.5);
			case DELUGE_FORM -> {
				if (mine && every("deluge_form", 12)) Feel.post("deluge_form", 1f);
			}
			case DELUGE_SPLASH -> blow("deluge_burst", at, (float) Math.min(1.4, 0.7 + size * 0.03), 24 + size * 2);
			case DELUGE_RECALL -> {
				if (mine && every("deluge_recall", 8)) Feel.post("deluge_recall", 1f);
			}
			case REFLECT -> {
				if (at.distanceTo(p.getEyePosition()) < 4) Feel.post("shield_block", 1f, at);
			}
			case BLACK_HOLE -> {
				int open = BlackHoles.GROW + (int) fx.value();
				blow("blackhole_open", at, 1f, 30 + fx.variant() * 10);
				HOLES.add(new Hole(at, 12 + fx.variant() * 10, clock + BlackHoles.GROW / 2, clock + open + BlackHoles.COLLAPSE));
			}
			case ALLY_SUMMON -> blow("ally_form", at, Math.min(1f, 0.4f + fx.value() * 0.4f), 18);
			case ALLY_SHOT -> blow("ally_hit", fx.to(), 1f, 16);
			case HAMMER_LEAP -> {
				if (mine) {
					Feel.post("hammer_leap", 1f);
					LAST.put("leap", clock + (int) fx.value());
				}
			}
			case SHOCKWAVE -> {
				// The Hammer's smash is the ring of force where the leap just ended.
				boolean smash = clock - LAST.getOrDefault("leap", -100) < 8 && at.distanceTo(p.position()) < 5;
				blow(smash ? "hammer_smash" : "shockwave_small", at, 1f, 16);
			}
			case SAW -> {
				if (fx.value() >= 0.5f && every("saw", RUMBLE_EVERY)) blow("saw_cut", at, 1f, 20);
			}
			case BLAST_DRILL -> {
				float level = 0.6f + 0.2f * (fx.variant() & 3);
				if (fx.value() == 2f && mine) Feel.post("blast_launch", level);
				else if (fx.value() == 1f && every("drill", RUMBLE_EVERY)) blow("blast_bore", at, level, 18);
				else if (fx.value() == -1f) blow("blast_end", at, level, 32);
			}
			case ULTIMATE_DOME -> {
				if (fx.value() >= 0 && fx.value() < 2 && fresh("ultimate", 40)) Feel.post("ultimate_rise", 1f);
			}
			default -> { }
		}
	}

	/** The bearer's ring just made something: what it feels like depends on the power. */
	private static void formed(RingMode mode) {
		switch (mode) {
			case WALL -> Feel.post("wall_rise", 1f);
			case BRIDGE -> Feel.post("bridge_lay", 1f);
			case BLAST -> Feel.post("blast_form", 1f);
			case ANVIL -> Feel.post("anvil_build", 1f);
			case BUILD -> Feel.post("build_set", 1f);
			case PORTAL -> Feel.post("portal_open", 1f);
			case GOLEM -> Feel.post("golem_call", 1f);
			case SAW -> Feel.post("saw_form", 1f);
			// The Deluge, the Black Hole and the Army have their own lines.
			default -> { }
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.isPaused()) return;
		clock++;
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			HOLES.clear();
			LAST.clear();
			held = null;
			lastPos = null;
			lastTools = -1;
			return;
		}
		RingMode now = p.isUsingItem() && p.getUseItem().getItem() instanceof PowerRingItem ? PowerRingItem.getMode(p.getUseItem()) : null;
		if (now != held) {
			if (held == RingMode.DOME) Feel.post("dome_drop", 1f);
			if (held == RingMode.SHIELD) Feel.post("shield_drop", 1f);
			if (now == RingMode.DOME) Feel.post("dome_raise", 1f);
			if (now == RingMode.SHIELD) Feel.post("shield_raise", 1f);
			if (now == RingMode.BEAM) Feel.post("beam_charge", 1f);
			held = now;
		}
		// Tools mode put its tools in your bag, or took them back.
		int tools = 0;
		for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof com.sparky.lanternring.item.ConstructToolItem) tools++;
		if (lastTools >= 0 && Math.abs(tools - lastTools) > 1) {
			Feel.post(tools > lastTools ? "tools_take" : "tools_back", 1f);
			com.sparky.lanternring.client.RingEmit.flash(p, 1.2f);
		}
		lastTools = tools;
		for (Iterator<Hole> it = HOLES.iterator(); it.hasNext(); ) {
			Hole h = it.next();
			if (clock >= h.until) {
				blow("blackhole_end", h.at, 1f, h.reach * 2.5);
				it.remove();
			} else if (clock >= h.from && every("hole", RUMBLE_EVERY)) {
				blow("blackhole_pull", h.at, 1f, h.reach * 1.6);
			}
		}
		// Through a portal: here one tick, far away the next, with a portal at either end.
		Vec3 pos = p.position();
		if (lastPos != null && lastPos.distanceToSqr(pos) > 9 && (PortalFx.near(lastPos, 3.5) || PortalFx.near(pos, 3.5))) Feel.post("portal_pass", 1f);
		lastPos = pos;
	}

	/** Posts {@code kind} as strongly as this player's distance from it allows. */
	private static void blow(String kind, Vec3 at, float strength, double reach) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null) Feel.post(kind, strength * FeelMath.nearness(at.distanceTo(p.position()), reach), at);
	}

	private static ItemStack ring(LocalPlayer p) {
		if (p.getMainHandItem().getItem() instanceof PowerRingItem) return p.getMainHandItem();
		if (p.getOffhandItem().getItem() instanceof PowerRingItem) return p.getOffhandItem();
		return com.sparky.lanternring.RingSlot.ring(p);
	}

	/** True when {@code key} has been quiet for {@code gap} ticks; every call counts as noise. */
	private static boolean fresh(String key, int gap) {
		Integer last = LAST.put(key, clock);
		return last == null || clock - last > gap;
	}

	/** True at most once every {@code ticks}. */
	private static boolean every(String key, int ticks) {
		Integer last = LAST.get(key);
		if (last != null && clock - last < ticks) return false;
		LAST.put(key, clock);
		return true;
	}
}
