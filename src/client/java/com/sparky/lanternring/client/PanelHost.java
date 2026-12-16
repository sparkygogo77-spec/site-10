package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * J's in-game tools (2026-12-06), one place for their keys and the panel's drawing. The panel floats on the screen
 * while you play (answer "C"); it is drawn on top of the inventory, chests and the creative screen and takes clicks
 * there; its own key (backtick) frees the cursor on it without opening the inventory. The screenshot key copies the
 * frame to the clipboard (and opens the markup); the freeze key stops the world and opens the markup with the free
 * camera; the Lab key frees the cursor on the panel's Lab tab. There is no book any more.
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
			if (mc.gui.screen() == null && PanelSettings.get().shown) {
				PanelView.draw(g, mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), -1, -1, false);
			}
		});
		// On top of the inventory, chests, the creative screen: drawn last, first to take a click, a drag, the wheel or a key.
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				PanelSettings.get().showNew(com.sparky.lanternring.NewThings.latest()));
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?>)) return;
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, dt) -> {
				if (PanelSettings.get().shown) PanelView.draw(g, mc, s.width, s.height, mx, my, true);
			});
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !(PanelSettings.get().shown && PanelView.click(mc, s.width, s.height, event.x(), event.y(), event.button())));
			ScreenMouseEvents.allowMouseDrag(screen).register((s, event, dx, dy) -> !PanelView.drag(s.width, s.height, event.x(), event.y()));
			ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> !PanelView.release());
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sx, sy) -> !(PanelSettings.get().shown && PanelView.scroll(s.width, s.height, mx, my, sy)));
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> !PanelView.key(mc, event));
			ScreenKeyboardEvents.allowCharType(screen).register((s, event) -> !PanelView.typed(event));
		});
	}

	/** The panel's key: frees the cursor on the panel (and shows it first if it was hidden). */
	public static void toggle(Minecraft mc) {
		PanelSettings p = PanelSettings.get();
		p.shown = true;
		p.save();
		mc.setScreenAndShow(new PanelFocusScreen());
	}

	public static void tick(Minecraft mc) {
		MarkupScreen.Pending.tick(mc);
		PanelDraft.Snap.tick(mc);
		ShotPending.tick(mc);
		while (toggleKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) toggle(mc);
		}
		while (labKey.consumeClick()) {
			// 🌙 MOONFLIGHT2: not on the way to the moon (J pressed it by accident and lost the mouse half way).
			if (mc.player != null && mc.gui.screen() == null && !com.sparky.lanternring.client.moon.MoonClient.flying()) {
				PanelDraft.DRAFT.setTab(PanelDraft.Tab.LAB);
				toggle(mc);
			}
		}
		while (shotKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) ShotPending.request();
		}
		while (freezeKey.consumeClick()) {
			if (mc.player != null && mc.gui.screen() == null) MarkupScreen.open(mc, true);
		}
		// Keep the feed fresh while the panel is up, 5 seconds apart (the first read at once).
		if (mc.player != null && PanelSettings.get().shown && ticks++ % 100 == 0) PanelSend.refresh(mc);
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
