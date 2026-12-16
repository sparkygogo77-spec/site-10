package com.sparky.lanternring.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.wound.GunSounds;
import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.client.wound.HitboxScreen;
import com.sparky.lanternring.client.wound.WoundHud;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** BULLETWOUND: J's hitbox screen by hand: click the face, move the brain, set the belly, put it back, set a gun; no two panels ever overlap; the gun sounds load. */
public class HitboxScreenTest implements FabricClientGameTest {
	private static void must(boolean ok, String what) {
		if (!ok) throw new AssertionError("HITBOX " + what);
		LanternRing.LOGGER.info("HITBOX ok: {}", what);
	}

	/** Waits for the server to have it (the change goes there and back), then says so. */
	private static void server(ClientGameTestContext ctx, java.util.function.BooleanSupplier has, String what) {
		for (int i = 0; i < 100 && !has.getAsBoolean(); i++) ctx.waitTick();
		must(has.getAsBoolean(), what + " (here " + ctx.computeOnClient(mc -> HitClient.settings.write()).length() + " letters, there " + HitSettings.SERVER.write().length() + ")");
	}

	private static HitboxScreen screen(Minecraft mc) {
		if (mc.gui.screen() instanceof HitboxScreen s) return s;
		throw new AssertionError("HITBOX the screen is not open: " + mc.gui.screen());
	}

	private static void click(ClientGameTestContext ctx, double x, double y) {
		ctx.runOnClient(mc -> {
			MouseButtonEvent e = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
			screen(mc).mouseClicked(e, false);
			screen(mc).mouseReleased(e);
		});
		ctx.waitTicks(4);
	}

	/** Clicks a button, or a slider at a share of its way. */
	private static void press(ClientGameTestContext ctx, String id, double share) {
		double[] p = ctx.computeOnClient(mc -> {
			AbstractWidget w = screen(mc).widget(id);
			return new double[] {w.getX() + 4 + (w.getWidth() - 8) * share, w.getY() + w.getHeight() / 2.0};
		});
		click(ctx, p[0], p[1]);
	}

	private static void pick(ClientGameTestContext ctx, BodyPart part) {
		double[] p = ctx.computeOnClient(mc -> screen(mc).spot(part));
		must(p != null, part + " can be seen");
		click(ctx, p[0], p[1]);
		must(ctx.computeOnClient(mc -> screen(mc).picked()) == part, "a click on " + part + " picks it");
	}

	/** The screen as it stands: its real widgets against each other. */
	private static void apart(ClientGameTestContext ctx, String when) {
		List<String> bad = ctx.computeOnClient(mc -> {
			HitboxScreen s = screen(mc);
			List<String> out = new ArrayList<>(HitboxLayout.wrong(s.boxes(), s.width, s.height));
			List<AbstractWidget> w = s.children().stream().filter(c -> c instanceof AbstractWidget).map(c -> (AbstractWidget) c).toList();
			for (int i = 0; i < w.size(); i++) for (int k = i + 1; k < w.size(); k++)
				if (w.get(i).getRectangle().intersection(w.get(k).getRectangle()) != null) out.add(w.get(i).getMessage().getString() + " on " + w.get(k).getMessage().getString());
			return out;
		});
		must(bad.isEmpty(), "nothing overlaps " + when + " " + bad);
	}

	private static void layouts() {
		int n = 0;
		List<String> bad = new ArrayList<>();
		for (int w = 320; w <= 3840; w += w < 800 ? 7 : 97) for (int h = 240; h <= 2160; h += h < 600 ? 5 : 83) {
			bad.addAll(HitboxLayout.wrong(HitboxLayout.bodies(w, h), w, h));
			bad.addAll(HitboxLayout.wrong(HitboxLayout.bodies(w, h, true), w, h));
			for (int guns : new int[] {1, 8, 30}) bad.addAll(HitboxLayout.wrong(HitboxLayout.guns(w, h, guns), w, h));
			bad.addAll(HitboxLayout.wrong(HitboxLayout.physics(w, h), w, h));
			bad.addAll(HitboxLayout.wrong(HitboxLayout.holes(w, h), w, h));
			n++;
		}
		must(bad.isEmpty(), "no overlap at " + n + " window sizes " + bad.stream().limit(5).toList());
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		layouts();
		ctx.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("time set 3000");
			world.getServer().runOnServer(s -> {
				HitSettings.SERVER.read("{}");
				WoundNet.send(s.getPlayerList().getPlayers().get(0));
			});
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			ctx.waitTicks(40);
			must(ctx.computeOnClient(mc -> HitClient.mayEdit), "the world's owner may edit");

			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(5);
			ctx.computeOnClient(HitboxScreenTest::screen);
			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(3);
			must(ctx.computeOnClient(mc -> mc.gui.screen() == null), "the key opens and closes it");
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("lrhitbox"));
			ctx.waitTicks(5);
			ctx.computeOnClient(HitboxScreenTest::screen);

			// The face, straight on: move the brain to the other side of it.
			ctx.waitTicks(10);
			apart(ctx, "on Bodies");
			ctx.takeScreenshot("hitbox_screen");
			ctx.runOnClient(mc -> screen(mc).turn(0, 0));
			press(ctx, "zoom", 0.5);
			ctx.waitTicks(20);
			pick(ctx, BodyPart.HEAD_RIGHT);
			press(ctx, "brain", 0.5);
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).brain == BodyPart.HEAD_RIGHT, "the server has the brain on the right");
			ctx.runOnClient(mc -> screen(mc).turn(24, -12));
			ctx.waitTicks(10);
			ctx.takeScreenshot("hitbox_head");
			press(ctx, "zoom", 0.5);
			ctx.runOnClient(mc -> screen(mc).turn(0, 0));
			ctx.waitTicks(20);

			pick(ctx, BodyPart.BELLY);
			press(ctx, "hearts", 7 / 20.0);
			press(ctx, "add.2", 0.5);
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).hearts(BodyPart.BELLY) == 7, "the server has the belly at 7 hearts");
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).has(BodyPart.BELLY, HitProfile.LIMP), "the belly makes it limp");
			pick(ctx, BodyPart.UPPER_ARM_LEFT);
			press(ctx, "hearts", 9.5 / 20);
			press(ctx, "mirror", 0.5);
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).hearts(BodyPart.UPPER_ARM_RIGHT) == 9.5f, "the other arm took the same");
			ctx.takeScreenshot("hitbox_set");
			press(ctx, "reset", 0.5);
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).same(HitProfile.fresh(HitProfile.Kind.ZOMBIE)), "Reset this one puts them back");

			// One creature of a kind has its own numbers and leaves the rest alone.
			press(ctx, "kind.4", 0.5);
			press(ctx, "next", 0.5);
			press(ctx, "side.whole", 0.5);
			press(ctx, "bleeds", 0.5);
			press(ctx, "side.part", 0.5);
			ctx.waitTicks(5);
			server(ctx, () -> HitSettings.SERVER.of(HitProfile.Kind.ANIMAL).bleeds && HitSettings.SERVER.write().contains("\"bleeds\":false"), "one animal no longer bleeds, the others do");
			press(ctx, "reset_all", 0.5);
			must(HitSettings.SERVER.write().contains("\"bleeds\":false"), "Reset all asks first");
			press(ctx, "reset_all", 0.5);
			ctx.waitTicks(5);
			server(ctx, () -> !HitSettings.SERVER.write().contains("\"bleeds\":true"), "and then does it");
			String[] names = {"zombie", "player", "villager", "people", "animal", "other"};
			ctx.runOnClient(mc -> screen(mc).turn(35, -12));
			for (int i = 1; i < 6; i++) {
				press(ctx, "kind." + i, 0.5);
				ctx.waitTicks(5);
				ctx.takeScreenshot("hitbox_" + names[i]);
			}
			press(ctx, "kind.0", 0.5);

			press(ctx, "tab.guns", 0.5);
			apart(ctx, "on Guns");
			GunSpec first = Guns.all().iterator().next();
			double was = HitSettings.SERVER.rate(first).rpm;
			press(ctx, "rate.0", 0.75);
			press(ctx, "mode.0", 0.5);
			ctx.waitTicks(5);
			server(ctx, () -> HitSettings.SERVER.rate(first).mode == HitSettings.BURST, "the server has it firing bursts");
			HitSettings.Rate r = HitSettings.SERVER.rate(first);
			must(Math.abs(r.rpm - 680) < 30 && r.rpm != was, "the server has the " + first.id + " at " + r.rpm + " a minute, it was " + was);
			ctx.takeScreenshot("hitbox_guns");
			press(ctx, "gun_reset.0", 0.5);
			server(ctx, () -> HitSettings.SERVER.rate(first).rpm == was, "its Reset puts the rate back");

			// 🧱 CHIPFALL: the Holes page: a slider here is the server's number, and Reset all puts it back.
			press(ctx, "tab.holes", 0.5);
			apart(ctx, "on Holes");
			press(ctx, "hole.0", 0.75);
			press(ctx, "hole.1", 1);
			server(ctx, () -> HitSettings.SERVER.holes.get(HitSettings.Holes.BORE) > 1.6, "the server has the bore at " + HitSettings.SERVER.holes.get(HitSettings.Holes.BORE));
			must(ctx.computeOnClient(mc -> HitClient.settings.holes.get(HitSettings.Holes.BORE)) == HitSettings.SERVER.holes.get(HitSettings.Holes.BORE), "the client and server bore differ");
			server(ctx, () -> HitSettings.SERVER.holes.get(HitSettings.Holes.STONE) == 3, "the server has the stone crater at 300%");
			ctx.takeScreenshot("hitbox_holes");
			press(ctx, "reset_all", 0.5);
			press(ctx, "reset_all", 0.5);
			server(ctx, () -> HitSettings.SERVER.holes.fresh(), "Reset all puts every hole number back");

			press(ctx, "count", 0.5);
			must(WoundHud.on(), "the count is on");
			ctx.runOnClient(mc -> mc.gui.screen().onClose());
			ctx.waitTicks(5);
			ctx.takeScreenshot("hitbox_count");
			ctx.runOnClient(mc -> WoundHud.set(false));

			// Someone who may not edit: all grey, and nothing he presses goes anywhere.
			ctx.runOnClient(mc -> HitClient.mayEdit = false);
			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(5);
			press(ctx, "tab.bodies", 0.5);
			press(ctx, "hearts", 0.9);
			press(ctx, "side.whole", 0.5);
			press(ctx, "apart", 0.5);
			press(ctx, "side.part", 0.5);
			must(HitSettings.SERVER.of(HitProfile.Kind.ZOMBIE).same(HitProfile.fresh(HitProfile.Kind.ZOMBIE)), "a guest changes nothing");
			ctx.takeScreenshot("hitbox_locked");
			ctx.runOnClient(mc -> HitClient.mayEdit = true);

			// The smallest window and a few odd ones.
			int[][] sizes = {{320, 240, 1}, {640, 480, 2}, {854, 480, 2}, {1920, 1080, 1}, {1000, 1000, 3}};
			for (int[] s : sizes) {
				ctx.getInput().resizeWindow(s[0], s[1]);
				ctx.runOnClient(mc -> {
					mc.options.guiScale().set(s[2]);
					mc.resizeGui();
				});
				ctx.waitTicks(5);
				apart(ctx, "in a window of " + s[0] + " x " + s[1] + " at scale " + s[2]);
				if (s[0] == 640) ctx.takeScreenshot("hitbox_small");
				if (s[0] == 640) {
					press(ctx, "tab.guns", 0.5);
					apart(ctx, "on Guns in the small window");
					ctx.takeScreenshot("hitbox_small_guns");
					press(ctx, "tab.bodies", 0.5);
				}
			}
			ctx.runOnClient(mc -> mc.gui.screen().onClose());
			sounds(ctx, world);
		}
	}

	private static void sounds(ClientGameTestContext ctx, TestSingleplayerContext world) {
		ctx.runOnClient(mc -> {
			int n = 0;
			for (var id : mc.getSoundManager().getAvailableSounds()) {
				if (!id.getNamespace().equals(LanternRing.MOD_ID) || !id.getPath().startsWith("gun_")) continue;
				must(mc.getSoundManager().getSoundEvent(id) != null && net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(id), id + " is registered");
				n++;
			}
			must(n == 11, "11 gun sounds are known: " + n);
			int files = 0;
			for (var e : mc.getResourceManager().listResources("sounds/gun", f -> f.getPath().endsWith(".ogg")).entrySet()) {
				try (JOrbisAudioStream in = new JOrbisAudioStream(e.getValue().open())) {
					must(in.getFormat().getChannels() == 1 && in.readAll().remaining() > 8000, e.getKey() + " plays, mono");
				} catch (java.io.IOException x) {
					throw new AssertionError("HITBOX " + e.getKey() + " does not play", x);
				}
				files++;
			}
			must(files == 28, "all 28 sound files are there: " + files);
		});
		// How a place answers: open air, a small room, a hall.
		BlockPos[] o = new BlockPos[1];
		world.getServer().runOnServer(s -> {
			ServerLevel level = s.getPlayerList().getPlayers().get(0).level();
			o[0] = s.getPlayerList().getPlayers().get(0).blockPosition().atY(150);
			box(level, o[0].offset(12, 0, 0), 2, 3);
			box(level, o[0].offset(-22, 0, 0), 13, 12);
		});
		ctx.waitTicks(20);
		ctx.runOnClient(mc -> {
			GunSounds.Space open = GunSounds.space(mc.level, Vec3.atCenterOf(o[0].above(30))), room = GunSounds.space(mc.level, Vec3.atCenterOf(o[0].offset(12, 1, 0))),
					hall = GunSounds.space(mc.level, Vec3.atCenterOf(o[0].offset(-22, 1, 0)));
			must(open.outdoors() > 0.9f, "open air sounds open: " + open);
			must(room.room() > 0.8f, "a small room sounds small: " + room);
			must(hall.hall() > 0.7f, "a hall sounds wide: " + hall);
			for (GunSpec g : Guns.all()) {
				GunSounds.shot(new WoundNet.Shot(1, mc.player.getId(), g.id, mc.player.getEyePosition(), new Vec3(5, 0, 0), 0, false));
				LanternRing.LOGGER.info("HITBOX shot heard: {}", g.id);
			}
			GunSounds.caseLands(mc.player.position());
			LanternRing.LOGGER.info("HITBOX case heard");
		});
		ctx.waitTicks(5);
		LanternRing.LOGGER.info("HITBOX all done");
	}

	private static void box(ServerLevel level, BlockPos mid, int r, int high) {
		for (BlockPos p : BlockPos.betweenClosed(mid.offset(-r - 1, -1, -r - 1), mid.offset(r + 1, high, r + 1))) {
			boolean wall = Math.abs(p.getX() - mid.getX()) > r || Math.abs(p.getZ() - mid.getZ()) > r || p.getY() < mid.getY() || p.getY() == mid.getY() + high;
			level.setBlock(p, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
		}
	}
}
