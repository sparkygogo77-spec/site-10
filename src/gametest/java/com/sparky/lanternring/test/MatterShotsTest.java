package com.sparky.lanternring.test;

import com.sparky.lanternring.client.wound.Gibs;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 🧲 MODMERGE pictures: the player pulls the trigger himself, with the 1911 and the Deagle, at a zombie's head, body and leg. */
public class MatterShotsTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
	}

	private static Mob zombie(ServerLevel level, Vec3 at) {
		Mob e = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		e.setYHeadRot(0);
		e.yBodyRot = e.yBodyRotO = e.yHeadRotO = 0;
		e.setBaby(false);
		for (var s : net.minecraft.world.entity.EquipmentSlot.values()) e.setItemSlot(s, net.minecraft.world.item.ItemStack.EMPTY);
		e.setNoAi(true);
		e.setPersistenceRequired();
		level.addFreshEntity(e);
		return e;
	}

	private static void clear(ServerPlayer p) {
		net.minecraft.client.Minecraft.getInstance().execute(com.sparky.lanternring.client.wound.WoundClient::sweep);
		p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(60)).forEach(e -> e.discard());
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withDeltaTicks(0.5f).withSize(854, 480));
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000", "gamerule show_advancement_messages false", "effect give @a night_vision infinite 0 true")) server.runCommand(c);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(140);
				for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
					level.setBlock(o.offset(x, -1, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
					level.setBlock(o.offset(x, 7, z), (Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0 ? Blocks.SEA_LANTERN : Blocks.CONCRETE.white()).defaultBlockState(), 3);
					boolean wall = Math.abs(x) == 10 || Math.abs(z) == 10;
					for (int y = 0; y < 7; y++) if (wall) level.setBlock(o.offset(x, y, z), Blocks.DYED_TERRACOTTA.lightBlue().defaultBlockState(), 2);
				}
				look(p, at(0, 1.62, 2.4), at(0, 1.5, 0));
			});
			ctx.waitTicks(60);
			for (String gun : List.of(Guns.M1911, "deagle")) {
				String n = gun.equals(Guns.M1911) ? "1911" : gun;
				server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(gun)));
				ctx.waitTicks(25);
				for (BodyPart part : List.of(BodyPart.HEAD_LEFT, BodyPart.HEAD_RIGHT, BodyPart.JAW, BodyPart.CHEST, BodyPart.BELLY, BodyPart.UPPER_LEG_LEFT)) scene(ctx, server, n, part);
			}
			load(ctx, server);
		}
	}

	private static void scene(ClientGameTestContext ctx, TestServerContext server, String n, BodyPart part) {
		Mob[] z = new Mob[1];
		server.runOnServer(s -> {
			clear(me(s));
			z[0] = zombie(me(s).level(), at(0, 0, 0));
			look(me(s), at(0.5, 1.62, 2.4), BodyMap.middle(z[0], part));
		});
		// For the picture it stays up: what the round did to it can be seen.
		if (!part.leg()) server.runOnServer(s -> z[0].setPermanentlyInvulnerable(true));
		ctx.waitTicks(14);
		ctx.getInput().pressKey(k -> k.keyAttack);
		String name = n + "_" + part.key();
		for (int i = 1; i <= 4; i++) {
			ctx.waitTicks(2);
			shot(ctx, name + "_" + i);
		}
		server.runOnServer(s -> System.out.printf("[matter] %s: alive %s, head %d blocks gone, holes %s, speed %.2f%n", name, z[0].isAlive(), Long.bitCount(Wounds.of(z[0]).head), Wounds.of(z[0]).holes.stream().map(h -> h.look() + "/" + h.size()).toList(), Wounds.of(z[0]).speed()));
		ctx.runOnClient(mc -> System.out.printf("[matter] %s: %d pieces%n", name, Gibs.count()));
		if (part.leg()) {
			// Let go, it walks past him: the limp.
			Vec3[] was = new Vec3[1];
			server.runOnServer(s -> {
				look(me(s), at(0.8, 1.62, 4), at(0.8, 1, 0));
				z[0].setNoAi(false);
			});
			ctx.waitTicks(5);
			server.runOnServer(s -> {
				was[0] = z[0].position();
				z[0].getNavigation().moveTo(o.getX() + 6, o.getY(), o.getZ() + 0.5, 1);
			});
			for (int i = 1; i <= 6; i++) {
				ctx.waitTicks(5);
				shot(ctx, name + "_limp_" + i);
			}
			server.runOnServer(s -> System.out.printf("[matter] %s: walked %.2f blocks in 30 ticks%n", name, z[0].position().distanceTo(was[0])));
			return;
		}
		// What lies behind it, and its back.
		server.runOnServer(s -> look(me(s), at(1.5, 2.0, -2.2), at(0, part.head() ? 1.4 : 1.0, -0.3)));
		ctx.waitTicks(5);
		shot(ctx, name + "_behind");
	}

	/** Twelve heads one after the other: the pieces stay under their cap and the frames keep coming. */
	private static void load(ClientGameTestContext ctx, TestServerContext server) {
		for (int i = 0; i < 12; i++) {
			server.runOnServer(s -> {
				Mob z = zombie(me(s).level(), at(0, 0, 0));
				look(me(s), at(0.5, 1.62, 2.4), BodyMap.middle(z, BodyPart.HEAD_RIGHT));
			});
			ctx.waitTicks(8);
			ctx.getInput().pressKey(k -> k.keyAttack);
			ctx.waitTicks(4);
			ctx.runOnClient(mc -> {
				if (Gibs.count() > Gibs.MAX) throw new AssertionError(Gibs.count() + " pieces");
				System.out.printf("[matter] load: %d pieces, %d fps%n", Gibs.count(), mc.getFps());
			});
			if (i % 5 == 4) server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("deagle")));
		}
		shot(ctx, "twelve_heads");
	}
}
