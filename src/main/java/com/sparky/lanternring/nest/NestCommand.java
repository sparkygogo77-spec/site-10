package com.sparky.lanternring.nest;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * {@code /nest build}: a whole nest right here (the hall 28 below, the shaft up to your feet). {@code /nest settings}: every
 * number. {@code /nest set <name> <value>}: change one (saved; the server's, so the same for everyone).
 */
public final class NestCommand {
	private NestCommand() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((d, r, env) -> d.register(Commands.literal("nest")
				.then(Commands.literal("settings").executes(c -> {
					StringBuilder b = new StringBuilder();
					for (NestSettings.Value v : NestSettings.ALL.values()) b.append(v.key).append(" (").append(v.label).append("): ").append(v.text()).append('\n');
					return say(c.getSource(), Component.literal(b.toString().trim()));
				}))
				.then(Commands.literal("build").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					var src = c.getSource();
					BlockPos at = BlockPos.containing(src.getPosition());
					NestPlan p = build(src.getLevel(), at.below(NestStructure.DEPTH), (int) (src.getRotation().y / 90 + 4.5) & 3, src.getLevel().getRandom().nextLong(), NestStructure.DEPTH, false);
					return say(src, Component.literal("A nest: the shaft is at " + p.shaftFoot().above(NestStructure.DEPTH).toShortString()));
				}))
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> {
							for (String k : NestSettings.ALL.keySet()) if (k.startsWith(b.getRemainingLowerCase())) b.suggest(k);
							return b.buildFuture();
						}).then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
							NestSettings.Value v = NestSettings.ALL.get(StringArgumentType.getString(c, "name"));
							if (v == null) return say(c.getSource(), Component.literal("No such setting; /nest settings lists them."));
							v.set(DoubleArgumentType.getDouble(c, "value"));
							NestSettings.save();
							return say(c.getSource(), Component.literal(v.label + ": " + v.text()));
						}))))));
	}

	/** Draws a whole nest into a loaded level, with its Queen, sacs and cocoons (command and tests). */
	public static NestPlan build(ServerLevel level, BlockPos origin, int facing, long seed, int shaft, boolean jungle) {
		NestPlan p = new NestPlan(origin, facing, seed, shaft, jungle);
		BoundingBox all = p.box();
		NestPiece.draw(level, p, all);
		NestPiece.populate(level, p, all);
		NestDread.BUILT.add(p);
		NestFights.forget(p.origin.asLong());
		return p;
	}

	private static int say(CommandSourceStack to, Component what) {
		to.sendSuccess(() -> what, false);
		return 1;
	}
}
