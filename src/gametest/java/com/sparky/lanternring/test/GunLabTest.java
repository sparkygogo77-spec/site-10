package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.gunlab.LabScreen;
import com.sparky.lanternring.client.gunlab.Reticle;
import com.sparky.lanternring.gunbench.GunBenchBlock;
import com.sparky.lanternring.gunbench.GunBenchBlockEntity;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunGallery;
import com.sparky.lanternring.gunbench.GunLooks;
import com.sparky.lanternring.zombies.Guns;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 🧪 GUNLAB pictures: the lab of what is in hand (every group), barrels, camos, model versions, reticles, the magnum, the badge, the gallery and the bench. */
public class GunLabTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void must(boolean ok, String what) {
		if (!ok) throw new AssertionError("LAB " + what);
		LanternRing.LOGGER.info("LAB ok: {}", what);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	private static ItemStack gun(String id, String... p) {
		ItemStack s = Guns.stack(id);
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < p.length; i += 2) m.put(p[i], p[i + 1]);
		new GunBuild(m, false, Map.of(), "", false).put(s);
		return s;
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(name);
	}

	private static void hold(ClientGameTestContext ctx, TestServerContext server, ItemStack s) {
		server.runOnServer(m -> me(m).setItemInHand(InteractionHand.MAIN_HAND, s));
		ctx.waitTicks(8);
	}

	private static void lab(ClientGameTestContext ctx, String name, LabScreen.Group g, String preview) {
		ctx.runOnClient(mc -> {
			if (!(mc.gui.screen() instanceof LabScreen)) LabScreen.open(mc);
			LabScreen l = (LabScreen) mc.gui.screen();
			if (l == null) throw new AssertionError("LAB B opened nothing");
			l.show(g);
			l.turn(-35, 12);
			if (preview != null) l.preview(preview);
		});
		ctx.waitTicks(6);
		shot(ctx, name);
	}

	private static void shut(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> mc.setScreenAndShow(null));
		ctx.waitTicks(4);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000")) server.runCommand(c);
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
				o = p.blockPosition().atY(140);
				for (int x = -8; x <= 8; x++) for (int z = -16; z <= 8; z++) {
					level.setBlock(o.offset(x, -1, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
					if (Math.abs(x) == 8 || z == -16) for (int y = 0; y < 6; y++) level.setBlock(o.offset(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				}
				p.getInventory().setItem(0, gun("magnum"));
				p.getInventory().setItem(1, gun("deagle"));
				p.getInventory().setItem(2, new ItemStack(ModRegistry.POWER_RING));
				p.getInventory().setItem(3, gun(Guns.M1911));
				p.getInventory().setItem(4, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
				look(p, Vec3.atBottomCenterOf(o).add(0, 1.62, 4), Vec3.atBottomCenterOf(o).add(0, 1.6, -14));
			});
			ctx.waitTicks(40);

			// The magnum in hand, the hotbar badges under it.
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
			ctx.waitTicks(20);
			shot(ctx, "lab_magnum_hand");
			ctx.getInput().pressKey(k -> k.keyAttack);
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of("lab_magnum_fires").withDeltaTicks(0.4f));
			ctx.waitTicks(30);
			must(ctx.computeOnClient(mc -> "gun".equals(LabScreen.special(mc.player.getInventory().getItem(1))) && "ring".equals(LabScreen.special(mc.player.getInventory().getItem(2)))
					&& LabScreen.special(mc.player.getInventory().getItem(4)) == null), "guns and the ring have a lab badge, a sword does not");

			// B on the magnum: every group.
			for (LabScreen.Group g : LabScreen.Group.values()) if (g != LabScreen.Group.RING) lab(ctx, "lab_magnum_" + g.id, g, null);
			shut(ctx);

			// Deagle: a long barrel, tiger camo, then an early model version.
			hold(ctx, server, gun("deagle", "barrel", "barrel_long", GunLooks.CAMO, "tiger"));
			ctx.waitTicks(10);
			shot(ctx, "lab_deagle_barrel_camo_hand");
			lab(ctx, "lab_deagle_barrel", LabScreen.Group.BARREL, null);
			lab(ctx, "lab_deagle_camo", LabScreen.Group.CAMO, null);
			lab(ctx, "lab_deagle_versions_preview", LabScreen.Group.VERSIONS, "gv_deagle_r2a");
			shut(ctx);
			for (String camo : List.of("digital", "gold", "dragon")) {
				hold(ctx, server, gun(Guns.M1911, "barrel", "barrel_ported", GunLooks.CAMO, camo));
				shot(ctx, "lab_1911_" + camo);
			}
			hold(ctx, server, gun(Guns.M1911, GunLooks.MODEL, "gv_1911_da"));
			shot(ctx, "lab_1911_version_da");

			// The ring's lab and a plain item's.
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(2));
			ctx.waitTicks(6);
			lab(ctx, "lab_ring", LabScreen.Group.RING, null);
			shut(ctx);
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(4));
			ctx.waitTicks(6);
			lab(ctx, "lab_sword", LabScreen.Group.LOOK, null);
			shut(ctx);

			// Reticles: a few designs, colours and glow.
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(3));
			String[][] looks = {{"ring_dot", "#4cff8a", "0"}, {"chevron_dot", "#ff4a4a", "0.6"}, {"mil_dot", "#ffffff", "0"}, {"holo", "#ff5ad0", "1"}, {"lantern", "#4cff8a", "0.8"}};
			for (String[] r : looks) {
				ctx.runOnClient(mc -> {
					Reticle.Settings st = Reticle.get();
					st.on = true;
					st.design = r[0];
					st.color = r[1];
					st.glow = Float.parseFloat(r[2]);
					st.size = 1.6f;
				});
				ctx.waitTicks(4);
				shot(ctx, "lab_reticle_" + r[0]);
			}
			ctx.runOnClient(mc -> {
				Reticle.get().design = "ticks";
				Reticle.get().size = 1;
				Reticle.get().glow = 0;
				Reticle.get().color = "#ffffff";
			});

			// The bench: the gun lies on it at a sane size.
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				BlockPos b = o.offset(0, 0, -4);
				var state = ModRegistry.GUN_BENCH.defaultBlockState().setValue(GunBenchBlock.FACING, Direction.NORTH);
				level.setBlock(b, state, 3);
				ModRegistry.GUN_BENCH.setPlacedBy(level, b, state, me(s), ItemStack.EMPTY);
				((GunBenchBlockEntity) level.getBlockEntity(b)).put(gun("magnum"));
				me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				look(me(s), new Vec3(b.getX() + 0.9, b.getY() + 2.3, b.getZ() - 2.2), new Vec3(b.getX() + 0.9, b.getY() + 0.95, b.getZ() + 0.4));
			});
			ctx.waitTicks(20);
			shot(ctx, "lab_bench_magnum");
			server.runOnServer(s -> ((GunBenchBlockEntity) me(s).level().getBlockEntity(o.offset(0, 0, -4))).put(gun("an94")));
			ctx.waitTicks(15);
			shot(ctx, "lab_bench_an94");

			// Show all in my world: every 1911 version on a stand.
			server.runOnServer(s -> GunGallery.show(me(s), Guns.M1911));
			ctx.waitTicks(60);
			shot(ctx, "lab_gallery_1911");
			LanternRing.LOGGER.info("LAB all done");
		}
	}
}
