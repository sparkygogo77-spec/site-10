package com.sparky.lanternring.test;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.PortalExit;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.client.LabSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Plays every power on the Green ring the way J plays it (his Ring Lab picks, 12 Dec 2026), each on a fresh
 * piece of land, and photographs each state: forming, held, used, ending. GREEN_ONLY=anvil,saw plays just those.
 */
public class GreenPowerTest implements FabricClientGameTest {
	/** J's saved Ring Lab picks that change how a green power looks (his lanternring-lab.json). */
	private static final Map<String, String> PICKS = Map.ofEntries(Map.entry("ringModel", "P03"), Map.entry("handPose", "KNUCKLES_IN"),
			Map.entry("ringGlow", "MOTES"), Map.entry("beamLook", "C2_BRICK"), Map.entry("blastFx", "SCORCH"),
			Map.entry("flightFx", "HALO"), Map.entry("blockGlow", "CONSTRUCTS"), Map.entry("constructLook", "H1_NEON"),
			Map.entry("wallLook", "BRD_NEON"), Map.entry("drillModel", "D2_TIERED"), Map.entry("constructWarden", "R4B"),
			Map.entry("constructPig", "P3"), Map.entry("wallPose", "P5A"), Map.entry("absorbHold", "R4C"), Map.entry("fpArms", "BIGGER"));
	private static final int HALF = 34, UP = 34, DOWN = 14;
	private ClientGameTestContext ctx;
	private TestSingleplayerContext world;
	private BlockPos home;
	private String scene = "";

	@Override
	public void runTest(ClientGameTestContext c) {
		ctx = c;
		try (TestSingleplayerContext w = ctx.worldBuilder().create()) {
			world = w;
			for (String cmd : List.of("gamemode creative @a", "difficulty normal", "gamerule doDaylightCycle false", "gamerule advance_time false",
					"gamerule doMobSpawning false", "gamerule spawn_mobs false", "time set 1000")) world.getServer().runCommand(cmd);
			ctx.waitTicks(60);
			ctx.runOnClient(mc -> {
				LabSettings lab = LabSettings.get();
				// Nothing over the picture: no coordinator panel, no chat.
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
				PICKS.forEach((field, value) -> {
					try {
						var f = LabSettings.class.getField(field);
						for (Object o : f.getType().getEnumConstants()) if (((Enum<?>) o).name().equals(value)) f.set(lab, o);
					} catch (ReflectiveOperationException e) {
						throw new AssertionError("No Ring Lab row " + field, e);
					}
				});
			});
			server(p -> home = p.blockPosition().above(60));
			List<String> only = Arrays.asList(System.getenv().getOrDefault("GREEN_ONLY", "").split(","));
			Map<String, Runnable> all = new java.util.LinkedHashMap<>();
			all.put("blast", this::blast);
			all.put("beam", this::beam);
			all.put("wall", this::wall);
			all.put("dome", this::dome);
			all.put("bridge", this::bridge);
			all.put("push", this::push);
			all.put("lasso", this::lasso);
			all.put("anvil", this::anvil);
			all.put("deluge", this::deluge);
			all.put("shield", this::shield);
			all.put("portal", this::portal);
			all.put("golem", this::golem);
			all.put("blackhole", this::blackHole);
			all.put("build", this::build);
			all.put("army", this::army);
			all.put("hammer", this::hammer);
			all.put("saw", this::saw);
			all.put("tools", this::tools);
			all.forEach((name, play) -> {
				if (!only.contains("") && !only.contains(name)) return;
				scene = name;
				play.run();
				releaseAll();
			});
		}
	}

	// ---- the powers -------------------------------------------------------------------------

	private void blast() {
		land(RingMode.BLAST, true);
		look(CameraType.THIRD_PERSON_BACK, 0, 4);
		hold();
		shots("form", 3, 6, 12);
		ctx.getInput().pressKey(o -> o.keyAttack);
		shots("bore", 3, 8, 16, 30);
		release();
		ctx.waitTicks(20);
		land(RingMode.BLAST, true);
		look(CameraType.FIRST_PERSON, 0, 4);
		hold();
		shots("fp_form", 6, 16);
		ctx.getInput().pressKey(o -> o.keyAttack);
		shots("fp_bore", 4, 14, 40);
		release();
	}

	private void beam() {
		land(RingMode.BEAM, true);
		look(CameraType.FIRST_PERSON, 0, 2);
		tap();
		shots("fp", 2, 5, 10);
		ctx.waitTicks(20);
		hold();
		shots("fp_charge", 4, 12);
		release();
		shots("fp_charged", 2, 6, 14);
		land(RingMode.BEAM, true);
		look(CameraType.THIRD_PERSON_BACK, 25, 6);
		hold();
		ctx.waitTicks(14);
		release();
		shots("tp_charged", 2, 6, 14);
	}

	private void wall() {
		land(RingMode.WALL, false);
		look(CameraType.THIRD_PERSON_BACK, 0, 22);
		hold();
		for (int i = 0; i < 10; i++) {
			ctx.getInput().lookAt(i * 2.5f, 22f - i * 2.5f);
			ctx.waitTicks(1);
		}
		shots("form", 2, 10);
		release();
		shots("stand", 20);
		tap();
		shots("end", 3, 8);
	}

	private void dome() {
		land(RingMode.DOME, false);
		look(CameraType.FIRST_PERSON, 0, 0);
		hold();
		shots("fp", 2, 6, 20);
		look(CameraType.THIRD_PERSON_BACK, 0, 10);
		shots("tp", 6);
		ctx.getInput().holdKey(o -> o.keyShift);
		shots("wide", 12);
		ctx.getInput().releaseKey(o -> o.keyShift);
		release();
		shots("end", 2, 6);
	}

	private void bridge() {
		land(RingMode.BRIDGE, false);
		server(p -> {
			for (int x = -12; x <= 12; x++) for (int z = 2; z < 12; z++) for (int y = -DOWN + 2; y < 0; y++) set(p, x, y, z, Blocks.AIR.defaultBlockState());
		});
		look(CameraType.THIRD_PERSON_BACK, 0, 30);
		hold();
		shots("aim", 6);
		hold(false);
		ctx.getInput().lookAt(0f, 12f);
		shots("form", 8, 24);
		ctx.getInput().releaseKey(o -> o.keyAttack);
		release();
		look(CameraType.FIRST_PERSON, 0, 22);
		shots("fp", 6);
		tap();
		shots("end", 4, 9);
	}

	private void push() {
		land(RingMode.PUSH, false);
		for (int[] at : new int[][] {{3, 5}, {-4, 4}, {0, 7}, {5, 0}}) mob("pig", at[0], at[1], "");
		look(CameraType.THIRD_PERSON_BACK, 0, 18);
		ctx.waitTicks(5);
		tap();
		shots("tp", 1, 3, 6, 10, 18);
		look(CameraType.FIRST_PERSON, 0, 5);
		ctx.waitTicks(20);
		tap();
		shots("fp", 2, 5, 9);
	}

	private void lasso() {
		land(RingMode.TETHER, false);
		mob("pig", 0, 11, "{NoAI:1b}");
		look(CameraType.THIRD_PERSON_BACK, 0, 4);
		ctx.waitTicks(5);
		hold();
		shots("catch", 2, 6, 14, 34);
		ctx.getInput().lookAt(60f, -12f);
		shots("swing", 4);
		ctx.getInput().lookAt(0f, -20f);
		ctx.waitTicks(3);
		release();
		shots("throw", 3, 12);
	}

	private void anvil() {
		for (int level = 0; level < 4; level++) {
			land(RingMode.ANVIL, false);
			server(p -> p.getMainHandItem().set(ModComponents.ANVIL_SIZE, 1));
			look(CameraType.THIRD_PERSON_BACK, 0, level == 0 ? 8 : 5);
			hold();
			for (int i = 0; i < level; i++) {
				ctx.waitTicks(3);
				ctx.getInput().pressKey(o -> o.keyAttack);
			}
			ctx.waitTicks(10);
			shots("l" + level + "_aim", 1);
			release();
			ctx.getInput().lookAt(0f, -8f);
			shots("l" + level, 6, 12, 18, 26, 34);
			ctx.getInput().lookAt(0f, 8f);
			shots("l" + level + "_rest", 6, 40);
		}
	}

	private void deluge() {
		land(RingMode.DELUGE, false);
		for (int[] at : new int[][] {{4, 18}, {-6, 16}, {0, 12}}) mob("pig", at[0], at[1], "");
		look(CameraType.THIRD_PERSON_BACK, 0, 6);
		hold();
		shots("aim", 12);
		release();
		shots("drop", 2, 5, 8, 12, 18, 30);
		hold(false);
		shots("recall", 3, 8, 16);
		ctx.getInput().releaseKey(o -> o.keyAttack);
	}

	private void shield() {
		land(RingMode.SHIELD, false);
		look(CameraType.FIRST_PERSON, 0, 0);
		hold();
		shots("fp", 2, 6, 14);
		look(CameraType.THIRD_PERSON_FRONT, 0, 5);
		shots("front", 6);
		look(CameraType.THIRD_PERSON_BACK, 0, 5);
		world.getServer().runCommand("execute at @p run summon arrow ~ ~1.4 ~14 {Motion:[0.0,0.05,-1.8]}");
		shots("arrow", 4, 7, 10);
		release();
		shots("end", 2, 5);
	}

	private void portal() {
		land(RingMode.PORTAL, false);
		server(p -> p.getMainHandItem().set(ModComponents.PORTAL_EXIT, new PortalExit(GlobalPos.of(p.level().dimension(), home.offset(12, 0, 14)), 180f)));
		look(CameraType.FIRST_PERSON, 0, 25);
		tap();
		shots("fp", 1, 4, 10);
		look(CameraType.THIRD_PERSON_BACK, -25, 6);
		shots("tp", 12);
	}

	private void golem() {
		land(RingMode.GOLEM, false);
		server(p -> {
			for (int i = 0; i < 24; i++) p.level().addFreshEntity(new ItemEntity(p.level(), p.getX() - 4 + i % 6 * 1.4, p.getY() + 0.4, p.getZ() + 5 + i / 6,
					new ItemStack(i % 3 == 0 ? Items.COBBLESTONE : i % 3 == 1 ? Items.OAK_LOG : Items.IRON_INGOT, 64)));
		});
		look(CameraType.THIRD_PERSON_BACK, 0, 12);
		tap();
		shots("summon", 3, 10, 25, 50, 80);
		look(CameraType.FIRST_PERSON, 0, 5);
		tap();
		shots("leave", 10, 30);
	}

	private void blackHole() {
		land(RingMode.BLACK_HOLE, false);
		server(p -> p.getMainHandItem().set(ModComponents.BLACK_HOLE_SIZE, 1));
		for (int[] at : new int[][] {{4, 18}, {-6, 16}, {3, 10}}) mob("pig", at[0], at[1], "");
		look(CameraType.THIRD_PERSON_BACK, 0, 8);
		hold();
		ctx.waitTicks(3);
		ctx.getInput().pressKey(o -> o.keyAttack);
		shots("aim", 8);
		release();
		shots("open", 3, 8, 16, 40, 80, 118, 126, 132);
	}

	private void build() {
		land(RingMode.BUILD, false);
		server(p -> {
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
			p.teleportTo(p.getX(), p.getY() + 10, p.getZ());
		});
		look(CameraType.FIRST_PERSON, 0, 42);
		ctx.waitTicks(10);
		hold();
		shots("area", 12, 40);
		release();
		shots("plan", 10, 40, 70);
		tap();
		shots("form", 8, 30, 70, 150);
	}

	private void army() {
		for (int who = 0; who < 3; who++) {
			land(RingMode.ARMY, false);
			world.getServer().runOnServer(s -> player(s).getMainHandItem().remove(ModComponents.ARMY_TYPE));
			look(CameraType.THIRD_PERSON_BACK, 0, 25);
			hold();
			ctx.waitTicks(4);
			for (int i = 0; i < who; i++) {
				ctx.getInput().pressKey(o -> o.keyAttack);
				ctx.waitTicks(3);
			}
			shots("a" + who + "_aim", 8);
			release();
			ctx.getInput().lookAt(0f, who == 1 ? -8f : 10f);
			shots("a" + who + "_form", 3, 8, 16, 40);
			mob("husk", 3, 12, "");
			mob("husk", -3, 14, "");
			shots("a" + who + "_fight", 15, 30, 45);
		}
	}

	private void hammer() {
		land(RingMode.HAMMER, false);
		for (int[] at : new int[][] {{1, 16}, {-2, 15}, {4, 17}}) mob("husk", at[0], at[1], "{NoAI:1b}");
		look(CameraType.THIRD_PERSON_BACK, 0, 9);
		hold();
		shots("aim", 10);
		release();
		shots("leap", 2, 5, 9, 13, 17, 21, 25, 32);
		land(RingMode.HAMMER, false);
		look(CameraType.FIRST_PERSON, 0, 9);
		hold();
		ctx.waitTicks(10);
		release();
		shots("fp", 3, 8, 13, 18, 22);
	}

	private void saw() {
		land(RingMode.SAW, true);
		look(CameraType.THIRD_PERSON_BACK, 0, 18);
		ctx.getInput().holdKey(o -> o.keyUse);
		ctx.waitTicks(4);
		for (int i = 0; i < 6; i++) {
			ctx.getInput().lookAt(0f, 18f - i * 2f);
			ctx.waitTicks(1);
		}
		shots("form", 1, 4, 8);
		hold(false);
		shots("cut", 4, 10, 20, 34);
		ctx.getInput().releaseKey(o -> o.keyAttack);
		release();
		shots("end", 2, 6);
	}

	private void tools() {
		land(RingMode.TOOLS, true);
		look(CameraType.FIRST_PERSON, 0, 10);
		tap();
		ctx.waitTicks(10);
		for (int slot = 1; slot <= 6; slot++) {
			int s = slot;
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(s));
			ctx.waitTicks(22);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			shots("fp" + slot, 1);
			ctx.getInput().pressKey(o -> o.keyAttack);
			shots("fp" + slot + "_swing", 2);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			shots("tp" + slot, 12);
		}
	}

	// ---- the stage --------------------------------------------------------------------------

	/** A fresh field of grass, earth and stone in open air, with a hill 14 blocks ahead when asked, and the ring set. */
	private void land(RingMode mode, boolean hill) {
		releaseAll();
		world.getServer().runCommand("kill @e[type=!player]");
		server(p -> {
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
			p.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
			for (int x = -HALF; x <= HALF; x++)
				for (int z = -12; z <= 56; z++)
					for (int y = -DOWN; y <= UP; y++) {
						boolean inHill = hill && z >= 14 && z < 30 && y >= 0 && y < 9 - Math.abs(x) / 3;
						set(p, x, y, z, inHill ? (y == 8 - Math.abs(x) / 3 ? Blocks.GRASS_BLOCK : (x + y + z) % 7 == 0 ? Blocks.DIRT : Blocks.STONE).defaultBlockState()
								: y < -4 ? Blocks.STONE.defaultBlockState() : y < -1 ? Blocks.DIRT.defaultBlockState()
								: y == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
					}
			ItemStack ring = Corps.GREEN.ring();
			ring.set(ModComponents.MODE, mode.ordinal());
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, ring);
		});
		ctx.waitTicks(14);
	}

	private void set(ServerPlayer p, int x, int y, int z, BlockState state) {
		BlockPos at = home.offset(x, y, z);
		if (p.level().getBlockState(at) != state) p.level().setBlock(at, state, 2);
	}

	private void mob(String type, int x, int z, String nbt) {
		world.getServer().runCommand("summon " + type + " " + (home.getX() + x + 0.5) + " " + home.getY() + " " + (home.getZ() + z + 0.5) + " " + nbt);
	}

	/** One picture at each tick count after now, named scene_state_tick. */
	private void shots(String state, int... ticks) {
		int waited = 0;
		for (int t : ticks) {
			ctx.waitTicks(t - waited);
			waited = t;
			ctx.takeScreenshot("g_" + scene + "_" + state + "_" + (t < 10 ? "00" : t < 100 ? "0" : "") + t);
		}
	}

	private void look(CameraType cam, float yaw, float pitch) {
		ctx.runOnClient(mc -> mc.options.setCameraType(cam));
		ctx.getInput().lookAt(yaw, pitch);
		ctx.waitTicks(4);
	}

	private void tap() {
		ctx.getInput().pressKey(o -> o.keyUse);
	}

	private void hold() {
		ctx.getInput().holdKey(o -> o.keyUse);
	}

	private void hold(boolean use) {
		if (use) hold();
		else ctx.getInput().holdKey(o -> o.keyAttack);
	}

	private void release() {
		ctx.getInput().releaseKey(o -> o.keyUse);
	}

	private void releaseAll() {
		ctx.getInput().releaseKey(o -> o.keyUse);
		ctx.getInput().releaseKey(o -> o.keyAttack);
		ctx.waitTicks(4);
	}

	private void server(Consumer<ServerPlayer> what) {
		world.getServer().runOnServer(s -> what.accept(player(s)));
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
