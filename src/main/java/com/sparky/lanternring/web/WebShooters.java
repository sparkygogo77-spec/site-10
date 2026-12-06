package com.sparky.lanternring.web;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebLinePayload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The server's side of the web-shooters (Pass 440). The swing itself is the player's own movement,
 * so it runs on the client (WebShooterClient); the server keeps who has a line out, takes away fall
 * damage while you swing and until you next touch down (J, 28 Nov: "take no fall damage"), passes the
 * lines on to the players watching so they see them, and spreads the safety nets.
 */
public final class WebShooters {
	/** How far a line may be from the shooter's eyes, with room for lag. */
	private static final double MAX_REACH = WebRope.RANGE + 8;
	/** The net's half width: a 5 by 5 sheet. */
	private static final int NET_RADIUS = 2;

	private static final class Lines {
		final boolean[] out = new boolean[2];
		/** Set while a line is out; kept until you touch down. */
		boolean safe;
	}

	private static final Map<UUID, Lines> LINES = new HashMap<>();

	private WebShooters() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(WebLinePayload.TYPE, WebLinePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WebLinePayload.TYPE, WebLinePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(WebLinePayload.TYPE, (payload, context) -> handle(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(WebShooters::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LINES.remove(handler.player.getUUID()));
	}

	/** Whether {@code player} has line {@code hand} out (tests). */
	public static boolean out(ServerPlayer player, int hand) {
		Lines l = LINES.get(player.getUUID());
		return l != null && l.out[hand];
	}

	static void handle(ServerPlayer player, WebLinePayload p) {
		int hand = p.hand();
		if (hand != 0 && hand != 1) return;
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Lines l = LINES.computeIfAbsent(player.getUUID(), u -> new Lines());
		switch (p.action()) {
			case WebLinePayload.DROP -> l.out[hand] = false;
			case WebLinePayload.STICK -> {
				if (!WebShooterItem.canShoot(player, hand) || at.distanceTo(player.getEyePosition()) > MAX_REACH) return;
				l.out[hand] = true;
				l.safe = true;
				player.resetFallDistance();
				player.level().playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.5f, 1.6f);
				WhatsNew.done(player, "web_shooter");
			}
			case WebLinePayload.NET -> {
				if (!WebShooterItem.canShoot(player, hand) || at.distanceTo(player.getEyePosition()) > MAX_REACH) return;
				net(player.level(), at);
				l.safe = true;
				WhatsNew.done(player, "web_net");
			}
			default -> {
				return;
			}
		}
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			if (viewer != player) ServerPlayNetworking.send(viewer, new WebLinePayload(player.getId(), hand, p.action(), p.x(), p.y(), p.z()));
		}
	}

	/**
	 * Spreads a safety net over the hole the web was shot into: a sheet in the air blocks 1.5 above the
	 * floor it hit (J, 28 Nov: "it starts about 1.5 blocks higher"), only where there is room.
	 */
	public static void net(ServerLevel level, Vec3 floorHit) {
		BlockPos floor = BlockPos.containing(floorHit.x, floorHit.y - 0.1, floorHit.z);
		BlockPos centre = floor.above(2);
		BlockState net = ModRegistry.WEB_NET.defaultBlockState();
		for (int dx = -NET_RADIUS; dx <= NET_RADIUS; dx++) {
			for (int dz = -NET_RADIUS; dz <= NET_RADIUS; dz++) {
				// A round-ish sheet: no corners.
				if (Math.abs(dx) == NET_RADIUS && Math.abs(dz) == NET_RADIUS) continue;
				BlockPos at = centre.offset(dx, 0, dz);
				if (!level.getBlockState(at).isAir()) continue;
				level.setBlock(at, net, 3);
				level.scheduleTick(at, ModRegistry.WEB_NET, WebNetBlock.LIFE);
			}
		}
		level.playSound(null, centre, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1f, 0.7f);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Lines>> it = LINES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lines> e = it.next();
			Lines l = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			boolean any = l.out[0] || l.out[1];
			// A line can't be out without the shooter in hand (dropped, swapped).
			for (int h = 0; h < 2; h++) if (l.out[h] && !WebShooterItem.canShoot(player, h)) l.out[h] = false;
			if (!l.safe) continue;
			player.resetFallDistance();
			if (!any && player.onGround()) l.safe = false;
		}
	}
}
