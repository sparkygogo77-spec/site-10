package com.sparky.lanternring.test;

import com.sparky.lanternring.drinks.Drink;
import com.sparky.lanternring.drinks.Drinks;
import com.sparky.lanternring.drinks.VendingMachineBlock;
import com.sparky.lanternring.drinks.VendingMachineBlockEntity;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🥤 TOOLKIT drinks pictures: the six bottles side by side with their names and drinks; the vending machine from the front,
 * close through its glass, and at night; a sale (the coil turning, the drink falling, the flap pushing it out); a drink held
 * in first and third person.
 */
public class DrinksShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private static final String[] NAMES = {"Fizz Can", "Longneck", "Hip Flask", "Glow Vial", "Bulb Flask", "Moon Canteen"};
	private static final String[] DRINKS = {"Speed II  1:30", "Strength  1:30", "Fire Res + Resist  1:00", "Night Vision  3:00", "Regeneration II  0:20", "Jump II + Slow Fall  1:00"};

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(1600, 900));
	}

	private static void view(ClientGameTestContext ctx, TestServerContext server, String name, Vec3 from, Vec3 at) {
		server.runOnServer(s -> look(me(s), from, at));
		ctx.waitTicks(8);
		shot(ctx, name);
	}

	private static String f(double v) {
		return String.format(Locale.ROOT, "%.3f", v);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				mc.gui.hud.toggle();
				mc.options.renderDistance().set(8);
			});
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				for (BlockPos q : BlockPos.betweenClosed(o.offset(-14, 0, -12), o.offset(14, 10, 14))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
				for (int x = -14; x <= 14; x++) for (int z = -12; z <= 14; z++) level.setBlock(o.offset(x, 0, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
				// A dark backdrop behind the bottles.
				for (int x = -6; x <= 6; x++) for (int y = 1; y <= 4; y++) level.setBlock(o.offset(x, y, -2), Blocks.CONCRETE.gray().defaultBlockState(), 2);
				look(p, Vec3.atCenterOf(o).add(0, 3, 6), Vec3.atCenterOf(o));
			});
			// 1. The six bottles on display, labelled.
			for (int i = 0; i < 6; i++) {
				double x = o.getX() + 0.5 + (i - 2.5) * 1.25, y = o.getY() + 2.25, z = o.getZ() + 0.5;
				String id = "lanternring:" + Drink.values()[i].id;
				server.runCommand("summon minecraft:item_display " + f(x) + " " + f(y) + " " + f(z) + " {item:{id:\"" + id + "\",count:1},item_display:\"gui\",Rotation:[0f,0f],"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.15f,1.15f,1.15f]}}");
				server.runCommand("summon minecraft:text_display " + f(x) + " " + f(y + 0.78) + " " + f(z) + " {text:\"" + (i + 1) + "  " + NAMES[i] + "\",billboard:\"center\",background:1610612736,"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.55f,0.55f,0.55f]}}");
				server.runCommand("summon minecraft:text_display " + f(x) + " " + f(y - 0.9) + " " + f(z) + " {text:\"" + DRINKS[i] + "\",billboard:\"center\",background:1610612736,"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.42f,0.42f,0.42f]}}");
			}
			ctx.waitTicks(30);
			view(ctx, server, "bottles_six", Vec3.atCenterOf(o).add(0, 1.85, 4.6), Vec3.atCenterOf(o).add(0, 1.75, 0));
			view(ctx, server, "bottles_six_side", Vec3.atCenterOf(o).add(-3.2, 2.2, 3.6), Vec3.atCenterOf(o).add(-0.5, 1.4, 0));
			server.runCommand("kill @e[type=minecraft:item_display]");
			server.runCommand("kill @e[type=minecraft:text_display]");

			// 2. The machine, facing north (toward -z), away from the backdrop.
			BlockPos m = o.offset(0, 1, -7);
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				for (int x = -3; x <= 3; x++) for (int y = 0; y <= 4; y++) level.setBlock(m.offset(x, y, 2), Blocks.BRICKS.defaultBlockState(), 2);
				VendingMachineBlock.place(level, m, Direction.NORTH);
				VendingMachineBlock.place(level, m.east(2), Direction.NORTH).setStock(3, 0);
			});
			ctx.waitTicks(20);
			Vec3 mid = Vec3.atBottomCenterOf(m).add(0, 1.0, 0);
			view(ctx, server, "vending_front", mid.add(1.4, 0.6, -3.4), mid);
			view(ctx, server, "vending_close", mid.add(0.15, 0.25, -1.35), mid.add(0.1, 0.1, 0));

			// 3. A sale: pick the Fizz Can, pay with an emerald; pictures as the coil turns, as it falls, as it comes out.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				VendingMachineBlockEntity be = (VendingMachineBlockEntity) p.level().getBlockEntity(m);
				be.select(p, Drink.FIZZ_CAN.ordinal());
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
				be.pay(p, InteractionHand.MAIN_HAND);
				look(p, mid.add(0.6, 0.2, -1.9), mid.add(0.1, -0.1, 0));
			});
			ctx.waitTicks(14);
			shot(ctx, "vending_coil");
			ctx.waitTicks(16);
			shot(ctx, "vending_dispense");
			ctx.waitTicks(15);
			shot(ctx, "vending_bin");
			ctx.waitTicks(5);
			shot(ctx, "vending_out");

			// 4. At night: the sign and the lit cabinet.
			server.runCommand("time set 18000");
			ctx.waitTicks(10);
			view(ctx, server, "vending_night", mid.add(2.2, 0.8, -4.2), mid.add(0.8, 0.2, 0));

			// 5. A drink in the hand: first person, then third person from the front.
			server.runCommand("time set 6000");
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.getInventory().setItem(p.getInventory().getSelectedSlot(), Drinks.stack(Drink.FIZZ_CAN));
				look(p, Vec3.atCenterOf(o).add(0, 1.62 + 0.5, 3), Vec3.atCenterOf(o).add(0, 1.6, -3));
			});
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(20);
			shot(ctx, "drink_hand");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(10);
			shot(ctx, "drink_third");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}
}
