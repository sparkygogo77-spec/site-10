package com.sparky.lanternring.zombies.kino;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 KINO: {@code /lrzombies kino [round]}: raises the theatre over your world the first time (in the sky above you, so no
 * ground is touched), takes you and everyone within 48 blocks into its lobby and starts the rounds. {@code /lrzombies kino
 * leave} puts you back where you were, in the game mode you had. After a game ends, a right click on the pad starts the next.
 */
public final class Kino {
	/** Spots of the plan placed a tick: the whole theatre stands in about three seconds. */
	private static final int SLICE = 16000;

	private record Going(KinoMap map, ServerLevel level, BlockPos origin, List<ServerPlayer> who, int round) {
	}

	private static Going going;

	private Kino() {
	}

	public static void init() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(com.sparky.lanternring.net.ZmUsePayload.TYPE, com.sparky.lanternring.net.ZmUsePayload.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(com.sparky.lanternring.net.ZmUsePayload.TYPE, (payload, context) -> {
			ZombieGame g = ZombieGame.of(context.player());
			if (g != null && g.kino != null) g.kino.use(context.player());
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Going g = going;
			if (g == null) return;
			if (g.map.step(SLICE)) {
				going = null;
				enter(g.level, g.origin, g.who, g.round);
			} else for (ServerPlayer p : g.who) p.sendOverlayMessage(Component.translatable("message.lanternring.kino_rising", (int) (g.map.share() * 100)));
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> going = null);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
			ZombieGame g = ZombieGame.of(p);
			if (g != null && g.kino != null) return g.kino.use(p) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			// The pad in a quiet theatre starts a new game.
			ServerLevel s = p.level();
			KinoSite site = KinoSite.get(s);
			if (g == null && site.origin != null && site.visitors.containsKey(p.getStringUUID()) && hit.getBlockPos().distManhattan(site.origin.below()) <= 3) {
				List<ServerPlayer> who = new ArrayList<>();
				for (ServerPlayer q : s.players()) if (site.visitors.containsKey(q.getStringUUID()) && KinoMap.box(site.origin).contains(q.position())) who.add(q);
				play(s, site.origin, who, 1);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("kino").executes(c -> go(c.getSource(), 1))
				.then(Commands.literal("leave").executes(c -> leave(c.getSource())))
				.then(Commands.literal("rebuild").executes(c -> {
					KinoSite.get(c.getSource().getLevel()).version = 0;
					return go(c.getSource(), 1);
				}))
				.then(Commands.argument("round", IntegerArgumentType.integer(1, 255)).executes(c -> go(c.getSource(), IntegerArgumentType.getInteger(c, "round"))));
	}

	private static int go(CommandSourceStack src, int round) throws CommandSyntaxException {
		ServerPlayer me = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		if (going != null) return 0;
		List<ServerPlayer> who = new ArrayList<>();
		for (ServerPlayer p : level.players()) if (p == me || p.distanceTo(me) <= 48 && !p.isSpectator()) who.add(p);
		for (ServerPlayer p : who) {
			ZombieGame old = ZombieGame.of(p);
			if (old != null) old.stop();
		}
		KinoSite site = KinoSite.get(level);
		if (site.origin != null && site.version == KinoMap.VERSION) {
			enter(level, site.origin, who, round);
			return 1;
		}
		// Over the player, as high as the world allows, so nothing on the ground is touched.
		int y = level.getMaxY() - KinoPlan.Y1 - 4;
		BlockPos o = site.origin != null ? site.origin : new BlockPos(me.getBlockX(), y, me.getBlockZ());
		going = new Going(KinoMap.start(level, o), level, o, who, round);
		return 1;
	}

	/** Remembers where everyone was, puts them in the lobby and starts the rounds. */
	private static void enter(ServerLevel level, BlockPos o, List<ServerPlayer> who, int round) {
		KinoMap.hold(level, o, true);
		KinoSite site = KinoSite.get(level);
		for (ServerPlayer p : who) {
			if (!site.visitors.containsKey(p.getStringUUID())) site.visitors.put(p.getStringUUID(), new KinoSite.Visitor(p.getStringUUID(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot(), p.gameMode().getName()));
			p.setGameMode(GameType.ADVENTURE);
			p.sendOverlayMessage(Component.empty());
		}
		site.setDirty();
		play(level, o, who, round);
	}

	/** One game in a theatre that stands at {@code o}. */
	public static ZombieGame play(ServerLevel level, BlockPos o, List<ServerPlayer> who, int round) {
		ZombieGame g = ready(level, o, who, level.getRandom().nextLong() & 0xffffL, false);
		for (int i = 0; i < who.size(); i++) {
			ServerPlayer p = who.get(i);
			Vec3 at = g.kino.start(i);
			p.teleportTo(level, at.x, at.y, at.z, Set.of(), 180, 0, true);
			// A fresh start: no guns from the last game, the 1911 in hand.
			for (int s = 0; s < p.getInventory().getContainerSize(); s++) {
				var was = Guns.of(p.getInventory().getItem(s));
				if (was != null) p.getInventory().setItem(s, net.minecraft.world.item.ItemStack.EMPTY);
			}
			g.kino.give(p, g.gamer(p), Guns.M1911);
			g.title(p, "message.lanternring.kino", "message.lanternring.kino_sub");
		}
		g.after = () -> {
			for (ServerPlayer p : new ArrayList<>(g.players())) {
				g.raise(p);
				Vec3 at = g.kino.start(0);
				p.teleportTo(level, at.x, at.y, at.z, Set.of(), 180, 0, true);
				p.sendOverlayMessage(Component.translatable("message.lanternring.kino_again"));
			}
		};
		g.roundStart(round, who.size(), level.getRandom().nextLong() & 0xffffL);
		return g;
	}

	/** A quiet game in the theatre, its rounds not begun (tests and pictures drive it themselves). */
	public static ZombieGame ready(ServerLevel level, BlockPos o, List<ServerPlayer> who, long seed, boolean driven) {
		ZombieGame g = ZombieGame.create(level, who, seed, driven);
		g.kino = new KinoGame(g, level, o);
		return g;
	}

	private static int leave(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		ZombieGame g = ZombieGame.of(p);
		if (g != null) {
			if (g.players().size() > 1) g.leave(p);
			else g.stop();
		}
		KinoSite site = KinoSite.get(level);
		KinoSite.Visitor v = site.visitors.remove(p.getStringUUID());
		site.setDirty();
		if (v == null) {
			src.sendFailure(Component.translatable("message.lanternring.kino_not_in"));
			return 0;
		}
		p.teleportTo(level, v.x(), v.y(), v.z(), Set.of(), v.yaw(), v.pitch(), true);
		p.setGameMode(GameType.byName(v.mode(), GameType.SURVIVAL));
		if (site.visitors.isEmpty() && site.origin != null) KinoMap.hold(level, site.origin, false);
		return 1;
	}
}
