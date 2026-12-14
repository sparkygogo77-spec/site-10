package com.sparky.lanternring.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.gunbench.BenchLayout;
import com.sparky.lanternring.client.gunbench.BenchScreen;
import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.gunbench.FiringLane;
import com.sparky.lanternring.gunbench.GunBenchBlock;
import com.sparky.lanternring.gunbench.GunBenchBlockEntity;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunNum;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH by hand: a gun laid on the bench, its parts, numbers and presets on the screen, fired there and on the lane; no two panels ever overlap. */
public class GunBenchScreenTest implements FabricClientGameTest {
	private static BlockPos o;
	private static volatile GunBenchBlockEntity bench;

	private static void must(boolean ok, String what) {
		if (!ok) throw new AssertionError("BENCH " + what);
		LanternRing.LOGGER.info("BENCH ok: {}", what);
	}

	/** Waits until it is so (a change goes there and back). */
	private static void soon(ClientGameTestContext ctx, BooleanSupplier has, String what) {
		for (int i = 0; i < 100 && !has.getAsBoolean(); i++) ctx.waitTick();
		must(has.getAsBoolean(), what);
	}

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static BenchScreen screen(Minecraft mc) {
		if (mc.gui.screen() instanceof BenchScreen s) return s;
		throw new AssertionError("BENCH the screen is not open: " + mc.gui.screen());
	}

	private static void click(ClientGameTestContext ctx, double x, double y) {
		ctx.runOnClient(mc -> {
			MouseButtonEvent e = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
			screen(mc).mouseClicked(e, false);
			if (mc.gui.screen() instanceof BenchScreen s) s.mouseReleased(e);
		});
		ctx.waitTicks(3);
	}

	private static double[] spot(ClientGameTestContext ctx, String id, double share) {
		return ctx.computeOnClient(mc -> {
			AbstractWidget w = screen(mc).widget(id);
			if (w == null || !w.active || !w.visible) throw new AssertionError("BENCH " + id + " cannot be pressed");
			return new double[] {w.getX() + 4 + (w.getWidth() - 8) * share, w.getY() + w.getHeight() / 2.0};
		});
	}

	private static void press(ClientGameTestContext ctx, String id) {
		double[] p = spot(ctx, id, 0.5);
		click(ctx, p[0], p[1]);
	}

	/** Takes hold of a slider and pulls it to a share of its way. */
	private static void drag(ClientGameTestContext ctx, String id, double share, Runnable between) {
		double[] from = spot(ctx, id, 0.5), to = spot(ctx, id, share);
		ctx.runOnClient(mc -> {
			screen(mc).mouseClicked(new MouseButtonEvent(from[0], from[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
			screen(mc).mouseDragged(new MouseButtonEvent(to[0], to[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), to[0] - from[0], 0);
		});
		ctx.waitTicks(2);
		between.run();
		ctx.runOnClient(mc -> screen(mc).mouseReleased(new MouseButtonEvent(to[0], to[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0))));
		ctx.waitTicks(2);
	}

	private static void apart(ClientGameTestContext ctx, String when) {
		List<String> bad = ctx.computeOnClient(mc -> {
			BenchScreen s = screen(mc);
			List<String> out = new ArrayList<>(HitboxLayout.wrong(s.boxes(), s.width, s.height));
			List<AbstractWidget> w = s.children().stream().filter(c -> c instanceof AbstractWidget).map(c -> (AbstractWidget) c).toList();
			for (int i = 0; i < w.size(); i++) for (int k = i + 1; k < w.size(); k++)
				if (w.get(i).getRectangle().intersection(w.get(k).getRectangle()) != null) out.add(w.get(i).getMessage().getString() + " on " + w.get(k).getMessage().getString());
			return out;
		});
		must(bad.isEmpty(), "nothing overlaps " + when + " " + bad);
	}

	private static void layouts() {
		int n = 0;
		List<String> bad = new ArrayList<>();
		for (int w = 320; w <= 3840; w += w < 800 ? 7 : 97) for (int h = 240; h <= 2160; h += h < 600 ? 5 : 83) {
			bad.addAll(HitboxLayout.wrong(BenchLayout.of(w, h, BenchLayout.Tab.PARTS, GunNum.Group.KICK), w, h));
			bad.addAll(HitboxLayout.wrong(BenchLayout.of(w, h, BenchLayout.Tab.PRESETS, GunNum.Group.KICK), w, h));
			for (GunNum.Group g : GunNum.Group.values()) bad.addAll(HitboxLayout.wrong(BenchLayout.of(w, h, BenchLayout.Tab.NUMBERS, g), w, h));
			n++;
		}
		must(bad.isEmpty(), "no overlap at " + n + " window sizes " + bad.stream().limit(5).toList());
	}

	private static double kick() {
		return GunTuner.of(bench.gun(), HitSettings.SERVER).kick_deg;
	}

	private static String on(String slot) {
		return GunBuild.of(bench.gun()).parts().getOrDefault(slot, "");
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	private static void size(ClientGameTestContext ctx, int w, int h, int scale) {
		ctx.getInput().resizeWindow(w, h);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		ctx.waitTicks(8);
	}

	/** The gun on the board, seen from in front, the screen shut. */
	private static void board(ClientGameTestContext ctx, TestSingleplayerContext world, String gun, Map<String, String> parts, String name, double aside) {
		world.getServer().runOnServer(s -> {
			ItemStack g = Guns.stack(gun);
			new GunBuild(parts, false, Map.of(), "", false).put(g);
			bench.put(g);
			me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			look(me(s), new Vec3(o.getX() + aside, o.getY() + 1.75, o.getZ() - 1.9), new Vec3(o.getX(), o.getY() + 1.05, o.getZ() + 0.8));
		});
		ctx.waitTicks(25);
		ctx.runOnClient(mc -> mc.gui.hud.toggle());
		ctx.waitTicks(2);
		ctx.takeScreenshot(name);
		ctx.runOnClient(mc -> mc.gui.hud.toggle());
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		layouts();
		ctx.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 3000")) server.runCommand(c);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			size(ctx, 1280, 720, 2);
			server.runOnServer(s -> {
				HitSettings.SERVER.read("{}");
				WoundNet.send(me(s));
				ServerLevel level = me(s).level();
				o = me(s).blockPosition().atY(130);
				for (int x = -1; x <= 7; x++) for (int z = -5; z <= 3; z++) level.setBlock(o.offset(x, -1, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
				for (int x = -7; x <= -2; x++) for (int z = -5; z <= -1; z++) level.setBlock(o.offset(x, -1, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
				// As the item puts it down: the left half, then the right one by itself.
				var state = ModRegistry.GUN_BENCH.defaultBlockState().setValue(GunBenchBlock.FACING, Direction.NORTH);
				level.setBlock(o, state, 3);
				ModRegistry.GUN_BENCH.setPlacedBy(level, o, state, me(s), ItemStack.EMPTY);
				bench = (GunBenchBlockEntity) level.getBlockEntity(o);
				me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(Guns.M1911));
				me(s).getInventory().setItem(3, Guns.stack(Guns.M1911));
				look(me(s), new Vec3(o.getX() + 0.5, o.getY() + 1.62, o.getZ() - 1.2), new Vec3(o.getX() + 0.5, o.getY() + 0.8, o.getZ() + 0.2));
			});
			ctx.waitTicks(40);
			must(ctx.computeOnClient(mc -> HitClient.mayEdit), "the world's owner may edit");

			// A right click lays it on the bench and opens it.
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			soon(ctx, () -> Guns.of(bench.gun()) != null && ctx.computeOnClient(mc -> mc.gui.screen() instanceof BenchScreen), "a right click lays the gun on the bench and opens it");
			ctx.waitTicks(20);
			apart(ctx, "on Parts");

			double bare = kick();
			press(ctx, "next.muzzle");
			soon(ctx, () -> !on("muzzle").isEmpty(), "the server has a part on the barrel: " + on("muzzle"));
			must(Math.abs(kick() - bare * 0.78) < 0.01, "and its kick went from " + bare + " to " + kick());
			String first = on("muzzle");
			press(ctx, "next.muzzle");
			soon(ctx, () -> !on("muzzle").equals(first) && !on("muzzle").isEmpty(), "the next press puts on another: " + on("muzzle"));
			press(ctx, "prev.muzzle");
			press(ctx, "prev.muzzle");
			soon(ctx, () -> on("muzzle").isEmpty() && kick() == bare, "and off again");
			for (String slot : List.of("sight", "muzzle", "grip", "light", "stock")) press(ctx, "next." + slot);
			ctx.waitTicks(6);
			ctx.takeScreenshot("bench_moving");
			soon(ctx, () -> ctx.computeOnClient(mc -> screen(mc).still()), "every part came home");
			soon(ctx, () -> GunBuild.of(bench.gun()).parts().size() == 5, "five parts on it at once");

			// A click on a dot of the gun picks that slot.
			double[] dot = ctx.computeOnClient(mc -> screen(mc).spot("muzzle"));
			click(ctx, dot[0], dot[1]);
			must(ctx.computeOnClient(mc -> screen(mc).still()), "a click on a dot changes nothing by itself");
			ctx.takeScreenshot("bench_parts");

			press(ctx, "tab.numbers");
			apart(ctx, "on Numbers");
			double was = GunNum.KICK.get(GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.of(bench.gun()), HitSettings.SERVER));
			drag(ctx, "num.kick", 0.7, () -> must(GunNum.KICK.get(GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.NONE, HitSettings.SERVER)) == was, "nothing is sent while it is dragged"));
			soon(ctx, () -> Math.abs(GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.NONE, HitSettings.SERVER).kick_deg - GunNum.KICK.at(0.7)) < 0.6,
					"the server has every 1911 kick " + GunNum.KICK.at(0.7) + " degrees, it was " + was);
			press(ctx, "fire");
			ctx.waitTicks(2);
			ctx.takeScreenshot("bench_numbers");

			// Only this one: the others keep theirs.
			press(ctx, "alone");
			soon(ctx, () -> GunBuild.of(bench.gun()).alone(), "only this one");
			double every = GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.NONE, HitSettings.SERVER).settle;
			drag(ctx, "num.settle", 0.8, () -> {
			});
			soon(ctx, () -> GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.of(bench.gun()), HitSettings.SERVER).settle > 1, "this one settles slower");
			must(GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.NONE, HitSettings.SERVER).settle == every, "the others do not");
			press(ctx, "group.fire");
			apart(ctx, "on Numbers, Fire");
			press(ctx, "group.round");
			apart(ctx, "on Numbers, Round");
			ctx.takeScreenshot("bench_round");
			press(ctx, "group.kick");

			// A preset by name, put on a second gun.
			press(ctx, "tab.presets");
			press(ctx, "name");
			ctx.getInput().typeChars("Quiet bee");
			ctx.waitTicks(3);
			press(ctx, "save");
			soon(ctx, () -> HitSettings.SERVER.presets(Guns.M1911).containsKey("Quiet bee"), "the server keeps the preset by its name");
			apart(ctx, "on Presets");
			GunBuild made = GunBuild.of(bench.gun());
			server.runOnServer(s -> {
				HitSettings.SERVER.preset(Guns.M1911, "Loud", new GunBuild(Map.of("muzzle", "comp2"), true, Map.of("kick", 14.0), "Loud", false));
				WoundNet.sendAll(s);
				bench.put(Guns.stack(Guns.M1911));
			});
			ctx.waitTicks(20);
			must(ctx.computeOnClient(mc -> GunBuild.of(screen(mc).gun()).parts().isEmpty()), "the screen sees the second gun");
			press(ctx, "load.1");
			soon(ctx, () -> GunBuild.of(bench.gun()).parts().equals(made.parts()) && GunBuild.of(bench.gun()).nums().equals(made.nums()), "the second gun is built the same");
			ctx.waitTicks(30);
			ctx.takeScreenshot("bench_presets");
			press(ctx, "delete.0");
			must(HitSettings.SERVER.presets(Guns.M1911).size() == 2, "a cross asks first");
			press(ctx, "delete.0");
			soon(ctx, () -> HitSettings.SERVER.presets(Guns.M1911).size() == 1, "and then throws it away");

			// Fired on the screen: one a press, held it keeps on when the gun is automatic; no round is used.
			int rounds = bench.gun().getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0), shots = ctx.computeOnClient(mc -> screen(mc).shots());
			press(ctx, "fire");
			ctx.waitTicks(4);
			must(ctx.computeOnClient(mc -> screen(mc).shots()) == shots + 1, "Fire fires once");
			ctx.waitTicks(10);
			ctx.getInput().holdKeyFor(InputConstants.KEY_SPACE, 3);
			ctx.waitTicks(3);
			must(ctx.computeOnClient(mc -> screen(mc).shots()) == shots + 2, "and so does space");
			must(bench.gun().getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0) == rounds, "no round is used");
			press(ctx, "aim");

			// Small windows, every page.
			for (int[] z : new int[][] {{640, 480, 2}, {854, 480, 2}, {1920, 1080, 2}}) {
				size(ctx, z[0], z[1], z[2]);
				for (BenchLayout.Tab t : BenchLayout.Tab.values()) {
					press(ctx, "tab." + t.key());
					apart(ctx, "on " + t.key() + " in a window of " + z[0] + " x " + z[1] + " at scale " + z[2]);
					ctx.waitTicks(4);
					if (z[0] == 640) ctx.takeScreenshot(t == BenchLayout.Tab.PARTS ? "bench_small" : "bench_small_" + t.key());
					if (z[0] == 1920 && t == BenchLayout.Tab.PARTS) ctx.takeScreenshot("bench_wide");
				}
			}
			size(ctx, 1280, 720, 2);

			// Someone who may not edit: the numbers are grey, the parts are his.
			press(ctx, "tab.numbers");
			ctx.runOnClient(mc -> HitClient.mayEdit = false);
			ctx.waitTicks(3);
			must(ctx.computeOnClient(mc -> !screen(mc).widget("num.kick").active && !screen(mc).widget("reset").active), "a guest's numbers are grey");
			ctx.takeScreenshot("bench_locked");
			ctx.runOnClient(mc -> HitClient.mayEdit = true);

			// The other guns on it.
			for (String gun : List.of("awm_long", "deagle", "an94")) {
				server.runOnServer(s -> bench.put(Guns.stack(gun)));
				ctx.waitTicks(15);
				press(ctx, "tab.parts");
				ctx.takeScreenshot("bench_" + gun);
			}
			press(ctx, "done");
			must(ctx.computeOnClient(mc -> mc.gui.screen() == null), "Done shuts it");
			board(ctx, world, Guns.M1911, Map.of(), "bench_block_1911", 0);
			board(ctx, world, Guns.M1911, Map.of("sight", "sight3", "muzzle", "silencer1", "mag", "mag3", "light", "light1"), "bench_block_1911_built", 1.3);
			board(ctx, world, "awm", Map.of(), "bench_block_awm", 0);
			board(ctx, world, "an94", Map.of("grip", "fore_legs", "mag", "mag_drum", "laser", "laser1", "stock", "stock_heavy"), "bench_block_an94_built", -1.3);

			// Out on the lane with it.
			server.runOnServer(s -> {
				bench.put(Guns.stack(Guns.M1911));
				me(s).gameMode.useItemOn(me(s), me(s).level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(o), Direction.NORTH, o, false));
			});
			soon(ctx, () -> ctx.computeOnClient(mc -> mc.gui.screen() instanceof BenchScreen), "an empty hand opens the gun that lies there");
			ctx.waitTicks(10);
			press(ctx, "shoot");
			soon(ctx, () -> bench.hasLane(), "the lane stands");
			must(ctx.computeOnClient(mc -> mc.gui.screen() == null), "the screen is shut");
			ctx.waitTicks(20);
			boolean[] there = new boolean[3];
			server.runOnServer(s -> {
				there[0] = Guns.of(me(s).getMainHandItem()) != null && bench.gun().isEmpty();
				there[1] = me(s).position().distanceTo(FiringLane.stand(bench)) < 0.6;
				there[2] = me(s).level().getBlockState(FiringLane.target(bench, 1)).is(ModRegistry.SHOOTING_TARGET);
			});
			must(there[0], "the gun is in his hand and off the bench");
			must(there[1], "he is on the line");
			must(there[2], "the targets stand");
			ctx.takeScreenshot("lane");

			// B opens the gun in hand; a lamp on it, and N puts it out.
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(6);
			must(ctx.computeOnClient(mc -> mc.gui.screen() instanceof BenchScreen), "B opens the gun in his hand");
			press(ctx, "next.light");
			ItemStack[] hand = new ItemStack[1];
			soon(ctx, () -> {
				server.runOnServer(s -> hand[0] = me(s).getMainHandItem().copy());
				return GunParts.byId(GunBuild.of(hand[0]).parts().getOrDefault("light", "")) != null;
			}, "a lamp goes on the gun in his hand");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(5);
			must(ctx.computeOnClient(mc -> mc.gui.screen() == null), "B shuts it again");
			ctx.getInput().pressKey(InputConstants.KEY_N);
			soon(ctx, () -> {
				server.runOnServer(s -> hand[0] = me(s).getMainHandItem().copy());
				return GunBuild.of(hand[0]).dark();
			}, "N puts its lamp out");
			LanternRing.LOGGER.info("BENCH all done");
		}
	}
}
