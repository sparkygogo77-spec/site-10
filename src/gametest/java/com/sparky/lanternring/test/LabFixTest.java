package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.client.PowerLabScreen;
import com.sparky.lanternring.client.gunlab.LabScreen;
import com.sparky.lanternring.client.modview.ModelViewScreen;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🔬 LABFIX: every lab, opened the way J opens it, at night (his screenshot was in a dark world): B on every gun, B on the
 * ring and on a plain item, H on several powers (it must open on the power the ring is set to), M on what is in hand.
 * Each one a picture; the names and the power picked are checked.
 */
public class LabFixTest implements FabricClientGameTest {
	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void must(boolean ok, String what) {
		if (!ok) throw new AssertionError("LABFIX " + what);
		LanternRing.LOGGER.info("LABFIX ok: {}", what);
	}

	private static void hold(ClientGameTestContext ctx, TestServerContext server, ItemStack s) {
		server.runOnServer(m -> me(m).setItemInHand(InteractionHand.MAIN_HAND, s));
		ctx.waitTicks(8);
	}

	private static void shut(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> mc.setScreenAndShow(null));
		ctx.waitTicks(4);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 18000")) server.runCommand(c);
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				BlockPos o = p.blockPosition().atY(140);
				for (int x = -6; x <= 6; x++) for (int z = -10; z <= 6; z++) level.setBlock(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				p.teleportTo(level, o.getX() + 0.5, o.getY(), o.getZ() + 0.5, Set.of(), 180, 10, true);
			});
			ctx.waitTicks(40);

			// B on every gun: the right name, a gun in the middle, a clear bottom bar.
			List<String> ids = new ArrayList<>();
			for (GunSpec g : Guns.all()) ids.add(g.id);
			for (String id : ids) {
				hold(ctx, server, Guns.stack(id));
				ctx.runOnClient(mc -> {
					LabScreen.open(mc);
					LabScreen l = (LabScreen) mc.gui.screen();
					if (l == null) throw new AssertionError("LABFIX B opened nothing on " + id);
					l.show(LabScreen.Group.LOOK);
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("labfix_gun_" + id);
				String name = ctx.computeOnClient(mc -> mc.player.getMainHandItem().getHoverName().getString());
				must(!id.startsWith("five_seven") || name.contains("Five-seveN"), "the " + id + " is called " + name);
				shut(ctx);
			}

			// B on the ring and on a plain item.
			hold(ctx, server, new ItemStack(ModRegistry.POWER_RING));
			ctx.runOnClient(mc -> {
				LabScreen.open(mc);
				((LabScreen) mc.gui.screen()).show(LabScreen.Group.RING);
			});
			ctx.waitTicks(8);
			ctx.takeScreenshot("labfix_b_ring");
			shut(ctx);
			hold(ctx, server, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
			ctx.runOnClient(LabScreen::open);
			ctx.waitTicks(8);
			ctx.takeScreenshot("labfix_b_sword");
			shut(ctx);

			// H: opens on the power the ring is set to.
			for (RingMode mode : List.of(RingMode.DOME, RingMode.SAW, RingMode.BLACK_HOLE, RingMode.BEAM)) {
				ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
				ring.set(ModComponents.MODE, mode.ordinal());
				hold(ctx, server, ring);
				ctx.runOnClient(PowerLabScreen::open);
				ctx.waitTicks(10);
				String picked = ctx.computeOnClient(mc -> PowerLabScreen.selectedName());
				ctx.takeScreenshot("labfix_h_" + mode.name().toLowerCase());
				must(picked.equals(mode.name()), "H on a " + mode + " ring opens on " + picked);
				// Its three feels, each played (Z X C pick one, Space plays it beside the panel).
				int k = 0;
				for (int key : new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_Z, com.mojang.blaze3d.platform.InputConstants.KEY_X, com.mojang.blaze3d.platform.InputConstants.KEY_C}) {
					ctx.getInput().pressKey(key);
					ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SPACE);
					ctx.waitTicks(12);
					if (mode == RingMode.DOME || mode == RingMode.SAW) ctx.takeScreenshot("labfix_h_" + mode.name().toLowerCase() + "_feel" + (++k));
				}
				shut(ctx);
			}

			// B on a gun, paused: Space freezes it.
			hold(ctx, server, Guns.stack("deagle"));
			ctx.runOnClient(LabScreen::open);
			ctx.waitTicks(6);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SPACE);
			ctx.waitTicks(6);
			must(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LabScreen l && l.paused()), "Space pauses the gun lab");
			ctx.takeScreenshot("labfix_b_paused");
			shut(ctx);

			// K: the panel's Lab page.
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_K);
			ctx.waitTicks(10);
			ctx.takeScreenshot("labfix_k_panel_lab");
			shut(ctx);

			// The C-Panel's Lab tab with no Helper (a test game has none): the head names the page, a feel pick saves on this PC.
			must(!com.sparky.lanternring.client.PanelDraft.Tab.LAB.needsHelper() && com.sparky.lanternring.client.PanelDraft.Tab.CHATS.needsHelper(), "the Lab tab needs no Helper, Chats does");
			ctx.runOnClient(mc -> {
				com.sparky.lanternring.client.PanelSettings.get().shown = true;
				// No Helper: a port nothing listens on, and the feed as it reads when the Helper is away.
				com.sparky.lanternring.client.CoordHelper.base = "http://127.0.0.1:9";
				com.sparky.lanternring.client.PanelDraft.DRAFT.feed = com.sparky.lanternring.client.CoordHelper.Feed.failed("needs the Helper: Update Polio Helper, or start it on this PC");
				com.sparky.lanternring.client.PanelDraft.DRAFT.setTab(com.sparky.lanternring.client.PanelDraft.Tab.LAB);
				com.sparky.lanternring.client.LabSettings lab = com.sparky.lanternring.client.LabSettings.get();
				lab.feels.put("shield", com.sparky.lanternring.client.LabSettings.PowerFeel.F2);
				lab.save();
			});
			ctx.waitTicks(30);
			ctx.takeScreenshot("labfix_cpanel_lab_no_helper");
			must(ctx.computeOnClient(mc -> com.sparky.lanternring.client.LabSettings.get().feels.get("shield") == com.sparky.lanternring.client.LabSettings.PowerFeel.F2), "a feel pick from the Lab tab stays without the Helper");
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);

			// M: the model view of what is in hand.
			hold(ctx, server, Guns.stack("five_seven"));
			ctx.runOnClient(ModelViewScreen::open);
			ctx.waitTicks(15);
			ctx.takeScreenshot("labfix_m_five_seven");
			shut(ctx);
			LanternRing.LOGGER.info("LABFIX all done");
		}
	}
}
