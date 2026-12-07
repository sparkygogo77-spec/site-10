package com.sparky.lanternring.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The Ring Lab as a page of the book (J, 2026-12-06: "the k lab is messy ... put it in the c-panel's look"). The rows
 * are grouped into sections that fold; every row has a plain one-line explanation and a chip you step with the
 * arrows. A first section holds the panel's own settings (how it shows, markup after a shot) and a how-to. The values
 * are the same {@link LabSettings} the old screen edits, saved to the same {@code lanternring-lab.json}.
 */
public final class LabPage {
	private LabPage() {
	}

	/** One line of the page: a section header, or a row with a help line and a chip. */
	public record Row(String group, boolean header, String title, String help, Supplier<String> value, Supplier<String> raw,
			IntConsumer step, boolean pick) {
		public static Row header(String group, String title) {
			return new Row(group, true, title, "", () -> "", () -> "", d -> {
			}, false);
		}
	}

	public static final String PANEL = "PANEL";

	/** Every row, with sections in {@code folded} left closed (their header stays). */
	public static List<Row> rows(PanelSettings panel, LabSettings lab, java.util.function.Function<LabSettings.Group, String> groupName) {
		List<Row> out = new ArrayList<>();
		out.add(Row.header(PANEL, "Panel and keys"));
		if (!panel.isFolded(PANEL)) {
			out.add(new Row(PANEL, false, "How the panel shows", panel.mode.help,
					() -> panel.mode.label, () -> panel.mode.name(), d -> {
						panel.mode = d >= 0 ? panel.mode.next() : prev(panel.mode);
						panel.save();
					}, false));
			out.add(new Row(PANEL, false, "Markup after the screenshot key",
					"After the one-key screenshot, open the pen over the picture so you can draw on it before sending.",
					() -> panel.markupAfterShot ? "On" : "Off", () -> String.valueOf(panel.markupAfterShot), d -> {
						panel.markupAfterShot = !panel.markupAfterShot;
						panel.save();
					}, false));
		}
		for (LabSettings.Group g : LabSettings.Group.values()) {
			List<LabSettings.Option<?>> options = LabSettings.tab(g);
			if (options.isEmpty()) continue;
			out.add(Row.header(g.name(), groupName.apply(g) + " (" + options.size() + ")"));
			if (panel.isFolded(g.name())) continue;
			for (LabSettings.Option<?> o : options) out.add(optionRow(lab, o, groupName.apply(g)));
		}
		return out;
	}

	private static <E extends Enum<E>> Row optionRow(LabSettings lab, LabSettings.Option<E> o, String group) {
		return new Row(o.group().name(), false, o.label(), LabHelp.of(o.key()),
				() -> o.valueLabel(o.current(lab)), () -> o.current(lab).name(), d -> {
					o.cycle(lab, d >= 0 ? 1 : -1);
					lab.save();
				}, o.isPick(o.current(lab)));
	}

	private static PanelSettings.Mode prev(PanelSettings.Mode m) {
		return PanelSettings.Mode.values()[Math.floorMod(m.ordinal() - 1, PanelSettings.Mode.values().length)];
	}
}
