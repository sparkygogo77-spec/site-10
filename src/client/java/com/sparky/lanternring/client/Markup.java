package com.sparky.lanternring.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * J's markup over a picture: strokes kept as fractions of the screen (0 to 1) so they land in the same place on the
 * picture at any size. {@link #compose} burns them into a copy of the picture. Pure Java: no game classes.
 */
public final class Markup {
	/** The pen colours, in the order of the chips. */
	public static final int[] COLOURS = {0xFFE5484D, 0xFFFFD43B, 0xFF46C37B, 0xFF3E8BFF, 0xFFFFFFFF, 0xFF111111};
	public static final String[] COLOUR_NAMES = {"red", "yellow", "green", "blue", "white", "black"};
	/** Pen widths as a fraction of the picture's height. */
	public static final float[] WIDTHS = {0.004f, 0.008f, 0.016f};

	public static final class Stroke {
		public final int colour;
		public final float width;
		public final List<float[]> points = new ArrayList<>();

		public Stroke(int colour, float width) {
			this.colour = colour;
			this.width = width;
		}
	}

	private final List<Stroke> strokes = new ArrayList<>();
	private Stroke current;

	public List<Stroke> strokes() {
		return strokes;
	}

	public boolean isEmpty() {
		return strokes.isEmpty();
	}

	public void begin(int colour, float width, float fx, float fy) {
		current = new Stroke(colour, width);
		current.points.add(new float[] {fx, fy});
		strokes.add(current);
	}

	public void extend(float fx, float fy) {
		if (current != null) current.points.add(new float[] {fx, fy});
	}

	public void end() {
		current = null;
	}

	public void undo() {
		if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
		current = null;
	}

	public void clear() {
		strokes.clear();
		current = null;
	}

	/** A copy of the picture with every stroke drawn on it. The picture itself is not touched. */
	public BufferedImage compose(BufferedImage base) {
		BufferedImage out = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_RGB);
		var g = out.createGraphics();
		g.drawImage(base, 0, 0, null);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int w = base.getWidth(), h = base.getHeight();
		for (Stroke s : strokes) {
			g.setColor(new Color(s.colour, true));
			g.setStroke(new BasicStroke(Math.max(2f, s.width * h), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			if (s.points.size() == 1) {
				float[] p = s.points.get(0);
				int r = Math.max(1, Math.round(s.width * h / 2f));
				g.fillOval(Math.round(p[0] * w) - r, Math.round(p[1] * h) - r, r * 2, r * 2);
				continue;
			}
			for (int i = 1; i < s.points.size(); i++) {
				float[] a = s.points.get(i - 1), b = s.points.get(i);
				g.drawLine(Math.round(a[0] * w), Math.round(a[1] * h), Math.round(b[0] * w), Math.round(b[1] * h));
			}
		}
		g.dispose();
		return out;
	}
}
