package com.sparky.lanternring.moon;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * {@code /moon}: where the landing ground is. {@code /moon settings}: every slider. For game masters also
 * {@code /moon fly} (set off from here), {@code /moon ground here} and {@code /moon set <name> <value>}.
 */
final class MoonCommand {
	private MoonCommand() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("moon")
				.executes(c -> say(c.getSource(), MoonTrips.where()))
				.then(Commands.literal("settings").executes(c -> {
					MoonTrips.send(c.getSource().getPlayerOrException(), MoonNet.SettingsPayload.now(true));
					return 1;
				}))
				.then(com.sparky.lanternring.moon.life.MoonLife.command())
				.then(Commands.literal("fly").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					if (MoonTrips.travelling(p) || p.isSpectator() || p.level().dimension() != Level.OVERWORLD && !MoonWorld.is(p.level())) {
						return say(c.getSource(), Component.literal("Only from the overworld or the moon, and not twice."));
					}
					MoonTrips.start(p);
					return 1;
				}))
				.then(Commands.literal("ground").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(Commands.literal("here").executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					if (!MoonWorld.is(p.level())) return say(c.getSource(), Component.literal("Stand on the moon where everyone should land."));
					MoonSettings.GROUND_X.set(p.getBlockX());
					MoonSettings.GROUND_Z.set(p.getBlockZ());
					MoonTrips.changed(c.getSource().getServer());
					return say(c.getSource(), MoonTrips.where());
				})))
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> {
							for (MoonSettings.Value v : MoonSettings.ALL.values()) if (v.world && v.key.startsWith(b.getRemainingLowerCase())) b.suggest(v.key);
							return b.buildFuture();
						}).then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
							MoonSettings.Value v = MoonSettings.ALL.get(StringArgumentType.getString(c, "name"));
							if (v == null || !v.world) return say(c.getSource(), Component.literal("No such setting; /moon settings shows them all."));
							v.set(DoubleArgumentType.getDouble(c, "value"));
							MoonTrips.changed(c.getSource().getServer());
							return say(c.getSource(), Component.literal(v.label + ": " + v.text()));
						}))))));
	}

	private static int say(CommandSourceStack to, Component what) {
		to.sendSuccess(() -> what, false);
		return 1;
	}
}
