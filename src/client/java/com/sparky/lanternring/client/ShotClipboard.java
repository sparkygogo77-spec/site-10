package com.sparky.lanternring.client;

import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Puts a picture on the Windows clipboard as an image (J, 2026-12-06: "copies it to keyboard for pasting and doesnt
 * save"). It writes nothing under {@code screenshots/}. The normal way is Java's own clipboard; when Java has no
 * display (headless) it falls back to one short PowerShell call that reads a temp file in the system temp folder and
 * deletes it straight after. Tests swap {@link #sink} for a fake that records the image.
 */
public final class ShotClipboard {
	/** Where a picture goes; a test replaces this. */
	public interface Sink {
		void put(BufferedImage image) throws Exception;
	}

	public static volatile Sink sink = ShotClipboard::toSystem;

	private ShotClipboard() {
	}

	/** Copies the picture. Returns "" when it worked, else a plain-words reason. */
	public static String copy(BufferedImage image) {
		if (image == null) return "There is no picture to copy.";
		try {
			sink.put(image);
			return "";
		} catch (Exception e) {
			return "Could not copy the picture: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
		}
	}

	private static void toSystem(BufferedImage image) throws Exception {
		if (!GraphicsEnvironment.isHeadless()) {
			try {
				Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageSelection(image), null);
				return;
			} catch (RuntimeException e) {
				// fall through to the PowerShell way
			}
		}
		Path tmp = Files.createTempFile("lanternring-clip", ".png");
		try {
			ImageIO.write(image, "png", tmp.toFile());
			String script = "Add-Type -AssemblyName System.Windows.Forms,System.Drawing;"
					+ "$i=[System.Drawing.Image]::FromFile('" + tmp.toString().replace("'", "''") + "');"
					+ "[System.Windows.Forms.Clipboard]::SetImage($i);$i.Dispose()";
			Process p = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command", script).redirectErrorStream(true).start();
			if (!p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new IOException("PowerShell took too long");
			}
			if (p.exitValue() != 0) throw new IOException("PowerShell said no");
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	private record ImageSelection(BufferedImage image) implements Transferable {
		@Override
		public DataFlavor[] getTransferDataFlavors() {
			return new DataFlavor[] {DataFlavor.imageFlavor};
		}

		@Override
		public boolean isDataFlavorSupported(DataFlavor flavor) {
			return DataFlavor.imageFlavor.equals(flavor);
		}

		@Override
		public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
			if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
			return image;
		}
	}
}
