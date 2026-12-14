package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.wound.HitboxScreen;
import com.sparky.lanternring.client.wound.WoundClient;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** WOUNDSALL: pictures of every creature wounded in two places, the gaits, the hitbox screen on some, and a hurt player's own view. Checks that each one drawn keeps its holes. */
public class WoundsAllShotsTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	private static void shot(ClientGameTestContext ctx, String name, int w, int h) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withDeltaTicks(1).withSize(w, h));
	}

	private static Entity put(ServerPlayer p, EntityType<?> t, Vec3 where, float yaw) {
		Entity e = t.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(where.x, where.y, where.z, yaw, 0);
		if (e instanceof LivingEntity l) {
			l.yBodyRot = l.yBodyRotO = yaw;
			l.setYHeadRot(yaw);
			var most = l.getAttribute(Attributes.MAX_HEALTH);
			if (most != null) most.setBaseValue(1000);
			l.setHealth(l.getMaxHealth());
		}
		if (e instanceof Mob m) {
			m.setNoAi(true);
			m.setPersistenceRequired();
		}
		e.setNoGravity(true);
		p.level().addFreshEntity(e);
		return e;
	}

	/** Into a part that can be seen from {@code eye}, with a rifle that gets through any hide. */
	private static boolean wound(ServerPlayer p, Entity e, BodyPart part, Vec3 eye, int rounds) {
		BodyMap.Aim a = BodyMap.parts(e).get(part);
		if (a == null) return false;
		for (int i = 0; i < rounds; i++) Ballistics.fire(p.level(), null, Guns.byId("awm"), false, 1, a.at().subtract(a.in().scale(1.2)), a.in());
		return true;
	}

	private static final List<BodyPart> LIMBS = List.of(BodyPart.WING_LEFT, BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_LEG_LEFT, BodyPart.LOWER_LEG_LEFT, BodyPart.TRUNK, BodyPart.TAIL, BodyPart.HORN, BodyPart.JAW),
			TRUNK = List.of(BodyPart.SIDE_LEFT, BodyPart.CHEST, BodyPart.BELLY, BodyPart.SHELL, BodyPart.NECK, BodyPart.HEAD_LEFT, BodyPart.FOREHEAD, BodyPart.HEAD_RIGHT);

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : List.of("gamemode spectator @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000", "effect give @a night_vision infinite 0 true")) server.runCommand(c);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) level.setBlock(o.offset(x, -1, z), (Math.floorMod(x + z, 2) == 0 ? Blocks.CONCRETE.lightGray() : Blocks.SMOOTH_STONE).defaultBlockState(), 2);
				look(p, at(0, 2, 5), at(0, 1, 0));
			});
			ctx.waitTicks(60);
			String only = System.getProperty("lr.scenes", "abcd");
			if (only.contains("a")) everyone(ctx, server);
			if (only.contains("b")) gaits(ctx, server);
			if (only.contains("c")) screens(ctx, server);
			if (only.contains("d")) own(ctx, server);
		}
	}

	private static void everyone(ClientGameTestContext ctx, TestServerContext server) {
		List<EntityType<?>> types = new ArrayList<>();
		BuiltInRegistries.ENTITY_TYPE.forEach(types::add);
		types.sort(Comparator.comparing(HitSettings::key));
		Entity[] e = new Entity[1];
		int n = 0;
		for (EntityType<?> t : types) {
			String id = HitSettings.key(t);
			if (t == EntityTypes.PLAYER || t == EntityTypes.ARMOR_STAND) continue;
			String[] did = {null};
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				Entity probe = t.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
				if (!(probe instanceof LivingEntity) && !id.equals("lanternring:hope_carriage")) return;
				e[0] = put(p, t, at(0, 0.02, 0), 0);
				// How big it really is, wings and trunk and all.
				double far = 0, top = 0, low = 0;
				for (BodyMap.Vol v : BodyMap.volumes(e[0])) for (int i = 0; i < 8; i++) {
					var c = v.to().transformPosition(new org.joml.Vector3f(v.box()[(i & 1) * 3], v.box()[1 + (i >> 1 & 1) * 3], v.box()[2 + (i >> 2 & 1) * 3]));
					far = Math.max(far, Math.hypot(c.x, c.z));
					top = Math.max(top, c.y);
					low = Math.min(low, c.y);
				}
				if (low < -0.3) e[0].setPos(at(0, -low, 0));
				double size = Math.max(far, (top - low) * 0.6), k = size * 1.35 + 0.45, lift = Math.max(0, -low);
				look(p, at(k * 0.95, lift + (top + low) / 2 + size * 0.45, k * 0.8), at(0, lift + (top + low) / 2, 0));
				did[0] = "";
			});
			if (did[0] == null) continue;
			// The ring's constructs first take their shape.
			ctx.waitTicks(id.contains("construct") || id.contains("spider") && id.startsWith("lantern") ? 45 : 6);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				HitProfile was = e[0] instanceof LivingEntity l ? HitSettings.SERVER.of(l) : null;
				Map<BodyPart, BodyMap.Aim> parts = BodyMap.parts(e[0]);
				for (List<BodyPart> list : List.of(LIMBS, TRUNK)) for (BodyPart b : list) if (parts.containsKey(b) && (was == null || was.brain != b) && wound(p, e[0], b, p.getEyePosition(), 1)) {
					did[0] += " " + b.key();
					break;
				}
			});
			ctx.waitTicks(14);
			shot(ctx, "all_" + id.substring(id.indexOf(':') + 1) + (id.startsWith("lanternring") ? "_lr" : ""), 420, 420);
			server.runOnServer(s -> {
				if (Wounds.of(e[0]).holes.isEmpty() && Wounds.of(e[0]).head == 0) LanternRing.LOGGER.warn("WOUNDSALL {} shows no wound ({})", id, did[0]);
				e[0].discard();
			});
			ctx.runOnClient(mc -> WoundClient.sweep());
			n++;
			LanternRing.LOGGER.info("WOUNDSALL {}:{}", id, did[0]);
		}
		if (n < 80) throw new AssertionError("only " + n + " creatures pictured");
	}

	/** Walking on three legs, lying on two, a hawk that comes down, the mammoth limping: drawn in steps. */
	private static void gaits(ClientGameTestContext ctx, TestServerContext server) {
		record Scene(String name, EntityType<?> type, List<BodyPart> parts, int rounds, double away) {
		}
		for (Scene c : List.of(new Scene("wolf_three_legs", EntityTypes.WOLF, List.of(BodyPart.UPPER_ARM_LEFT), 1, 2.2), new Scene("horse_three_legs", EntityTypes.HORSE, List.of(BodyPart.UPPER_ARM_LEFT), 1, 3.4),
				new Scene("cow_two_gone", EntityTypes.COW, List.of(BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_LEG_LEFT), 1, 3), new Scene("carriage_horse_three_legs", com.sparky.lanternring.carriage.Carriages.HORSE, List.of(BodyPart.UPPER_LEG_LEFT), 1, 3.6),
				new Scene("mammoth_leg_and_trunk", com.sparky.lanternring.mob.ModMobs.MAMMOTH, List.of(BodyPart.SIDE_LEFT, BodyPart.TRUNK, BodyPart.UPPER_ARM_LEFT), 1, 5.5),
				new Scene("hawk_down", com.sparky.lanternring.corps.FlierHighway.DIVING_HAWK, List.of(BodyPart.WING_LEFT), 1, 4), new Scene("villager_leg", EntityTypes.VILLAGER, List.of(BodyPart.UPPER_LEG_LEFT, BodyPart.SIDE_LEFT), 1, 2.4))) {
			Entity[] e = new Entity[1];
			server.runOnServer(s -> {
				e[0] = put(me(s), c.type, at(0, 0, 0), 0);
				e[0].setNoGravity(false);
				look(me(s), at(c.away, c.away * 0.42 + 0.3, c.away * 0.35), at(0, e[0].getBbHeight() * 0.45, 0));
			});
			ctx.waitTicks(8);
			server.runOnServer(s -> {
				for (BodyPart b : c.parts) if (!wound(me(s), e[0], b, me(s).getEyePosition(), c.rounds)) LanternRing.LOGGER.warn("WOUNDSALL {} has no {}", c.name, b);
			});
			for (int i = 0; i < 14; i++) {
				server.runOnServer(s -> {
					// Walks in place enough for its legs to go.
					e[0].setPos(e[0].position().add(0, 0, 0.05));
				});
				ctx.waitTick();
			}
			shot(ctx, "gait_" + c.name + "_1", 520, 420);
			for (int i = 0; i < 5; i++) {
				server.runOnServer(s -> e[0].setPos(e[0].position().add(0, 0, 0.05)));
				ctx.waitTick();
			}
			shot(ctx, "gait_" + c.name + "_2", 520, 420);
			server.runOnServer(s -> e[0].discard());
			ctx.runOnClient(mc -> WoundClient.sweep());
		}
	}

	private static void screens(ClientGameTestContext ctx, TestServerContext server) {
		record Who(String name, EntityType<?> type, HitProfile.Kind kind, boolean whole) {
		}
		for (Who w : List.of(new Who("mammoth", com.sparky.lanternring.mob.ModMobs.MAMMOTH, HitProfile.Kind.ANIMAL, true), new Who("wolf", EntityTypes.WOLF, HitProfile.Kind.ANIMAL, false),
				new Who("hawk", com.sparky.lanternring.corps.FlierHighway.DIVING_HAWK, HitProfile.Kind.OTHER, true), new Who("squid", EntityTypes.SQUID, HitProfile.Kind.OTHER, false))) {
			ctx.runOnClient(mc -> {
				HitboxScreen s = new HitboxScreen();
				mc.setScreenAndShow(s);
				s.show(w.type, w.kind);
			});
			ctx.waitTicks(3);
			if (w.whole) ctx.runOnClient(mc -> ((net.minecraft.client.gui.components.AbstractButton) ((HitboxScreen) mc.gui.screen()).widget("side.whole")).onPress(null));
			ctx.waitTicks(3);
			shot(ctx, "screen_" + w.name, 960, 540);
			if (w.whole) ctx.runOnClient(mc -> ((net.minecraft.client.gui.components.AbstractButton) ((HitboxScreen) mc.gui.screen()).widget("side.part")).onPress(null));
			// As it was found, for whoever opens it next.
			ctx.runOnClient(mc -> ((HitboxScreen) mc.gui.screen()).show(null, HitProfile.Kind.ZOMBIE));
			ctx.runOnClient(mc -> mc.gui.screen().onClose());
			ctx.waitTicks(2);
		}
	}

	private static void own(ClientGameTestContext ctx, TestServerContext server) {
		ctx.runOnClient(mc -> mc.gui.hud.toggle());
		server.runCommand("gamemode survival @a");
		server.runOnServer(s -> {
			ServerPlayer p = me(s);
			look(p, at(0, 1.62, 0), at(0, 1.5, 8));
			p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			p.setHealth(200);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Guns.item(Guns.M1911)));
			p.getInventory().add(new ItemStack(com.sparky.lanternring.item.BandageItem.BANDAGE, 5));
		});
		ctx.waitTicks(30);
		server.runOnServer(s -> {
			ServerPlayer p = me(s);
			p.yBodyRot = 0;
			for (BodyPart b : List.of(BodyPart.UPPER_LEG_LEFT, BodyPart.LOWER_ARM_RIGHT, BodyPart.BELLY)) Ballistics.fire(p.level(), null, Guns.byId(Guns.M1911), false, 1, BodyMap.middle(p, b).add(b == BodyPart.LOWER_ARM_RIGHT ? -1.5 : 0, 0, b == BodyPart.LOWER_ARM_RIGHT ? 0 : 1.5), b == BodyPart.LOWER_ARM_RIGHT ? new Vec3(1, 0, 0) : new Vec3(0, 0, -1));
		});
		ctx.waitTicks(3);
		shot(ctx, "own_hit", 960, 540);
		ctx.waitTicks(30);
		shot(ctx, "own_hurt", 960, 540);
		for (var v : List.of(net.minecraft.client.CameraType.THIRD_PERSON_FRONT, net.minecraft.client.CameraType.THIRD_PERSON_BACK)) {
			ctx.runOnClient(mc -> mc.options.setCameraType(v));
			ctx.waitTicks(4);
			shot(ctx, "own_" + (v.isMirrored() ? "front" : "back"), 640, 540);
		}
		ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
		server.runOnServer(s -> {
			Wounds w = Wounds.of(me(s));
			if (w.legL != 1 || w.armR != 1) throw new AssertionError("the player's wounds are " + w.legL + w.armR);
		});
	}
}
