package com.sparky.lanternring.test;

import com.sparky.lanternring.body.Skinning;
import com.sparky.lanternring.client.melee.SwingArcs;
import com.sparky.lanternring.melee.MeleeState;
import com.sparky.lanternring.zombies.Guns;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🗡 SWORDARMS pictures: each sword pattern (right to left, left to right, overhead) cocked and mid-cut, in first person and
 * from behind and in front in third person (with its trail); the guard and the parry; the reel off a parry; the quick knife
 * with a gun in hand; kneeling to skin a cow. Swings are held still with {@link SwingArcs#pin} so each picture is the moment
 * it names.
 */
public class MeleeShotsTest implements FabricClientGameTest {
	private static BlockPos O;
	private static final String[] PATTERN = {"right_to_left", "left_to_right", "overhead"};

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void stand(ServerPlayer p, Vec3 at, float yaw) {
		p.teleportTo(p.level(), at.x, at.y, at.z, Set.of(), yaw, 0, true);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(1);
		ctx.takeScreenshot(TestScreenshotOptions.of("swordarms_" + name));
	}

	private static void state(TestServerContext server, MeleeState s) {
		server.runOnServer(m -> me(m).setAttached(MeleeState.TYPE, s));
	}

	private static void views(ClientGameTestContext ctx, String name, boolean first, boolean back, boolean front) {
		if (first) {
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(3);
			shot(ctx, name + "_fp");
		}
		if (back) {
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(3);
			shot(ctx, name + "_back");
		}
		if (front) {
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(3);
			shot(ctx, name + "_front");
		}
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode creative @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(8);
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
			});
			server.runOnServer(s -> O = me(s).blockPosition().atY(150));
			Vec3 stand = Vec3.atBottomCenterOf(O);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int x = (O.getX() - 24) >> 4; x <= (O.getX() + 24) >> 4; x++) for (int z = (O.getZ() - 24) >> 4; z <= (O.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
				for (BlockPos p : BlockPos.betweenClosed(O.offset(-14, -1, -16), O.offset(14, 12, 16)))
					level.setBlock(p, p.getY() < O.getY() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
				// A husk to swing at (it does not burn by day), ahead and a little aside so the front camera sees past it.
				Mob z = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
				z.snapTo(stand.x + 1.4, stand.y, stand.z - 3.2, 160, 0);
				z.setNoAi(true);
				z.setPersistenceRequired();
				level.addFreshEntity(z);
				ServerPlayer p = me(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
				stand(p, stand, 180);
			});
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.waitTicks(30);
			// Each pattern: cocked, and mid-cut (the trail behind the blade).
			for (int i = 0; i < 3; i++) {
				state(server, MeleeState.REST.withNext(i));
				for (float at : new float[] {0.17f, 0.42f}) {
					float pin = at;
					ctx.runOnClient(mc -> SwingArcs.pin = pin);
					views(ctx, "sword_" + PATTERN[i] + (at < 0.3f ? "_cocked" : "_cut"), true, at > 0.3f, at > 0.3f);
				}
			}
			ctx.runOnClient(mc -> SwingArcs.pin = -1);
			// The guard, then a parry off it.
			server.runOnServer(s -> me(s).setAttached(MeleeState.TYPE, MeleeState.REST.withHold(MeleeState.GUARD, s.overworld().getGameTime() - 10)));
			ctx.waitTicks(2);
			views(ctx, "guard", true, false, true);
			server.runOnServer(s -> {
				long t = s.overworld().getGameTime();
				me(s).setAttached(MeleeState.TYPE, MeleeState.REST.withHold(MeleeState.GUARD, t - 20).withMove(MeleeState.PARRY, t, 40));
			});
			ctx.waitTicks(17);
			views(ctx, "parry", true, false, false);
			// Reeling back off someone else's parry.
			server.runOnServer(s -> me(s).setAttached(MeleeState.TYPE, MeleeState.REST.withMove(MeleeState.STAGGER, s.overworld().getGameTime(), 200)));
			ctx.waitTicks(30);
			views(ctx, "stagger", true, false, true);
			// The quick knife with a gun in hand, mid-stab.
			server.runOnServer(s -> {
				me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(Guns.M1911));
				me(s).setAttached(MeleeState.TYPE, MeleeState.REST.withMove(MeleeState.KNIFE, s.overworld().getGameTime(), 1000));
			});
			ctx.runOnClient(mc -> SwingArcs.pinKnife = 0.12f);
			views(ctx, "knife_out", true, false, false);
			ctx.runOnClient(mc -> SwingArcs.pinKnife = 0.48f);
			views(ctx, "knife_stab", true, false, true);
			ctx.runOnClient(mc -> SwingArcs.pinKnife = -1);
			server.runOnServer(s -> me(s).setAttached(MeleeState.TYPE, MeleeState.REST));
			ctx.waitTicks(4);
			views(ctx, "knife_after", true, false, false);
			// Kneeling to skin a cow killed beside him.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = me(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
				Mob cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
				cow.snapTo(stand.x + 5, stand.y, stand.z + 4, 90, 0);
				cow.setNoAi(true);
				level.addFreshEntity(cow);
				cow.hurtServer(level, level.damageSources().generic(), 1000);
				stand(p, new Vec3(stand.x + 5, stand.y, stand.z + 5.4), 180);
			});
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				var cow = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(6), e -> e.getType() == EntityTypes.COW).stream().findFirst();
				boolean on = cow.isPresent() && Skinning.start(p, cow.get());
				com.sparky.lanternring.LanternRing.LOGGER.info("[swordarms shots] skinning started: {}", on);
			});
			ctx.waitTicks(14);
			views(ctx, "kneel_skin", true, false, true);
		}
	}
}
