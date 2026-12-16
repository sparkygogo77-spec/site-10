package com.sparky.lanternring.test;

import com.sparky.lanternring.client.gunbench.GunLights;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH pictures: each of J's guns in three builds, in the hand, down its sight, kicking, and held by someone seen from the side. {@code -Dlr.scenes=<gun ids>} for some. */
public class GunBenchShotsTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	private static Map<String, String> parts(String... p) {
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < p.length; i += 2) m.put(p[i], p[i + 1]);
		return m;
	}

	/** Three ways to build a gun: light and quick, quiet and steady, loud and far. */
	private static List<Map<String, String>> builds(String gun) {
		boolean rifle = GunParts.rifle(gun), m = gun.equals(Guns.M1911);
		List<Map<String, String>> out = new ArrayList<>();
		out.add(parts("sight", "sight1", "muzzle", "comp1", "grip", rifle ? "fore_angled" : "grip1", "mag", m ? "mag1" : "mag_loop", "laser", "laser2"));
		out.add(parts("sight", "sight3", "muzzle", "silencer1", "grip", rifle ? "fore_upright" : "grip2", "mag", m ? "mag2" : "mag_long", "stock", "stock_light", "light", "light1"));
		out.add(parts("sight", gun.equals("an94") ? "scope_big" : rifle ? "sight1" : "sight2", "muzzle", "comp2", "grip", rifle ? "fore_legs" : "grip3", "mag", m ? "mag3" : "mag_drum", "stock", "stock_heavy", "light", "light2", "laser", "laser3"));
		return out;
	}

	private static void shot(ClientGameTestContext ctx, String name, float delta, int w, int h) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withDeltaTicks(delta).withSize(w, h));
	}

	private static ItemStack gun(String id, Map<String, String> parts) {
		ItemStack s = Guns.stack(id);
		new GunBuild(parts, false, Map.of(), "", false).put(s);
		return s;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000")) server.runCommand(c);
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(140);
				for (int x = -8; x <= 8; x++) for (int z = -26; z <= 8; z++) {
					level.setBlock(o.offset(x, -1, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
					level.setBlock(o.offset(x, 6, z), (Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0 && z > -14 ? Blocks.SEA_LANTERN : Blocks.CONCRETE.white()).defaultBlockState(), 3);
					if (Math.abs(x) == 8 || z == -26 || z == 8) for (int y = 0; y < 6; y++) level.setBlock(o.offset(x, y, z), (z == -26 ? Blocks.STONE_BRICKS : Blocks.DYED_TERRACOTTA.lightBlue()).defaultBlockState(), 2);
				}
				look(p, at(0, 1.62, 4), at(0, 1.6, -20));
			});
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			String only = System.getProperty("lr.scenes", System.getenv().getOrDefault("LR_SCENES", ""));
			for (GunSpec g : Guns.all()) if (only.isEmpty() || List.of(only.split(",")).contains(g.id)) {
				List<Map<String, String>> b = new ArrayList<>();
				b.add(Map.of());
				b.addAll(builds(g.id));
				for (int i = 0; i < b.size(); i++) one(ctx, server, g.id, b.get(i), g.id + "_" + i);
			}
		}
	}

	private static void one(ClientGameTestContext ctx, TestServerContext server, String gun, Map<String, String> parts, String name) {
		server.runCommand("gamemode creative @a");
		server.runOnServer(s -> {
			me(s).level().getEntitiesOfClass(Mannequin.class, me(s).getBoundingBox().inflate(60)).forEach(e -> e.discard());
			me(s).setItemInHand(InteractionHand.MAIN_HAND, gun(gun, parts));
			look(me(s), at(0, 1.62, 4), at(0, 1.6, -20));
		});
		ctx.waitTicks(22);
		shot(ctx, name + "_hand", 1, 854, 480);
		if (parts.containsKey("light")) ctx.runOnClient(mc -> {
			// 🎯 GUNFEEL: the lamp lights blocks only when the Ring Lab's "Gun lamp lights the world" is on (off by default).
			boolean on = com.sparky.lanternring.client.LabSettings.get().lampLight == com.sparky.lanternring.client.LabSettings.LampLight.ON;
			if (on == (GunLights.lit() == 0)) throw new AssertionError("BENCH the lamp of " + name + (on ? " lights nothing" : " lights blocks with Lamp light off"));
		});
		ctx.getInput().pressKey(k -> k.keyAttack);
		ctx.waitTicks(2);
		shot(ctx, name + "_fires", 0.4f, 854, 480);
		ctx.waitTicks(30);
		ctx.getInput().holdKey(k -> k.keyUse);
		ctx.waitTicks(26);
		shot(ctx, name + "_aim", 1, 854, 480);
		ctx.getInput().releaseKey(k -> k.keyUse);
		ctx.waitTicks(8);
		// Someone else with it, from the side, aiming.
		server.runCommand("gamemode spectator @a");
		server.runOnServer(s -> {
			ServerPlayer p = me(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			var m = EntityTypes.MANNEQUIN.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
			Vec3 at = at(0.4, 0, 0);
			m.snapTo(at.x, at.y, at.z, 90, 0);
			m.setYHeadRot(90);
			m.setYBodyRot(90);
			m.setItemInHand(InteractionHand.MAIN_HAND, gun(gun, parts));
			p.level().addFreshEntity(m);
			look(p, at(-0.5, 1.6, 2.6), at(-0.3, 1.3, 0));
		});
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.gui.hud.toggle();
		});
		ctx.waitTicks(10);
		shot(ctx, name + "_side", 1, 640, 480);
		ctx.runOnClient(mc -> mc.gui.hud.toggle());
	}
}
