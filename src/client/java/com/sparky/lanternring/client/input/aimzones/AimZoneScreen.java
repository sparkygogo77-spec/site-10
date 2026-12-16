package com.sparky.lanternring.client.input.aimzones;

import com.sparky.lanternring.client.trees.rip.RipNumbersScreen;
import com.sparky.lanternring.input.aimzones.AimZones;
import java.util.Locale;
import java.util.function.DoubleFunction;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 🎯 AIM ZONES (J, 16 Dec: "i should be able to determine which part of my fov would begin switching between what my things
 * do"): the zones drawn on his own view, the game running behind. Drag the red ring to size the mob zone (degrees off the
 * crosshair where a mob takes the click), drag the green ring to size the tree grab (how far off a trunk he may look and still
 * rip it; the ring is drawn for a tree the slider's distance away); the sliders say the same in numbers, with the reaches.
 * What a click would do now is written under the crosshair as he looks round. Every change is his own, saved and sent.
 */
public final class AimZoneScreen extends Screen {
	private static final int WIDE = 140, ROW = 22;
	private final Screen back;
	/** The tree ring is drawn for a tree this many blocks away. */
	private static double ringAt = 10;
	private int dragging = 0;

	public AimZoneScreen(Screen back) {
		super(Component.translatable("screen.lanternring.aim_zones"));
		this.back = back;
	}

	private static AimZones.Sizes s() {
		return AimZonesClient.sizes();
	}

	@Override
	protected void init() {
		int left = 8, top = height - 6 * ROW - 8;
		addRenderableWidget(new Num(left, top, "Tree grab (blocks)", 0, AimZones.Sizes.GRAB_MAX, 0.1, z -> z.treeGrab(), v -> s().withTreeGrab((float) v)));
		addRenderableWidget(new Num(left, top + ROW, "Tree reach (blocks)", 2, AimZones.Sizes.REACH_MAX, 1, z -> z.treeReach(), v -> s().withTreeReach((float) v)));
		addRenderableWidget(new Num(left, top + 2 * ROW, "Mob zone (degrees)", 0, AimZones.Sizes.DEG_MAX, 0.5, z -> z.mobDeg(), v -> s().withMobDeg((float) v)));
		addRenderableWidget(new Num(left, top + 3 * ROW, "Mob reach (blocks)", 2, AimZones.Sizes.MOB_REACH_MAX, 1, z -> z.mobReach(), v -> s().withMobReach((float) v)));
		addRenderableWidget(new RingAt(left, top + 4 * ROW));
		addRenderableWidget(Button.builder(Component.literal(overlayText()), b -> {
			AimZonesClient.set(s().withOverlay((s().overlay() + 1) % 3));
			b.setMessage(Component.literal(overlayText()));
		}).bounds(left, top + 5 * ROW, WIDE, 20).build());
		int right = width - WIDE - 8;
		addRenderableWidget(Button.builder(Component.literal("Tree numbers..."), b -> minecraft.setScreenAndShow(new RipNumbersScreen(this)))
				.bounds(right, height - 2 * ROW - 8, WIDE, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Back to defaults"), b -> {
			AimZonesClient.set(AimZones.Sizes.DEFAULT);
			rebuildWidgets();
		}).bounds(right, height - 3 * ROW - 8, WIDE, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(right, height - ROW - 8, WIDE, 20).build());
	}

	private static String overlayText() {
		return switch (s().overlay()) {
			case 0 -> "Shown: off";
			case 1 -> "Shown: the one in use";
			default -> "Shown: all";
		};
	}

	private int mobR() {
		return AimZonesClient.mobRing(minecraft, height, s().mobDeg());
	}

	private int treeR() {
		return Math.max(3, AimZonesClient.treeRing(minecraft, height, s().treeGrab(), ringAt));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// The game shows through: the zones are drawn on his real view.
		g.fill(0, 0, width, height, 0x22000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		int cx = width / 2, cy = height / 2;
		int mr = mobR(), tr = treeR();
		// The mob zone: a lit disc edge, thick so it is easy to grab.
		AimZonesClient.ring(g, cx, cy, mr, dragging == 1 ? 0xFFFFC2B0 : AimZonesClient.MOB, 2);
		AimZonesClient.ring(g, cx, cy, mr - 3, 0x55FF7A5C, 1);
		AimZonesClient.ring(g, cx, cy, tr, dragging == 2 ? 0xFFC8FFD4 : AimZonesClient.TREE, 2);
		AimZonesClient.ring(g, cx, cy, tr - 3, 0x556FE08A, 1);
		g.fill(cx - 4, cy, cx + 5, cy + 1, 0xFFFFFFFF);
		g.fill(cx, cy - 4, cx + 1, cy + 5, 0xFFFFFFFF);
		// Labels above the rings (mob right, tree left), kept under the words at the top and clear of the buttons below.
		g.text(font, "Mob zone " + fmt(s().mobDeg()) + "°", Math.min(width - 70, cx + (int) (mr * 0.72) + 4), Math.max(64, cy - (int) (mr * 0.72) - 10), AimZonesClient.MOB);
		String treeLabel = "Tree grab " + fmt(s().treeGrab()) + " blocks (at " + fmt(ringAt) + ")";
		g.text(font, treeLabel, Math.max(4, cx - (int) (tr * 0.72) - 4 - font.width(treeLabel)), Math.max(64, cy - (int) (tr * 0.72) - 10), AimZonesClient.TREE);
		g.centeredText(font, title, cx, 8, 0xFFE8F4FF);
		g.centeredText(font, "Drag a ring to size its zone.", cx, 20, 0xFFB9C6D8);
		g.centeredText(font, "Red ring: a mob takes the click. Green: a tree does.", cx, 30, 0xFFB9C6D8);
		g.centeredText(font, "Anything else goes to what you hold.", cx, 40, 0xFFB9C6D8);
		AimZones.Target t = AimZonesClient.now();
		String what = switch (t.kind()) {
			case TREE -> "Now: a tree" + (t.off() > 0 ? ", " + fmt(t.off()) + " blocks off" : "") + " (use rips it)";
			case MOB -> "Now: " + (t.mob() == null ? "a mob" : t.mob().getName().getString()) + " in the mob zone";
			default -> "Now: nothing in a zone (the held item's own)";
		};
		g.centeredText(font, what, cx, 54, t.kind() == AimZones.Kind.TREE ? AimZonesClient.TREE : t.kind() == AimZones.Kind.MOB ? AimZonesClient.MOB : 0xFFE0E0E0);
	}

	private static String fmt(double v) {
		return String.format(Locale.ROOT, "%.1f", v);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
		if (super.mouseClicked(e, doubled)) return true;
		double d = Math.hypot(e.x() - width / 2.0, e.y() - height / 2.0);
		int mr = mobR(), tr = treeR();
		double dm = Math.abs(d - mr), dt = Math.abs(d - tr);
		if (Math.min(dm, dt) > 10) return false;
		dragging = dm <= dt ? 1 : 2;
		drag(d);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (dragging == 0) return super.mouseDragged(e, dx, dy);
		drag(Math.hypot(e.x() - width / 2.0, e.y() - height / 2.0));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (dragging != 0) {
			dragging = 0;
			rebuildWidgets();
			return true;
		}
		return super.mouseReleased(e);
	}

	private void drag(double r) {
		double ang = Math.atan(r / AimZonesClient.pxPerRad(minecraft, height));
		if (dragging == 1) AimZonesClient.set(s().withMobDeg((float) (Math.round(Math.toDegrees(ang) * 2) / 2.0)));
		else AimZonesClient.set(s().withTreeGrab((float) (Math.round(Math.tan(ang) * ringAt * 10) / 10.0)));
		// The sliders show the new sizes.
		rebuildWidgets();
	}

	@Override
	public void onClose() {
		if (back == null) super.onClose();
		else minecraft.setScreenAndShow(back);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static final class Num extends AbstractSliderButton {
		private final String label;
		private final double min, max, step;
		private final ToDoubleFunction<AimZones.Sizes> get;
		private final DoubleFunction<AimZones.Sizes> with;

		Num(int x, int y, String label, double min, double max, double step, ToDoubleFunction<AimZones.Sizes> get, DoubleFunction<AimZones.Sizes> with) {
			super(x, y, WIDE, 20, Component.empty(), (get.applyAsDouble(s()) - min) / (max - min));
			this.label = label;
			this.min = min;
			this.max = max;
			this.step = step;
			this.get = get;
			this.with = with;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(label + ": " + fmt(get.applyAsDouble(s()))));
		}

		@Override
		protected void applyValue() {
			double v = min + value * (max - min);
			AimZonesClient.set(with.apply(Math.round(v / step) * step));
		}
	}

	private static final class RingAt extends AbstractSliderButton {
		RingAt(int x, int y) {
			super(x, y, WIDE, 20, Component.empty(), (ringAt - 3) / 37.0);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal("Ring drawn at: " + fmt(ringAt)));
		}

		@Override
		protected void applyValue() {
			ringAt = Math.round(3 + value * 37);
		}
	}
}
