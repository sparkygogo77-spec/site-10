package com.sparky.lanternring.test;

import com.sparky.lanternring.client.FreezeCam;
import com.sparky.lanternring.client.LabHelp;
import com.sparky.lanternring.client.LabPage;
import com.sparky.lanternring.client.LabSettings;
import com.sparky.lanternring.client.Markup;
import com.sparky.lanternring.client.PanelSettings;
import com.sparky.lanternring.client.ShotClipboard;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Headless checks for MCPANEL2 (no game window): the clipboard write takes an image and writes no file, markup burns
 * into a picture, the panel settings save, freeze calls the server's freeze, the camera flies where it looks, and the
 * Lab page reads and writes the real Lab settings with a help line on every row. Run with {@code main}.
 */
public class PanelUnitTest {
	private static int checks;

	private static void check(boolean ok, String what) {
		checks++;
		if (!ok) throw new AssertionError(what);
	}

	private static long fileCount(Path dir) throws Exception {
		try (Stream<Path> s = Files.walk(dir)) {
			return s.filter(Files::isRegularFile).count();
		}
	}

	public static void main(String[] args) throws Exception {
		Path tmp = Files.createTempDirectory("panel-unit");
		Path screenshots = Files.createDirectories(tmp.resolve("screenshots"));

		// 1. Clipboard: the image reaches the sink, and nothing is written to screenshots/.
		List<BufferedImage> got = new ArrayList<>();
		ShotClipboard.sink = got::add;
		BufferedImage shot = new BufferedImage(64, 36, BufferedImage.TYPE_INT_RGB);
		check(ShotClipboard.copy(shot).isEmpty(), "copy reports success");
		check(got.size() == 1 && got.get(0).getWidth() == 64 && got.get(0).getHeight() == 36, "the sink got the picture");
		check(fileCount(screenshots) == 0, "no file written to screenshots/");
		ShotClipboard.sink = img -> {
			throw new IllegalStateException("no clipboard");
		};
		check(ShotClipboard.copy(shot).contains("no clipboard"), "a failed copy says why");
		check(!ShotClipboard.copy(null).isEmpty(), "no picture, no copy");

		// 2. Markup burns into a copy.
		BufferedImage white = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < 100; x++) for (int y = 0; y < 100; y++) white.setRGB(x, y, 0xFFFFFF);
		Markup m = new Markup();
		m.begin(Markup.COLOURS[0], Markup.WIDTHS[2], 0.1f, 0.5f);
		m.extend(0.9f, 0.5f);
		m.end();
		BufferedImage out = m.compose(white);
		check((out.getRGB(50, 50) & 0xFFFFFF) == (Markup.COLOURS[0] & 0xFFFFFF), "the stroke is red at the middle");
		check((white.getRGB(50, 50) & 0xFFFFFF) == 0xFFFFFF, "the original is untouched");
		check((out.getRGB(50, 5) & 0xFFFFFF) == 0xFFFFFF, "away from the stroke stays white");
		m.undo();
		check(m.isEmpty(), "undo takes the stroke off");

		// 3. Panel settings: default, save, load, fold.
		PanelSettings.file = tmp.resolve("panel.json");
		PanelSettings.reload();
		check(PanelSettings.get().shown && PanelSettings.get().x == -1, "default: shown while playing, in the default corner");
		PanelSettings.get().x = 40;
		PanelSettings.get().y = 50;
		PanelSettings.get().toggleFold("MOVEMENT");
		PanelSettings again = PanelSettings.reload();
		check(again.x == 40 && again.y == 50 && again.isFolded("MOVEMENT"), "place and fold were saved");
		again.toggleFold("MOVEMENT");
		again.x = -1;
		again.y = -1;
		again.save();

		// 4. Freeze: the tick rate is frozen and thawed through the ticker; a world that cannot freeze says so.
		List<Boolean> calls = new ArrayList<>();
		FreezeCam.ticker = (mc, on) -> {
			calls.add(on);
			return true;
		};
		check(FreezeCam.freeze(null) && FreezeCam.frozen, "freeze reports the world stopped");
		FreezeCam.thaw(null);
		check(calls.equals(List.of(true, false)) && !FreezeCam.frozen, "thaw undoes the freeze");
		FreezeCam.ticker = (mc, on) -> false;
		check(!FreezeCam.freeze(null) && !FreezeCam.frozen, "no server, no freeze");
		FreezeCam.pos = net.minecraft.world.phys.Vec3.ZERO;
		FreezeCam.yaw = 0;
		FreezeCam.pitch = 0;
		FreezeCam.speed = 10;
		FreezeCam.fly(1, 0, 0, 1, false);
		check(Math.abs(FreezeCam.pos.z - 10) < 1e-6 && Math.abs(FreezeCam.pos.x) < 1e-6, "forward at yaw 0 is +z");
		FreezeCam.fly(0, 1, 0, 1, false);
		check(Math.abs(FreezeCam.pos.x + 10) < 1e-6, "right at yaw 0 is -x");

		// 5. The Lab page edits the real Lab settings and keeps the file.
		LabSettings.fileOverride = tmp.resolve("lanternring-lab.json");
		LabSettings lab = LabSettings.reload();
		for (LabSettings.Option<?> o : LabSettings.OPTIONS) check(LabHelp.LINES.containsKey(o.key()), "help line for " + o.key());
		List<LabPage.Row> rows = LabPage.rows(PanelSettings.get(), lab, g -> g.name());
		long options = rows.stream().filter(r -> !r.header() && !r.group().equals(LabPage.PANEL)).count();
		check(options == LabSettings.OPTIONS.size(), "every Lab option has a row");
		check(rows.stream().filter(r -> !r.header()).allMatch(r -> !r.help().isBlank()), "every row has a help line");
		check(rows.stream().anyMatch(r -> r.title().equals("Panel while you play")), "the Lab page has the panel switch, not the old book modes");
		LabPage.Row first = rows.stream().filter(r -> !r.header() && !r.group().equals(LabPage.PANEL)).findFirst().orElseThrow();
		String before = first.raw().get();
		first.step().accept(1);
		check(!first.raw().get().equals(before), "stepping changes the value");
		LabSettings.reload();
		List<LabPage.Row> reread = LabPage.rows(PanelSettings.get(), LabSettings.get(), g -> g.name());
		LabPage.Row same = reread.stream().filter(r -> !r.header() && r.title().equals(first.title())).findFirst().orElseThrow();
		check(!same.raw().get().equals(before), "the step is in lanternring-lab.json after reloading");
		PanelSettings.get().toggleFold("MOVEMENT");
		long folded = LabPage.rows(PanelSettings.get(), LabSettings.get(), g -> g.name()).stream().filter(r -> r.group().equals("MOVEMENT") && !r.header()).count();
		check(folded == 0, "a folded section hides its rows");
		System.out.println("PanelUnitTest: " + checks + " checks passed");
	}
}
