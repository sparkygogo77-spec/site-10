package com.sparky.lanternring.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The panel's own key frees the cursor on it without opening the inventory (J, 2026-12-06). This is not a page and
 * not a book: it draws nothing but the panel over the running world, passes the keys it does not use, and the same
 * key (or Esc) gives the mouse back. The world keeps running.
 */
public class PanelFocusScreen extends Screen {
	public PanelFocusScreen() {
		super(Component.literal("Panel"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		// The world stays as it is: no shade behind the panel.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		PanelView.draw(g, minecraft, width, height, mouseX, mouseY, true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (PanelView.click(minecraft, width, height, event.x(), event.y(), event.button())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return PanelView.drag(width, height, event.x(), event.y()) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return PanelView.release() || super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		return PanelView.scroll(width, height, mx, my, sy) || super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (PanelView.key(minecraft, event)) return true;
		PanelDraft d = PanelDraft.DRAFT;
		int k = event.key();
		if (PanelHost.toggleKey() != null && PanelHost.toggleKey().matches(event)) {
			onClose();
			return true;
		}
		// Left and right step through the chats, like the wheel.
		if (k == 263 || k == 262) {
			d.pane.step(d.feed.chats(), k == 262 ? 1 : -1);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return PanelView.typed(event) || super.charTyped(event);
	}

	@Override
	public void removed() {
		PanelDraft.DRAFT.typing = false;
		PanelView.release();
		super.removed();
	}
}
