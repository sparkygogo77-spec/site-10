package com.sparky.lanternring.client;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 💚 RINGLAB: one blocky 8x8 icon per tile of the Ring Powers lab, drawn pixel by pixel ('#' lit, '+' dark green, '.'
 * empty), so each power reads at a glance like an item in the hotbar.
 */
final class PowerIcons {
	private static final Map<String, String[]> ICONS = Map.ofEntries(
			Map.entry("SHIELD", new String[] {
					"+######+",
					"#++++++#",
					"#+####+#",
					"#+#++#+#",
					"#+####+#",
					"+#++++#+",
					".+#++#+.",
					"..+##+.."}),
			Map.entry("DRILL", new String[] {
					"##......",
					"+###....",
					"++####..",
					"+++#####",
					"+++#####",
					"++####..",
					"+###....",
					"##......"}),
			Map.entry("BLAST", new String[] {
					"#..+#..#",
					".#.+#.#.",
					"..####..",
					"++####++",
					"..####..",
					".#.#+.#.",
					"#..#+..#",
					"...#+..."}),
			Map.entry("BEAM", new String[] {
					"........",
					"+.......",
					"++....+.",
					"########",
					"########",
					"++....+.",
					"+.......",
					"........"}),
			Map.entry("WALL", new String[] {
					"########",
					"#+++#+++",
					"########",
					"++#+++#+",
					"########",
					"#+++#+++",
					"########",
					"++++++++"}),
			Map.entry("SAW", new String[] {
					"#..##..#",
					".######.",
					".##++##.",
					"##+..+##",
					"##+..+##",
					".##++##.",
					".######.",
					"#..##..#"}),
			Map.entry("HAMMER", new String[] {
					"########",
					"########",
					"#++##++#",
					"...++...",
					"...##...",
					"...++...",
					"...##...",
					"..####.."}),
			Map.entry("DOME", new String[] {
					"........",
					"..####..",
					".#+..+#.",
					"#+....+#",
					"#......#",
					"#......#",
					"########",
					"++++++++"}),
			Map.entry("BLACK_HOLE", new String[] {
					"..+##+..",
					".#++++#.",
					"#+.++.+#",
					"#+.....#",
					"#.....+#",
					"#+.++.+#",
					".#++++#.",
					"..+##+.."}),
			Map.entry("PORTAL", new String[] {
					"..####..",
					".#++++#.",
					"#++##++#",
					"#+#..#+#",
					"#+#..#+#",
					"#++##++#",
					".#++++#.",
					"..####.."}),
			Map.entry("CHARGE", new String[] {
					"+######+",
					"#++++++#",
					"#+####+#",
					"#+#++#+#",
					"#+#++#+#",
					"#+####+#",
					"#++++++#",
					"+######+"}),
			Map.entry("VILLAGER", new String[] {
					"..++++..",
					"..++++..",
					"..++++..",
					".##++##.",
					".#+##+#.",
					".##++##.",
					"..++++..",
					"..++++.."}));

	private PowerIcons() {
	}

	/** Draws the icon at (x, y), each pixel {@code px} screen pixels; brighter when the tile is picked. */
	static void draw(GuiGraphicsExtractor g, String name, int x, int y, int px, boolean on) {
		String[] rows = ICONS.get(name);
		if (rows == null) return;
		int lit = on ? 0xFF7DFF95 : 0xFF4FD86B;
		int dark = on ? 0xFF2D8A45 : 0xFF1F5E31;
		for (int r = 0; r < rows.length; r++) {
			String row = rows[r];
			for (int c = 0; c < row.length(); c++) {
				char ch = row.charAt(c);
				if (ch == '.') continue;
				g.fill(x + c * px, y + r * px, x + (c + 1) * px, y + (r + 1) * px, ch == '#' ? lit : dark);
			}
		}
	}
}
