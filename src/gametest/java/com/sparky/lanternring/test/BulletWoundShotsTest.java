package com.sparky.lanternring.test;

import com.sparky.lanternring.client.wound.Drops;
import com.sparky.lanternring.client.wound.Gibs;
import com.sparky.lanternring.client.wound.GunKick;
import com.sparky.lanternring.client.wound.Holes;
import com.sparky.lanternring.client.wound.ShotFx;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Zombies;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** 🩸 BULLETWOUND pictures: every head piece gone, the flank and its limp, cut limbs, blood, a hole in each kind of block, the guns in the hand. Bodies are hit by real rounds. */
public class BulletWoundShotsTest implements FabricClientGameTest {
	private static BlockPos o;

	private record Aim(String name, float x, float y, float z, float dx, float dy, float dz) {
	}

	/** Where each round goes into the head (0..1 from its own left, from below, from the face) and which way. */
	private static final List<Aim> HEADS = List.of(new Aim("left", 0.16f, 0.55f, 0, 0, 0, 1), new Aim("right", 0.84f, 0.55f, 0, 0, 0, 1), new Aim("forehead", 0.5f, 0.86f, 0, 0, 0.1f, 1),
			new Aim("crown", 0.5f, 1, 0.3f, 0, -0.18f, 1), new Aim("jaw", 0.5f, 0.1f, 0, 0, 0, 1), new Aim("back", 0.4f, 0.5f, 0, 0.1f, 0.08f, 1));

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static <T extends Mob> T spawn(ServerLevel level, EntityType<T> type, Vec3 at, float yaw, boolean ai) {
		T e = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, yaw, 0);
		e.setYHeadRot(yaw);
		e.setYBodyRot(yaw);
		e.yBodyRotO = e.yHeadRotO = yaw;
		e.setNoAi(!ai);
		e.setPermanentlyInvulnerable(true);
		e.setSilent(true);
		e.setPersistenceRequired();
		if (e instanceof com.sparky.lanternring.zombies.Rotwalker) state(e, com.sparky.lanternring.zombies.Rotwalker.IDLE);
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
		p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(90)).forEach(e -> e.discard());
		p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(90)).forEach(e -> e.discard());
	}

	/** A round at a place of the head. */
	private static void head(LivingEntity e, Aim a) {
		for (BodyMap.Vol v : BodyMap.volumes(e)) {
			boolean jaw = a.name.equals("jaw") && v.limb() == BodyMap.JAW;
			if (v.limb() != BodyMap.HEAD && !jaw || a.name.equals("jaw") && v.node() >= 0 && !jaw) continue;
			float[] b = v.box();
			Vector3f in = new Vector3f(b[0] + (b[3] - b[0]) * a.x, b[1] + (b[4] - b[1]) * (jaw ? 0.5f : a.y), b[2] + (b[5] - b[2]) * a.z), d = new Vector3f(a.dx, a.dy, a.dz);
			v.to().transformPosition(in);
			v.to().transformDirection(d).normalize();
			Vec3 dir = new Vec3(d.x, d.y, d.z);
			Ballistics.fire((ServerLevel) e.level(), null, Guns.byId(Guns.M1911), false, 1, e.position().add(in.x, in.y, in.z).subtract(dir.scale(1.2)), dir);
			return;
		}
	}

	/** A round into the middle of a part: from its front, or {@code yaw} degrees round toward its own left. */
	private static void part(LivingEntity e, BodyPart p, float yaw, String gun) {
		Vec3 to = BodyMap.middle(e, p), dir = Vec3.directionFromRotation(0, e.yBodyRot + 180 - yaw);
		Ballistics.fire((ServerLevel) e.level(), null, Guns.byId(gun), false, 1, to.subtract(dir.scale(1.4)), dir);
	}

	private static void shot(ClientGameTestContext ctx, String name, float delta, int w, int h) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withDeltaTicks(delta).withSize(w, h));
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			server.runCommand("effect give @a night_vision infinite 0 true");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(140);
				// A lit room: a roof so the dead do not burn, a plain floor and walls.
				for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
					level.setBlock(o.offset(x, -1, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
					level.setBlock(o.offset(x, 8, z), (Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0 ? Blocks.SEA_LANTERN : Blocks.CONCRETE.white()).defaultBlockState(), 3);
					boolean wall = Math.abs(x) == 14 || Math.abs(z) == 14;
					for (int y = 0; y < 8; y++) if (wall) level.setBlock(o.offset(x, y, z), Blocks.DYED_TERRACOTTA.lightBlue().defaultBlockState(), 2);
					if (!wall && Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0) level.setBlock(o.offset(x, 7, z), Blocks.LIGHT.defaultBlockState(), 3);
				}
				look(p, at(0, 2, 4), at(0, 1.6, 0));
			});
			ctx.waitTicks(60);
			String only = System.getProperty("lr.scenes", "abcde");
			if (only.contains("a")) heads(ctx, server);
			if (only.contains("b")) flank(ctx, server);
			if (only.contains("c")) others(ctx, server);
			if (only.contains("d")) blocks(ctx, server);
			if (only.contains("e")) hands(ctx, server);
		}
	}

	private static void heads(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		for (String kind : List.of("zombie", "rotwalker")) for (Aim a : HEADS) {
			LivingEntity[] e = new LivingEntity[1];
			server.runOnServer(s -> {
				clear(me(s));
				e[0] = kind.equals("zombie") ? spawn(me(s).level(), EntityTypes.ZOMBIE, at(0, 0, 0), 0, false) : spawn(me(s).level(), Zombies.ROTWALKER, at(0, 0, 0), 0, false);
				look(me(s), at(0.5, 1.95, 2.1), at(0, 1.7, 0));
			});
			ctx.waitTicks(12);
			server.runOnServer(s -> head(e[0], a));
			ctx.waitTicks(3);
			shot(ctx, kind + "_head_" + a.name + "_air", 0.5f, 600, 600);
			ctx.waitTicks(24);
			server.runOnServer(s -> look(me(s), at(0.25, 1.85, 1.35), at(0, 1.72, 0)));
			ctx.waitTicks(4);
			shot(ctx, kind + "_head_" + a.name + "_front", 1, 480, 480);
			// From the side the piece went from.
			double side = a.name.equals("right") ? -1 : 1;
			boolean behind = a.name.equals("back"), over = a.name.equals("crown") || a.name.equals("forehead");
			server.runOnServer(s -> look(me(s), at((behind ? 0.8 : 1.3) * side, over ? 2.45 : 1.95, behind ? -1.1 : over ? -0.35 : 0.25), at(0, 1.72, 0)));
			ctx.waitTicks(4);
			shot(ctx, kind + "_head_" + a.name + "_side", 1, 480, 480);
		}
		// A second round takes more.
		LivingEntity[] e = new LivingEntity[1];
		server.runOnServer(s -> {
			clear(me(s));
			e[0] = spawn(me(s).level(), EntityTypes.ZOMBIE, at(0, 0, 0), 0, false);
			look(me(s), at(0.6, 1.9, 1.3), at(0, 1.7, 0));
		});
		ctx.waitTicks(10);
		server.runOnServer(s -> head(e[0], HEADS.get(0)));
		ctx.waitTicks(6);
		server.runOnServer(s -> head(e[0], HEADS.get(2)));
		ctx.waitTicks(20);
		shot(ctx, "zombie_head_two_shots", 1, 480, 480);
	}

	private static void flank(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		for (String kind : List.of("zombie", "rotwalker")) for (boolean both : new boolean[] {false, true}) {
			String name = kind + (both ? "_both_flanks" : "_flank");
			Mob[] e = new Mob[1];
			server.runOnServer(s -> {
				clear(me(s));
				e[0] = kind.equals("zombie") ? spawn(me(s).level(), EntityTypes.ZOMBIE, at(-5, 0, 0), -90, false) : spawn(me(s).level(), Zombies.ROTWALKER, at(-5, 0, 0), -90, false);
				look(me(s), at(-2.9, 1.5, -0.7), at(-5, 0.95, 0));
			});
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				// Into its own left side (toward the camera), and for the other picture the right one too.
				part(e[0], BodyPart.SIDE_LEFT, 75, Guns.M1911);
				if (both) part(e[0], BodyPart.SIDE_RIGHT, -75, Guns.M1911);
			});
			ctx.waitTicks(20);
			shot(ctx, name + "_stand_front", 1, 520, 640);
			server.runOnServer(s -> look(me(s), at(-4.9, 1.35, -2.1), at(-5, 0.95, 0)));
			ctx.waitTicks(3);
			shot(ctx, name + "_stand_side", 1, 520, 640);
			server.runOnServer(s -> {
				if (kind.equals("zombie")) {
					e[0].setNoAi(false);
					e[0].getNavigation().moveTo(at(8, 0, 0).x, at(8, 0, 0).y, at(8, 0, 0).z, 1);
				} else walks(e[0], both);
			});
			for (int i = 0; i < 3; i++) {
				// Out of a round a Rotwalker has no mind of its own: it is moved along at the speed its wounds leave it.
				for (int t = 0; t < (i == 0 ? 25 : 6); t++) {
					if (kind.equals("rotwalker")) server.runOnServer(s -> e[0].setPos(e[0].position().add(both ? 0.035 : 0.05, 0, 0)));
					ctx.waitTicks(1);
				}
				server.runOnServer(s -> {
					if (kind.equals("zombie") && e[0].getNavigation().isDone()) e[0].getNavigation().moveTo(at(8, 0, 0).x, at(8, 0, 0).y, at(8, 0, 0).z, 1);
					look(me(s), e[0].position().add(0.4, both ? 1.3 : 1.3, -2.1), e[0].position().add(0.2, both ? 0.3 : 0.95, 0));
				});
				ctx.waitTicks(1);
				shot(ctx, name + "_walk_side_" + (i + 1), 1, 520, 640);
			}
			server.runOnServer(s -> look(me(s), e[0].position().add(2.3, both ? 1.1 : 1.5, -0.4), e[0].position().add(0.2, both ? 0.4 : 0.95, 0)));
			ctx.waitTicks(1);
			shot(ctx, name + "_walk_front", 1, 520, 640);
		}
	}

	private static void state(Mob z, int s) {
		try {
			var m = com.sparky.lanternring.zombies.Rotwalker.class.getDeclaredMethod("setState", int.class);
			m.setAccessible(true);
			m.invoke(z, s);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** A Rotwalker set walking (or crawling) without a game round it. */
	private static void walks(Mob z, boolean crawls) {
		try {
			var roll = com.sparky.lanternring.zombies.Rotwalker.class.getDeclaredMethod("setRoll", String.class, double.class, String.class);
			roll.setAccessible(true);
			roll.invoke(z, crawls ? "crawl" : "walk", 1.0, crawls ? "crawl" : "walk_a");
			state(z, com.sparky.lanternring.zombies.Rotwalker.WALK);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void others(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		for (String kind : List.of("zombie", "rotwalker")) {
			Mob[] e = new Mob[1];
			server.runOnServer(s -> {
				clear(me(s));
				e[0] = kind.equals("zombie") ? spawn(me(s).level(), EntityTypes.ZOMBIE, at(0, 0, 0), 0, false) : spawn(me(s).level(), Zombies.ROTWALKER, at(0, 0, 0), 0, false);
				look(me(s), at(1.3, 1.6, 2.4), at(0, 1, 0));
			});
			ctx.waitTicks(10);
			server.runOnServer(s -> part(e[0], BodyPart.CHEST, 10, Guns.M1911));
			ctx.waitTicks(14);
			server.runOnServer(s -> look(me(s), at(0.35, 1.5, 1.25), at(0, 1.2, 0)));
			ctx.waitTicks(4);
			shot(ctx, kind + "_chest_hole", 1, 600, 600);
			for (int i = 0; i < 2; i++) {
				server.runOnServer(s -> part(e[0], BodyPart.LOWER_ARM_LEFT, 80, Guns.M1911));
				ctx.waitTicks(3);
			}
			server.runOnServer(s -> look(me(s), at(1.7, 1.5, 1.6), at(0.2, 1.05, 0)));
			ctx.waitTicks(20);
			shot(ctx, kind + "_arm_cut", 1, 600, 600);
			server.runOnServer(s -> {
				Wounds w = Wounds.of(e[0]).copy();
				w.armL = w.off = 0;
				Wounds.put(e[0], w);
			});
			ctx.waitTicks(2);
			for (int i = 0; i < 2; i++) {
				server.runOnServer(s -> part(e[0], BodyPart.LOWER_LEG_LEFT, 20, Guns.M1911));
				ctx.waitTicks(2);
			}
			if (kind.equals("rotwalker")) server.runOnServer(s -> walks(e[0], true));
			server.runOnServer(s -> look(me(s), at(1.9, 1.9, 1.4), at(0.2, 0.3, -0.3)));
			ctx.waitTicks(20);
			shot(ctx, kind + "_leg_cut", 1, 600, 600);
		}
		Mob[] e = new Mob[1];
		server.runOnServer(s -> {
			clear(me(s));
			e[0] = spawn(me(s).level(), EntityTypes.VILLAGER, at(-5, 0, 0), -90, false);
			look(me(s), at(-3.2, 1.5, -0.9), at(-5, 0.95, 0));
		});
		ctx.waitTicks(10);
		server.runOnServer(s -> part(e[0], BodyPart.BELLY, 20, Guns.M1911));
		ctx.waitTicks(2);
		shot(ctx, "villager_hit", 0.5f, 600, 600);
		ctx.waitTicks(10);
		server.runOnServer(s -> {
			part(e[0], BodyPart.SIDE_LEFT, 70, Guns.M1911);
			part(e[0], BodyPart.UPPER_LEG_LEFT, 30, Guns.M1911);
		});
		ctx.waitTicks(30);
		shot(ctx, "villager_bleeds", 1, 600, 600);
		server.runOnServer(s -> {
			e[0].setNoAi(false);
			e[0].getNavigation().moveTo(at(6, 0, 0).x, at(6, 0, 0).y, at(6, 0, 0).z, 0.6);
		});
		for (int i = 0; i < 8; i++) {
			ctx.waitTicks(12);
			server.runOnServer(s -> e[0].getNavigation().moveTo(at(6, 0, 0).x, at(6, 0, 0).y, at(6, 0, 0).z, 0.6));
		}
		server.runOnServer(s -> look(me(s), e[0].position().add(1.6, 2.6, -2.6), e[0].position().add(-1.6, 0.3, 0)));
		ctx.waitTicks(2);
		shot(ctx, "villager_trail", 1, 800, 600);
		server.runOnServer(s -> {
			clear(me(s));
			e[0] = spawn(me(s).level(), EntityTypes.COW, at(0, 0, 0), 90, false);
			look(me(s), at(-0.3, 1.3, 1.7), at(0, 0.85, 0));
		});
		ctx.waitTicks(10);
		server.runOnServer(s -> {
			Vec3 from = e[0].position().add(0.3, 0.95, 2);
			Ballistics.fire(me(s).level(), null, Guns.byId(Guns.M1911), false, 1, from, new Vec3(0, 0, -1));
			Ballistics.fire(me(s).level(), null, Guns.byId(Guns.M1911), false, 1, from.add(-0.75, 0.05, 0), new Vec3(0, 0, -1));
		});
		ctx.waitTicks(20);
		shot(ctx, "cow_side", 1, 700, 600);
		// A player's body: the same holes, with blood.
		ctx.runOnClient(mc -> System.out.println("[wound] blood " + Drops.count() + ", pieces " + Gibs.count() + ", holes " + Holes.count()));
	}

	private static void blocks(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		Block[] kinds = {Blocks.OAK_PLANKS, Blocks.STONE, Blocks.GLASS, Blocks.DIRT, Blocks.IRON_BLOCK, Blocks.SAND, Blocks.OAK_LOG};
		String[] names = {"wood", "stone", "glass", "dirt", "metal", "sand", "log"};
		server.runOnServer(s -> {
			clear(me(s));
			for (int i = 0; i <= kinds.length; i++) for (int y = 0; y < 3; y++) {
				Block b = i == kinds.length ? Blocks.WOOL.white() : kinds[i];
				me(s).level().setBlock(o.offset(i * 2 - 8, y, -6), y == 2 && b == Blocks.SAND ? Blocks.SANDSTONE.defaultBlockState() : b.defaultBlockState(), 2);
			}
		});
		for (int i = 0; i <= kinds.length; i++) {
			int x = i * 2 - 8;
			String name = i == kinds.length ? "wool" : names[i];
			server.runOnServer(s -> look(me(s), at(x + 0.35, 1.75, -4.5), at(x, 1.45, -5.5)));
			ctx.waitTicks(5);
			server.runOnServer(s -> Ballistics.fire(me(s).level(), null, Guns.byId(Guns.M1911), false, 1, at(x - 0.15, 1.6, -4), new Vec3(0, 0, -1)));
			ctx.waitTicks(1);
			shot(ctx, "block_" + name + "_hit", 0.6f, 560, 560);
			if (!name.equals("glass")) server.runOnServer(s -> Ballistics.fire(me(s).level(), null, Guns.byId("an94"), false, 1, at(x + 0.6, 1.4, -3), new Vec3(-0.2, -0.02, -1)));
			ctx.waitTicks(30);
			shot(ctx, "block_" + name, 1, 560, 560);
		}
		// Through a plank: the far side.
		server.runOnServer(s -> {
			Ballistics.fire(me(s).level(), null, Guns.byId("awm"), false, 1, at(-8, 1.5, -4), new Vec3(0, 0, -1));
			look(me(s), at(-7.6, 1.8, -8.2), at(-8, 1.5, -6.5));
		});
		ctx.waitTicks(6);
		shot(ctx, "block_wood_behind", 1, 560, 560);
	}

	private static void hold(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, String gun) {
		server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(gun)));
	}

	private static void hands(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		server.runCommand("gamemode creative @a");
		server.runOnServer(s -> {
			clear(me(s));
			look(me(s), at(0, 1.62, 9), at(0, 1.5, -13));
		});
		// The game draws no hand without its screen text: that is shown here, the mod's own panel is not.
		ctx.runOnClient(mc -> {
			com.sparky.lanternring.client.PanelSettings.get().shown = false;
			mc.gui.hud.toggle();
		});
		for (String gun : List.of(Guns.M1911, "an94", "deagle", "awm")) {
			String n = gun.equals(Guns.M1911) ? "1911" : gun;
			hold(server, gun);
			ctx.waitTicks(25);
			shot(ctx, "hand_" + n + "_rest", 1, 854, 480);
			boolean first = gun.equals(Guns.M1911);
			ctx.getInput().pressKey(k -> k.keyAttack);
			for (int i = 1; i <= (first ? 9 : 3); i++) {
				ctx.waitTicks(1);
				int t = i;
				ctx.runOnClient(mc -> System.out.printf("[wound] kick %s tick %d: view %.2f deg, look %.2f, rounds %d%n", gun, t, GunKick.viewPitch(), mc.player.getXRot(), ShotFx.flying()));
				if (i <= 3 || i == 5 || i == 7) shot(ctx, "hand_" + n + "_shot_" + i, 0.5f, 854, 480);
			}
			ctx.waitTicks(12);
			shot(ctx, "hand_" + n + "_settled", 1, 854, 480);
			// The flash is there for a tenth of a second, so three more rounds are looked at at other moments.
			if (first) for (int q = 0; q < 3; q++) {
				ctx.getInput().pressKey(k -> k.keyAttack);
				ctx.waitTick();
				for (int i = 1; i <= 3; i++) shot(ctx, "hand_1911_kick_" + (char) ('a' + q) + i, 0.15f + 0.35f * q, 854, 480);
				ctx.waitTicks(14);
			}
			ctx.getInput().holdKey(k -> k.keyUse);
			ctx.waitTicks(14);
			shot(ctx, "hand_" + n + "_aim", 1, 854, 480);
			if (first) {
				ctx.getInput().pressKey(k -> k.keyAttack);
				ctx.waitTicks(2);
				shot(ctx, "hand_1911_aim_shot", 0.5f, 854, 480);
				ctx.waitTicks(12);
			}
			ctx.getInput().releaseKey(k -> k.keyUse);
			ctx.waitTicks(10);
			if (first) {
				server.runOnServer(s -> com.sparky.lanternring.zombies.ZombieGun.reloadHeld(me(s)));
				for (int i = 1; i <= 5; i++) {
					ctx.waitTicks(6);
					shot(ctx, "hand_1911_reload_" + i, 1, 854, 480);
				}
				ctx.waitTicks(40);
			}
		}
		// From outside, with a long lens.
		ctx.runOnClient(mc -> {
			mc.gui.hud.toggle();
			mc.options.fov().set(34);
		});
		for (String gun : List.of(Guns.M1911, "an94")) {
			String n = gun.equals(Guns.M1911) ? "1911" : gun;
			hold(server, gun);
			for (CameraType c : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
				String from = c == CameraType.THIRD_PERSON_FRONT ? "_front" : "_behind";
				server.runOnServer(s -> look(me(s), at(0, 1.62, 5), at(c == CameraType.THIRD_PERSON_FRONT ? 5 : 8, 1.9, -6)));
				ctx.runOnClient(mc -> mc.options.setCameraType(c));
				ctx.waitTicks(12);
				shot(ctx, "third_" + n + "_hold" + from, 1, 600, 600);
				ctx.getInput().holdKey(k -> k.keyUse);
				ctx.waitTicks(10);
				shot(ctx, "third_" + n + "_aim" + from, 1, 600, 600);
				ctx.getInput().releaseKey(k -> k.keyUse);
				ctx.waitTicks(5);
			}
		}
		// Someone else with a gun, from the side.
		server.runCommand("gamemode spectator @a");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		for (String gun : List.of(Guns.M1911, "an94")) {
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				p.level().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class, p.getBoundingBox().inflate(60)).forEach(e -> e.discard());
				var m = EntityTypes.MANNEQUIN.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
				Vec3 at = at(0, 0, 0);
				m.snapTo(at.x, at.y, at.z, 90, 0);
				m.setYHeadRot(90);
				m.setYBodyRot(90);
				m.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(gun));
				p.level().addFreshEntity(m);
				look(p, at(-0.7, 1.6, 3.6), at(-0.3, 1.2, 0));
			});
			ctx.waitTicks(12);
			shot(ctx, "third_" + (gun.equals(Guns.M1911) ? "1911" : gun) + "_side", 1, 600, 600);
		}
		ctx.runOnClient(mc -> {
			mc.options.fov().set(70);
			mc.gui.hud.toggle();
		});
		// The guns in their slots.
		server.runCommand("gamemode creative @a");
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			int i = 0;
			for (var g : Guns.all()) me(s).getInventory().setItem(i++, Guns.stack(g.id));
			me(s).getInventory().setItem(8, ItemStack.EMPTY);
		});
		ctx.waitTicks(10);
		shot(ctx, "guns_in_slots", 1, 854, 480);
	}
}
