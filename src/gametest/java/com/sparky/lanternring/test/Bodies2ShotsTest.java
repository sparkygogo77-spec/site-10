package com.sparky.lanternring.test;

import com.sparky.lanternring.body.SwayState;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🤸 BODIES2 pictures (J's job 7): a zombie, a villager and an iron golem (the heavy one) each hit with a Deagle from the front,
 * the side, behind, in the head and in the legs, a moment after the round and at the most it leans; a zombie taking four
 * pistol rounds in a row, harder each time; a villager knocked over by a sniper round, down and getting up; and a villager
 * killed by a pistol and by a Deagle, thrown and sliding. Real rounds; the balance comes from the server like any player's.
 */
public class Bodies2ShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private final List<String> notes = new ArrayList<>();

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static Mob spawn(ServerLevel level, EntityType<? extends Mob> type, Vec3 at, boolean tough) {
		Mob e = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		e.setYHeadRot(0);
		e.setYBodyRot(0);
		e.yBodyRotO = e.yHeadRotO = 0;
		e.setNoAi(false);
		if (tough) e.setPermanentlyInvulnerable(true);
		e.setSilent(true);
		e.setPersistenceRequired();
		e.addTag("lanternring.corps_rolled");
		level.addFreshEntity(e);
		return e;
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
	}

	private static void clear(ServerPlayer p) {
		net.minecraft.client.Minecraft.getInstance().execute(com.sparky.lanternring.client.wound.WoundClient::sweep);
		p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(90)).forEach(Entity::discard);
		p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(90)).forEach(Entity::discard);
	}

	/** A round into the middle of a part, along {@code dir}. */
	private static void shoot(LivingEntity e, BodyPart part, Vec3 dir, String gun) {
		Vec3 to = BodyMap.middle(e, part);
		Ballistics.fire((ServerLevel) e.level(), null, Guns.byId(gun), false, 1, to.subtract(dir.scale(1.5)), dir);
	}

	private static BodyPart pick(LivingEntity e, String where) {
		var has = BodyMap.parts(e).keySet();
		BodyPart[] want = switch (where) {
			case "head" -> new BodyPart[] {BodyPart.FOREHEAD, BodyPart.HEAD_LEFT, BodyPart.HEAD_RIGHT, BodyPart.JAW};
			case "legs" -> new BodyPart[] {BodyPart.UPPER_LEG_LEFT, BodyPart.LOWER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT, BodyPart.LOWER_LEG_RIGHT};
			default -> new BodyPart[] {BodyPart.CHEST, BodyPart.BELLY};
		};
		for (BodyPart b : want) if (has.contains(b)) return b;
		return has.iterator().next();
	}

	private void shot(ClientGameTestContext ctx, TestServerContext server, String name, Mob[] e) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(560, 480));
		String s = server.computeOnServer(x -> {
			SwayState w = e[0] == null ? null : SwayState.of(e[0]);
			return w == null ? "none" : String.format(java.util.Locale.ROOT, "lean %.2f phase %d heat %.1f", w.angle(), w.phase(), w.heat());
		});
		notes.add(name + ": " + s);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : List.of("gamemode spectator @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000", "effect give @a night_vision infinite 0 true"))
				server.runCommand(c);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(140);
				// A lit room with a roof, a plain floor with a grid to read the lean and slide against.
				for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
					level.setBlock(o.offset(x, -1, z), (Math.floorMod(x + z, 2) == 0 ? Blocks.CONCRETE.lightGray() : Blocks.CONCRETE.white()).defaultBlockState(), 2);
					level.setBlock(o.offset(x, 9, z), (Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0 ? Blocks.SEA_LANTERN : Blocks.CONCRETE.white()).defaultBlockState(), 3);
					boolean wall = Math.abs(x) == 16 || Math.abs(z) == 16;
					for (int y = 0; y < 9; y++) level.setBlock(o.offset(x, y, z), wall ? Blocks.DYED_TERRACOTTA.lightBlue().defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
					if (!wall && Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0) level.setBlock(o.offset(x, 8, z), Blocks.LIGHT.defaultBlockState(), 3);
				}
				look(p, at(4.2, 2.2, 4.2), at(0, 1, 0));
			});
			ctx.waitTicks(60);
			angles(ctx, server);
			buildup(ctx, server);
			knockdown(ctx, server);
			deaths(ctx, server);
			System.out.println("[BODIES2] " + String.join("\n[BODIES2] ", notes));
		}
	}

	/** Each of three bodies from five ways: a picture as the round goes in, and one at the most it leans. */
	private void angles(ClientGameTestContext ctx, TestServerContext server) {
		record Way(String name, String where, Vec3 dir) {
		}
		List<Way> ways = List.of(new Way("front", "chest", new Vec3(0, 0, -1)), new Way("side", "chest", new Vec3(1, 0, 0)), new Way("back", "chest", new Vec3(0, 0, 1)),
				new Way("head", "head", new Vec3(0, 0, -1)), new Way("legs", "legs", new Vec3(0, 0, -1)));
		for (EntityType<? extends Mob> type : List.of(EntityTypes.ZOMBIE, EntityTypes.VILLAGER, EntityTypes.IRON_GOLEM)) {
			String kind = type == EntityTypes.ZOMBIE ? "zombie" : type == EntityTypes.VILLAGER ? "villager" : "golem";
			for (Way w : ways) {
				Mob[] e = new Mob[1];
				server.runOnServer(s -> {
					clear(me(s));
					e[0] = spawn(me(s).level(), type, at(0, 0, 0), true);
					// Seen across the way the round goes, so the lean shows.
					boolean across = w.dir.x != 0;
					look(me(s), across ? at(0.6, 1.9, 5.2) : at(5.2, 1.9, 0.6), at(0, e[0].getBbHeight() * 0.55, 0));
				});
				ctx.waitTicks(15);
				server.runOnServer(s -> shoot(e[0], pick(e[0], w.where), w.dir, "deagle"));
				ctx.waitTicks(2);
				shot(ctx, server, kind + "_" + w.name + "_1_hit", e);
				ctx.waitTicks(5);
				shot(ctx, server, kind + "_" + w.name + "_2_most", e);
				ctx.waitTicks(14);
				shot(ctx, server, kind + "_" + w.name + "_3_after", e);
			}
		}
	}

	/** A zombie taking four pistol rounds in a row, each rocking it more. */
	private void buildup(ClientGameTestContext ctx, TestServerContext server) {
		Mob[] e = new Mob[1];
		server.runOnServer(s -> {
			clear(me(s));
			e[0] = spawn(me(s).level(), EntityTypes.ZOMBIE, at(0, 0, 0), true);
			look(me(s), at(5.2, 1.9, 0.8), at(0, 1.1, 0));
		});
		ctx.waitTicks(15);
		for (int i = 1; i <= 4; i++) {
			server.runOnServer(s -> shoot(e[0], BodyPart.CHEST, new Vec3(0, 0, -1), Guns.M1911));
			ctx.waitTicks(5);
			shot(ctx, server, "buildup_" + i, e);
			ctx.waitTicks(9);
		}
	}

	/** A sniper round knocks a villager over: going, down, getting up, up. */
	private void knockdown(ClientGameTestContext ctx, TestServerContext server) {
		Mob[] e = new Mob[1];
		server.runOnServer(s -> {
			clear(me(s));
			e[0] = spawn(me(s).level(), EntityTypes.VILLAGER, at(0, 0, 0), true);
			look(me(s), at(5.5, 2.2, -1.5), at(0, 0.8, -1.5));
		});
		ctx.waitTicks(15);
		server.runOnServer(s -> shoot(e[0], BodyPart.CHEST, new Vec3(0, 0, -1), "awm"));
		int[] at = {4, 16, 40};
		int was = 0;
		for (int i = 0; i < at.length; i++) {
			ctx.waitTicks(at[i] - was);
			was = at[i];
			shot(ctx, server, "knockdown_" + (i + 1), e);
		}
		for (int t = 0; t < 160; t += 5) {
			ctx.waitTicks(5);
			int phase = server.computeOnServer(s -> SwayState.of(e[0]) == null ? 0 : SwayState.of(e[0]).phase());
			if (phase == SwayState.GETS_UP) {
				ctx.waitTicks(6);
				shot(ctx, server, "knockdown_4_getting_up", e);
				break;
			}
		}
		ctx.waitTicks(30);
		shot(ctx, server, "knockdown_5_up", e);
	}

	/** Killed: a pistol slides the body, a Deagle throws it. */
	private void deaths(ClientGameTestContext ctx, TestServerContext server) {
		for (String gun : List.of(Guns.M1911, "deagle")) {
			Mob[] e = new Mob[1];
			server.runOnServer(s -> {
				clear(me(s));
				e[0] = spawn(me(s).level(), EntityTypes.VILLAGER, at(0, 0, 3), false);
				look(me(s), at(6.5, 2.6, 0), at(0, 0.6, -0.5));
			});
			ctx.waitTicks(15);
			server.runOnServer(s -> {
				e[0].setHealth(1);
				shoot(e[0], BodyPart.CHEST, new Vec3(0, 0, -1), gun);
			});
			String name = gun.equals("deagle") ? "death_deagle_" : "death_pistol_";
			ctx.waitTicks(3);
			shot(ctx, server, name + "1", e);
			ctx.waitTicks(7);
			shot(ctx, server, name + "2", e);
			ctx.waitTicks(30);
			shot(ctx, server, name + "3", e);
			double moved = server.computeOnServer(s -> at(0, 0, 3).z - e[0].getZ());
			notes.add(name + "slid " + String.format(java.util.Locale.ROOT, "%.2f", moved) + " blocks");
		}
	}
}
