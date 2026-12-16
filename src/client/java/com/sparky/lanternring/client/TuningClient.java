package com.sparky.lanternring.client;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingTuning;
import com.sparky.lanternring.net.TuningNet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 🌐 MPSYNC: this player's copy of the ring's durations is the server's. The server's numbers arrive on join and on every
 * change; the Ring Lab's edits go to the server ({@link #commit()}), never only into this PC's file while in a world.
 * Leaving a server puts this PC's own saved numbers back, for the main menu and the next singleplayer world.
 */
public final class TuningClient {
	private static final Gson GSON = new Gson();
	/** What the server last said, so only this player's own changes are sent. */
	private static final Map<String, Double> serverCopy = new HashMap<>();
	/** The world's owner and operators: the server decides, this only tells the player. */
	public static boolean mayEdit = true;
	/** Joined a world whose server holds the numbers. */
	private static boolean synced;

	private TuningClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TuningNet.Sync.TYPE, (p, context) -> take(p));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(TuningClient::leave));
	}

	static void take(TuningNet.Sync p) {
		Map<String, Double> all = GSON.fromJson(p.json(), new TypeToken<Map<String, Double>>() { }.getType());
		serverCopy.clear();
		if (all != null) serverCopy.putAll(all);
		// In singleplayer the server and this client share the same numbers already; on a server this is the only copy.
		TuningNet.read(p.json());
		mayEdit = p.mayEdit();
		synced = true;
	}

	static void leave() {
		if (!synced) return;
		synced = false;
		serverCopy.clear();
		mayEdit = true;
		// This PC's own file again (the server's numbers were never written to it).
		RingTuning.resetAll();
		RingTuning.reload();
	}

	/** The durations that differ from what the server last said. */
	static Map<String, Double> changes() {
		Map<String, Double> out = new LinkedHashMap<>();
		for (RingTuning.Entry e : RingTuning.entries()) {
			Double was = serverCopy.get(e.key);
			if (was == null || Math.abs(was - e.seconds()) > 1.0e-6) out.put(e.key, e.seconds());
		}
		return out;
	}

	/** Call after the Ring Lab changed durations: to the server in a world, to this PC's file at the main menu. */
	public static void commit() {
		if (!synced || !ClientPlayNetworking.canSend(TuningNet.Edit.TYPE)) {
			RingTuning.save();
			return;
		}
		if (!mayEdit) {
			// Not ours to change: back to the server's numbers.
			TuningNet.read(GSON.toJson(serverCopy));
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null) mc.player.sendOverlayMessage(Component.translatable("tuning.lanternring.not_yours"));
			return;
		}
		Map<String, Double> changed = changes();
		if (changed.isEmpty()) return;
		serverCopy.putAll(changed);
		ClientPlayNetworking.send(new TuningNet.Edit(GSON.toJson(changed), false));
		LanternRing.LOGGER.debug("sent {} duration change(s) to the server", changed.size());
	}
}
