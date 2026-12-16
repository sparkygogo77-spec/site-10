package com.sparky.lanternring.client;

import com.sparky.lanternring.Builds;
import com.sparky.lanternring.ClientHooks;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.net.AnvilInputPayload;
import com.sparky.lanternring.net.BuildAreaPayload;
import com.sparky.lanternring.net.BuildStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The bearer's side of the Build mode (see Builds): while a build is being chosen, left-click
 * shows the next design (crouch: the one before) instead of mining, the mouse wheel scrolls designs
 * (crouch: their materials); and every client traces the
 * areas it's told about on the ground in glowing motes, like the Anvil's drill bit marker.
 */
public final class BuildInput {
	private static int phase = Builds.NONE;
	private static int cost;

	private BuildInput() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BuildStatePayload.TYPE, (payload, context) -> {
			phase = payload.phase();
			cost = payload.cost();
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildAreaPayload.TYPE, (payload, context) -> {
			// The outline is only sent to the builder, in their ring's colour.
			Corps before = CorpsTint.enter(Corps.held(context.player()));
			draw(payload);
			CorpsTint.restore(before);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> phase = Builds.NONE);
		ClientHooks.buildBusy = () -> phase == Builds.CLEAR || phase == Builds.CHOOSE;
	}

	/** What the design showing costs while choosing (0.1% = 1), else 0. */
	public static int designCost() {
		return phase == Builds.CHOOSE ? cost : 0;
	}

	/** True while left-click picks designs: a build is waiting and the Build ring is in hand. */
	public static boolean choosing(Minecraft mc) {
		if (phase != Builds.CHOOSE || mc.player == null || mc.player.isUsingItem()) return false;
		ItemStack main = mc.player.getMainHandItem();
		return main.getItem() instanceof PowerRingItem && PowerRingItem.getMode(main) == RingMode.BUILD;
	}

	/** Before vanilla handles the keys: each left-click is the next (or previous) design. */
	public static void startTick(Minecraft mc) {
		if (!choosing(mc)) return;
		while (mc.options.keyAttack.consumeClick()) {
			if (!ClientPlayNetworking.canSend(AnvilInputPayload.TYPE)) continue;
			ClientPlayNetworking.send(new AnvilInputPayload(com.sparky.lanternring.client.LanternShift.down() ? AnvilInputPayload.BUILD_PREV : AnvilInputPayload.BUILD_NEXT));
		}
	}

	private static double scrolled;

	/**
	 * The mouse wheel while choosing (from MouseHandlerMixin): each notch down is the next design
	 * (up, the one before), or with crouch the design's next materials, instead of the hotbar.
	 *
	 * @return true if the scroll was used
	 */
	public static boolean scroll(Minecraft mc, double amount) {
		if (mc.gui.screen() != null || !choosing(mc)) {
			scrolled = 0;
			return false;
		}
		scrolled += amount;
		boolean materials = com.sparky.lanternring.client.LanternShift.down();
		while (Math.abs(scrolled) >= 1) {
			boolean back = scrolled > 0;
			scrolled -= back ? 1 : -1;
			if (!ClientPlayNetworking.canSend(AnvilInputPayload.TYPE)) continue;
			int action = materials ? (back ? AnvilInputPayload.BUILD_MATERIAL_PREV : AnvilInputPayload.BUILD_MATERIAL_NEXT)
					: (back ? AnvilInputPayload.BUILD_PREV : AnvilInputPayload.BUILD_NEXT);
			ClientPlayNetworking.send(new AnvilInputPayload(action));
		}
		return true;
	}

	// ---- the outline ------------------------------------------------------------------------------

	private static void draw(BuildAreaPayload area) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 c = area.center();
		// While sizing, a broad line with a broken one turning inside it; once chosen, the plain line.
		boolean locked = area.locked();
		double width = locked ? 0.16 : 0.24;
		Vec3 x = new Vec3(1, 0, 0), z = new Vec3(0, 0, 1);
		AimLines.show("build", area.shape() + ":" + Math.round(area.radius() * 4) + locked + area.rim().hashCode(), c, locked ? 14 : 5, true, () -> {
			java.util.List<AimLines.Line> lines = new java.util.ArrayList<>();
			switch (area.shape()) {
				case Builds.SQUARE -> {
					double h = Math.round(area.radius()) + 0.5;
					lines.add(AimLines.outline(x, z, new double[][] {{-h, -h}, {h, -h}, {h, h}, {-h, h}}, width));
				}
				case Builds.PAINT -> {
					// The painted edge: every edge block joined to its neighbours.
					java.util.Set<Long> cells = new java.util.HashSet<>();
					for (int packed : area.rim()) cells.add((long) (packed >> 16) << 32 | (short) (packed & 0xFFFF) & 0xFFFFFFFFL);
					double ox = Math.floor(c.x) + 0.5 - c.x, oz = Math.floor(c.z) + 0.5 - c.z;
					for (long cell : cells) {
						int dx = (int) (cell >> 32), dz = (int) cell;
						for (int[] to : new int[][] {{1, 0}, {0, 1}, {1, 1}, {1, -1}}) {
							if (!cells.contains((long) (dx + to[0]) << 32 | (dz + to[1]) & 0xFFFFFFFFL)) continue;
							lines.add(new AimLines.Line(new double[][] {{ox + dx, 0, oz + dz}, {ox + dx + to[0], 0, oz + dz + to[1]}}, width, 0, 0, true));
						}
					}
				}
				default -> {
					double rad = area.radius() + 0.5;
					lines.add(AimLines.circle(rad, width, 0, 0));
					if (!locked && rad > 2) lines.add(AimLines.circle(rad * 0.8, width * 0.7, 12, 0.015));
				}
			}
			return lines;
		});
	}


}
