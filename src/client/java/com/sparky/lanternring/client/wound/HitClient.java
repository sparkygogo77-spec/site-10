package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** 🩸 BULLETWOUND: this player's copy of the hitbox numbers and rates of fire, and the way J's changes go to the server. */
public final class HitClient {
	/** What the server last said, with this player's own changes on top until it answers. */
	public static final HitSettings settings = new HitSettings();
	/** The world's owner and operators: the server decides, this only greys the screen. */
	public static boolean mayEdit;
	static KeyMapping key;
	private static boolean openSoon;

	private HitClient() {
	}

	public static void register(KeyMapping.Category category) {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.hitboxes", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, category));
		ClientPlayNetworking.registerGlobalReceiver(WoundNet.Settings.TYPE, (p, context) -> {
			settings.read(p.json());
			mayEdit = p.mayEdit();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			settings.read("{}");
			mayEdit = false;
		}));
		// The chat closes itself after a command, so the screen waits for the end of the tick.
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("lrhitbox").executes(c -> {
			openSoon = true;
			return 1;
		})));
		ClientTickEvents.END_CLIENT_TICK.register(HitClient::tick);
		WoundHud.register();
		com.sparky.lanternring.client.gunbench.BenchClient.register(category);
	}

	private static void tick(Minecraft mc) {
		while (key.consumeClick()) openSoon = true;
		if (!openSoon || mc.gui.screen() != null) return;
		openSoon = false;
		if (mc.player != null) mc.setScreenAndShow(new HitboxScreen());
	}

	/** A body's numbers, here at once and on the server for everyone. */
	static void put(String body, HitProfile p) {
		if (!mayEdit) return;
		settings.put(body, p);
		send(new WoundNet.Edit(HitSettings.one(body, p), ""));
	}

	static void put(String gun, HitSettings.Rate r) {
		if (!mayEdit) return;
		settings.put(gun, r);
		send(new WoundNet.Edit(HitSettings.one(gun, r), ""));
	}

	/** All blood on or off, for everyone. */
	static void blood(boolean on) {
		if (!mayEdit) return;
		settings.blood = on;
		send(new WoundNet.Edit("{\"blood\":" + on + "}", ""));
	}

	/** 🤸 BODIES2: one Physics number, here at once and on the server for everyone. */
	static void physics(int k, double v) {
		if (!mayEdit) return;
		settings.physics.set(k, v);
		send(new WoundNet.Edit("{\"physics\":{\"" + HitSettings.Physics.KEYS[k] + "\":" + settings.physics.get(k) + "}}", ""));
	}

	static void knockdowns(boolean on) {
		if (!mayEdit) return;
		settings.physics.knockdowns = on;
		send(new WoundNet.Edit("{\"physics\":{\"knockdowns\":" + on + "}}", ""));
	}

	static void resetPhysics() {
		if (!mayEdit) return;
		settings.physics = new HitSettings.Physics();
		send(new WoundNet.Edit("", "physics"));
	}

	/** 🧱 CHIPFALL: one Holes number, here at once and on the server for everyone. */
	static void holes(int k, double v) {
		if (!mayEdit) return;
		settings.holes.set(k, v);
		send(new WoundNet.Edit("{\"holes\":{\"" + HitSettings.Holes.KEYS[k] + "\":" + settings.holes.get(k) + "}}", ""));
	}

	static void falls(boolean on) {
		if (!mayEdit) return;
		settings.holes.falls = on;
		send(new WoundNet.Edit("{\"holes\":{\"falls\":" + on + "}}", ""));
	}

	static void resetHoles() {
		if (!mayEdit) return;
		settings.holes = new HitSettings.Holes();
		send(new WoundNet.Edit("", "holes"));
	}

	static void resetBody(String body) {
		if (!mayEdit) return;
		settings.put(body, (HitProfile) null);
		send(new WoundNet.Edit("", body));
	}

	static void resetGun(String gun) {
		if (!mayEdit) return;
		settings.put(gun, (HitSettings.Rate) null);
		send(new WoundNet.Edit("", "gun:" + gun));
	}

	private static void send(WoundNet.Edit e) {
		if (ClientPlayNetworking.canSend(WoundNet.Edit.TYPE)) ClientPlayNetworking.send(e);
		else com.sparky.lanternring.LanternRing.LOGGER.warn("the server takes no hitbox changes");
	}
}
