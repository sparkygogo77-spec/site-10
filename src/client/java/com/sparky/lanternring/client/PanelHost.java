package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/**
 * J's in-game tools (2026-12-06), one place for their keys and the panel's three ways to show:
 * the toggle key (backtick) opens the book (OVER), or pins the side panel (SIDE), or arms the panel beside the E
 * screen (DOCK); the screenshot key copies the frame to the clipboard (and opens the markup); the freeze key stops
 * the world and opens the markup with the free camera; the Lab key opens the book on the Lab page.
 */
public final class PanelHost {
	private static KeyMapping toggleKey, shotKey, freezeKey, labKey;
	private static int ticks;

	private PanelHost() {
	}

	public static KeyMapping toggleKey() {
		return toggleKey;
	}

	/** Registers the keys and the panel's drawing; called once from the client entrypoint. */
	public static void register(KeyMapping.Category category) {
		PanelSettings.file = FabricLoader.getInstance().getConfigDir().resolve("lanternring-panel.json");
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.coord_book", InputConstants.Type.KEYBOARD, InputConstants.KEY_GRAVE, category));
		shotKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.shot_clip", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, category));
		freezeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.freeze_markup", InputConstants.Type.KEYBOARD, InputConstants.KEY_F7, category));
		labKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.lab", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, category));
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("side_panel"), (g, tick) -> {
			Minecraft mc = Minecraft.getInstance();
			PanelSettings p = PanelSettings.get();
			if (p.shown && p.mode == PanelSettings.Mode.SIDE && mc.gui.screen() == null) {
				SidePanel.draw(g, mc, mc.getWindow().getGuiScaledWidth(), -1, -1, false);
			}
		});
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof InventoryScreen)) return;
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, dt) -> {
				if (visibleBeside()) SidePanel.draw(g, mc, s.width, mx, my, true);
			});
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !(visibleBeside() && SidePanel.click(mc, s.width, event.x(), event.y(), event.button())));
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sx, sy) -> !(visibleBeside() && SidePanel.scroll(mc, s.width, mx, my, sy)));
		});
	}

	private static boolean visibleBeside() {
		PanelSettings p = PanelSettings.get();
		return p.shown && (p.mode == PanelSettings.Mode.SIDE || p.mode == PanelSettings.Mode.DOCK);
	}

	public static void openBook(Minecraft mc) {
		mc.setScreenAndShow(new CoordBookScreen(toggleKey));
	}

	/** The one toggle key. */
	public static void toggle(Minecraft mc) {
		PanelSettings p = PanelSettings.get();
		if (p.mode == PanelSettings.Mode.OVER) {
			if (mc.gui.screen() == null) openBook(mc);
			return;
		}
		p.shown = !p.shown;
		p.save();
	}

	public static void tick(Minecraft mc) {
		MarkupScreen.Pending.tick(mc);
		CoordBookScreen.Snap.tick(mc);
		ShotPending.tick(mc);
		while (toggleKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) toggle(mc);
		}
		while (labKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) {
				CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.LAB;
				openBook(mc);
			}
		}
		while (shotKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) ShotPending.request();
		}
		while (freezeKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) MarkupScreen.open(mc, true);
		}
		// Keep the feed fresh while the panel is up, 5 seconds apart.
		PanelSettings p = PanelSettings.get();
		if (mc.player != null && p.shown && p.mode != PanelSettings.Mode.OVER && ticks++ % 100 == 0) {
			CoordHelper.fetch().thenAccept(f -> mc.execute(() -> {
				CoordBookScreen.DRAFT.feed = f;
				CoordBookScreen.DRAFT.tries = CoordDisk.tries();
				CoordBookScreen.DRAFT.running = CoordDisk.running();
			}));
		}
	}

	/** The one-key screenshot: the frame goes to the clipboard, no file; then, if wanted, the markup opens on the same moment. */
	public static final class ShotPending {
		private static boolean want;

		private ShotPending() {
		}

		static void request() {
			want = true;
		}

		static void tick(Minecraft mc) {
			if (!want) return;
			want = false;
			ShotCapture.grab(mc, img -> {
				String err = ShotClipboard.copy(img);
				if (mc.player != null) {
					mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(err.isEmpty() ? "Screenshot copied to the clipboard." : err));
				}
				if (err.isEmpty() && PanelSettings.get().markupAfterShot && mc.gui.screen() == null) MarkupScreen.open(mc, false);
			});
		}
	}
}
