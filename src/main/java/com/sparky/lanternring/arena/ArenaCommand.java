package com.sparky.lanternring.arena;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * {@code /arena} (game masters): finds the nearest T-rex arena and says where it is; {@code /arena go} puts you inside
 * its skull (the way in), {@code /arena rex} where the T-rex will wait. For J to walk one without hunting for it.
 */
public final class ArenaCommand {
	private ArenaCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("arena")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> find(c.getSource().getPlayerOrException(), 0))
				.then(Commands.literal("go").executes(c -> find(c.getSource().getPlayerOrException(), 1)))
				.then(Commands.literal("rex").executes(c -> find(c.getSource().getPlayerOrException(), 2)))));
	}

	private static int find(ServerPlayer player, int mode) {
		ServerLevel level = player.level().getServer().getLevel(Level.OVERWORLD);
		if (level == null) return 0;
		var src = level.getChunkSource();
		int px = player.getBlockX(), pz = player.getBlockZ();
		int[] best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				int x = px + dx * ArenaSites.REGION, z = pz + dz * ArenaSites.REGION;
				int[] s = ArenaSites.siteAt(level.getSeed(), x, z, src.getGenerator(), src.randomState(), level);
				if (s == null) continue;
				double d = Math.hypot(s[0] - px, s[1] - pz);
				if (d < bestD) {
					bestD = d;
					best = s;
				}
			}
		}
		if (best == null) {
			player.sendSystemMessage(Component.literal("No T-rex arena within " + 4 * ArenaSites.REGION + " blocks."));
			return 0;
		}
		FossilCanyon a = FossilCanyonCarve.get(level.getSeed(), best);
		int[] at = mode == 2 ? a.rexSpawn() : a.skullInside();
		if (mode == 0) {
			player.sendSystemMessage(Component.literal("Fossil canyon " + (int) bestD + " blocks away: its skull (the way in) at "
					+ at[0] + " " + at[1] + " " + at[2] + ". /arena go to stand in it."));
			return 1;
		}
		if (player.level() != level) return 0;
		player.teleportTo(at[0] + 0.5, at[1], at[2] + 0.5);
		return 1;
	}
}
