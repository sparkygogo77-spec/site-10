package com.sparky.lanternring.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.modview.Facts;
import com.sparky.lanternring.client.modview.ModelViewScreen;
import com.sparky.lanternring.client.modview.Subject;
import com.sparky.lanternring.client.modview.ViewLayout;
import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.mob.ModMobs;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🗺 MODVIEW by hand: M opens the viewer over the running world on a ring in hand (its power on and off), a gun (fired), a zombie
 * and a mammoth (walking, attacking, their drops rolled), a block and a ring lying on the ground; drag turns it, the wheel brings
 * it nearer, the hand and the look switch, M and Esc shut it, and nothing on it overlaps at any window size.
 */
public class ModelViewTest implements FabricClientGameTest {
	private static BlockPos o;

	private static void must(boolean ok, String what) {
		if (!ok) throw new AssertionError("MODVIEW " + what);
		LanternRing.LOGGER.info("MODVIEW ok: {}", what);
	}

	private static void soon(ClientGameTestContext ctx, BooleanSupplier has, String what) {
		for (int i = 0; i < 100 && !has.getAsBoolean(); i++) ctx.waitTick();
		must(has.getAsBoolean(), what);
	}

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static ModelViewScreen screen(Minecraft mc) {
		if (mc.gui.screen() instanceof ModelViewScreen s) return s;
		throw new AssertionError("MODVIEW the viewer is not open: " + mc.gui.screen());
	}

	private static boolean open(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof ModelViewScreen);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	/** Where the player stands for every scene: the stage's middle, looking north. */
	private static Vec3 eye() {
		return new Vec3(o.getX() + 0.5, o.getY() + 1.62, o.getZ() + 0.5);
	}

	private static void press(ClientGameTestContext ctx, String id) {
		double[] p = ctx.computeOnClient(mc -> {
			AbstractWidget w = screen(mc).widget(id);
			if (w == null || !w.active || !w.visible) throw new AssertionError("MODVIEW " + id + " cannot be pressed");
			return new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0};
		});
		ctx.runOnClient(mc -> {
			MouseButtonEvent e = new MouseButtonEvent(p[0], p[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
			screen(mc).mouseClicked(e, false);
			if (mc.gui.screen() instanceof ModelViewScreen s) s.mouseReleased(e);
		});
		ctx.waitTicks(2);
	}

	/** M opens it on what this scene sets up; it must be of this kind and from the hand or the look. */
	private static void opens(ClientGameTestContext ctx, Subject.Kind kind, Subject.From from, String what) {
		ctx.waitTicks(4);
		ctx.getInput().pressKey(InputConstants.KEY_M);
		soon(ctx, () -> open(ctx), "M opens the viewer on " + what);
		Subject s = ctx.computeOnClient(mc -> screen(mc).subject());
		must(s.kind() == kind && s.from() == from, what + " is shown as " + kind + " from " + from + ": " + s.kind() + " from " + s.from());
		apart(ctx, what);
	}

	private static void shut(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(InputConstants.KEY_M);
		soon(ctx, () -> !open(ctx), "M shuts it again");
	}

	/** The words of every fact now, for checks. */
	private static String facts(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			StringBuilder b = new StringBuilder();
			for (Facts.Line l : screen(mc).facts()) b.append(l.label() == null ? "" : l.label().getString()).append('=').append(l.value() == null ? "" : l.value().getString()).append(" | ");
			return b.toString();
		});
	}

	private static void apart(ClientGameTestContext ctx, String when) {
		List<String> bad = ctx.computeOnClient(mc -> {
			ModelViewScreen s = screen(mc);
			List<AbstractWidget> w = s.children().stream().filter(c -> c instanceof AbstractWidget).map(c -> (AbstractWidget) c).toList();
			List<String> out = new ArrayList<>(HitboxLayout.wrong(ViewLayout.apart(s.width, s.height), s.width, s.height));
			for (int i = 0; i < w.size(); i++) for (int k = i + 1; k < w.size(); k++)
				if (w.get(i).getRectangle().intersection(w.get(k).getRectangle()) != null) out.add(w.get(i).getMessage().getString() + " on " + w.get(k).getMessage().getString());
			return out;
		});
		must(bad.isEmpty(), "nothing overlaps on " + when + " " + bad);
	}

	private static void layouts() {
		int n = 0;
		List<String> bad = new ArrayList<>();
		for (int w = 320; w <= 3840; w += w < 800 ? 7 : 97) for (int h = 240; h <= 2160; h += h < 600 ? 5 : 83) {
			bad.addAll(HitboxLayout.wrong(ViewLayout.apart(w, h), w, h));
			n++;
		}
		must(bad.isEmpty(), "no overlap at " + n + " window sizes " + bad.stream().limit(5).toList());
	}

	private static Entity mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 at) {
		Mob m = type.create(level, EntitySpawnReason.COMMAND);
		m.setNoAi(true);
		m.setPersistenceRequired();
		m.snapTo(at.x, at.y, at.z, 180, 0);
		m.setYBodyRot(180);
		m.setYHeadRot(180);
		level.addFreshEntity(m);
		return m;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		layouts();
		ctx.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 4000", "weather clear"))
				server.runCommand(c);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				o = me(s).blockPosition().atY(130);
				// A stage: grass to stand on, a roof over the mobs' spot so the zombie never burns, a lantern to look at.
				for (int x = -6; x <= 6; x++) for (int z = -9; z <= 4; z++) level.setBlock(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int x = -3; x <= 3; x++) for (int z = -6; z <= -2; z++) level.setBlock(o.offset(x, 4, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
				level.setBlock(o.offset(4, 0, -3), Blocks.OAK_LOG.defaultBlockState(), 2);
				level.setBlock(o.offset(4, 1, -3), Blocks.GLOWSTONE.defaultBlockState(), 2);
				me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			});
			ctx.waitTicks(30);

			// 1. A ring in hand, looking at the empty sky: its power comes on and goes off.
			server.runOnServer(s -> {
				ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
				PowerRingItem.setCharge(ring, 640);
				me(s).setItemInHand(InteractionHand.MAIN_HAND, ring);
				look(me(s), eye(), eye().add(0, 30, -10));
			});
			opens(ctx, Subject.Kind.RING, Subject.From.HAND, "a ring in hand");
			String f = facts(ctx);
			must(f.contains("Charge=64%") && f.contains("Uses left="), "the ring's charge and uses are beside it: " + f);
			press(ctx, "play.1");
			ctx.waitTicks(40);
			must(ctx.computeOnClient(mc -> screen(mc).powered()), "Power on lights it");
			ctx.takeScreenshot("modview_ring_on");
			press(ctx, "play.2");
			ctx.waitTicks(15);
			must(!ctx.computeOnClient(mc -> screen(mc).powered()), "Power off puts it out");
			ctx.runOnClient(mc -> screen(mc).turn(150, 20));
			ctx.takeScreenshot("modview_ring_off");
			// Drag turns it, the wheel brings it nearer.
			float yaw = ctx.computeOnClient(mc -> screen(mc).yaw()), zoom = ctx.computeOnClient(mc -> screen(mc).zoom());
			ctx.runOnClient(mc -> {
				ModelViewScreen s = screen(mc);
				var v = s.boxes().get("view");
				double x = v.x() + v.w() / 2.0, y = v.y() + v.h() / 2.0;
				s.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
				s.mouseDragged(new MouseButtonEvent(x + 40, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), 40, 0);
				s.mouseReleased(new MouseButtonEvent(x + 40, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)));
				s.mouseScrolled(x, y, 0, 3);
			});
			must(Math.abs(ctx.computeOnClient(mc -> screen(mc).yaw()) - yaw - 36) < 0.01f, "a drag turns it");
			must(ctx.computeOnClient(mc -> screen(mc).zoom()) > zoom * 1.4f, "the wheel brings it nearer");
			shut(ctx);

			// 2. A gun in hand: its bench numbers, and it fires.
			server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(Guns.M1911)));
			opens(ctx, Subject.Kind.GUN, Subject.From.HAND, "a gun in hand");
			f = facts(ctx);
			must(f.contains("Damage") && f.contains("Magazine"), "the gun's numbers are beside it: " + f);
			must(ctx.computeOnClient(mc -> screen(mc).play()).equals("fire"), "it fires by itself");
			ctx.waitTicks(28);
			ctx.takeScreenshot("modview_gun");
			// Esc shuts it as well as M.
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			soon(ctx, () -> !open(ctx), "Esc shuts it");

			// 3. A zombie, looked at with a sword in hand: walking, attacking, its drops; and the hand beside it.
			Entity[] zombie = new Entity[1];
			server.runOnServer(s -> {
				zombie[0] = mob(me(s).level(), EntityTypes.ZOMBIE, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 3.5));
				me(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
				look(me(s), eye(), new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() - 3.5));
			});
			ctx.waitTicks(10);
			opens(ctx, Subject.Kind.MOB, Subject.From.LOOK, "a zombie looked at");
			must(ctx.computeOnClient(mc -> screen(mc).play()).equals("walk"), "a mob walks when it opens");
			soon(ctx, () -> !ctx.computeOnClient(mc -> Facts.rolling()), "its drops are rolled");
			f = facts(ctx);
			must(f.contains("Health=20 of 20") && f.contains("Rotten Flesh"), "its health and drops are beside it: " + f);
			ctx.runOnClient(mc -> screen(mc).turn(200, 10));
			ctx.waitTicks(6);
			ctx.takeScreenshot("modview_zombie_walk");
			press(ctx, "play.1");
			ctx.waitTicks(3);
			ctx.takeScreenshot("modview_zombie_attack");
			press(ctx, "from.hand");
			must(ctx.computeOnClient(mc -> screen(mc).subject().from() == Subject.From.HAND && screen(mc).subject().kind() == Subject.Kind.ITEM), "In hand switches to the sword");
			f = facts(ctx);
			must(f.contains("Durability="), "the sword's durability is beside it: " + f);
			ctx.takeScreenshot("modview_sword");
			press(ctx, "from.look");
			must(ctx.computeOnClient(mc -> screen(mc).subject().kind() == Subject.Kind.MOB), "Looking at goes back to the zombie");
			shut(ctx);
			server.runOnServer(s -> zombie[0].discard());

			// 4. One of the mod's own mobs: the mammoth.
			Entity[] mammoth = new Entity[1];
			server.runOnServer(s -> {
				mammoth[0] = mob(me(s).level(), ModMobs.MAMMOTH, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 6.5));
				me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				look(me(s), eye(), new Vec3(o.getX() + 0.5, o.getY() + 1.5, o.getZ() - 6.5));
			});
			ctx.waitTicks(10);
			opens(ctx, Subject.Kind.MOB, Subject.From.LOOK, "a mammoth looked at");
			f = facts(ctx);
			must(f.contains("Lantern Ring") || ctx.computeOnClient(mc -> Facts.kind(screen(mc).subject()).getString()).contains("Lantern Ring"), "it is named one of the mod's: " + f);
			ctx.runOnClient(mc -> screen(mc).turn(225, 12));
			ctx.waitTicks(10);
			ctx.takeScreenshot("modview_mammoth");
			shut(ctx);
			server.runOnServer(s -> mammoth[0].discard());

			// 5. A block: the glowstone on its log.
			server.runOnServer(s -> look(me(s), eye(), new Vec3(o.getX() + 4.5, o.getY() + 1.5, o.getZ() - 2.5)));
			ctx.waitTicks(6);
			opens(ctx, Subject.Kind.BLOCK, Subject.From.LOOK, "a block looked at");
			f = facts(ctx);
			must(f.contains("Hardness=0.3") && f.contains("Gives light=15 of 15"), "its hardness and light are beside it: " + f);
			soon(ctx, () -> !ctx.computeOnClient(mc -> Facts.rolling()), "its drops are rolled");
			must(facts(ctx).contains("Glowstone Dust"), "it drops glowstone dust: " + facts(ctx));
			ctx.waitTicks(8);
			ctx.takeScreenshot("modview_block");
			shut(ctx);

			// 6. A ring lying on the ground, looked at: the game's own aim goes through it, the viewer's does not.
			Entity[] dropped = new Entity[1];
			server.runOnServer(s -> {
				ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
				PowerRingItem.setCharge(ring, 300);
				ItemEntity e = new ItemEntity(me(s).level(), o.getX() + 0.5, o.getY(), o.getZ() - 2.5, ring, 0, 0, 0);
				e.setNeverPickUp();
				me(s).level().addFreshEntity(e);
				dropped[0] = e;
				look(me(s), eye(), new Vec3(o.getX() + 0.5, o.getY() + 0.1, o.getZ() - 2.5));
			});
			ctx.waitTicks(20);
			opens(ctx, Subject.Kind.RING, Subject.From.LOOK, "a ring lying on the ground");
			must(ctx.computeOnClient(mc -> screen(mc).subject().dropped()), "it knows the ring lies on the ground");
			f = facts(ctx);
			must(f.contains("Charge=30%") && f.contains("Gone in="), "the dropped ring's charge and time left are beside it: " + f);
			ctx.waitTicks(30);
			ctx.takeScreenshot("modview_dropped_ring");
			shut(ctx);
			server.runOnServer(s -> dropped[0].discard());

			// 7. Nothing in hand and nothing looked at: it says so and stays shut.
			server.runOnServer(s -> look(me(s), eye(), eye().add(0, 30, -10)));
			ctx.waitTicks(4);
			ctx.getInput().pressKey(InputConstants.KEY_M);
			ctx.waitTicks(4);
			must(!open(ctx), "with nothing to show it stays shut");
		}
	}
}
