package com.sparky.lanternring.moon;

/** 🌙 The flight to the moon, the moon itself and the way home: everything the server and the client both need. */
public final class MoonFlight {
	private MoonFlight() {
	}

	public static void register() {
		MoonSettings.load();
		MoonBlocks.init();
		MoonWorld.init();
		MoonNet.init();
		MoonTrips.register();
		MoonCommand.register();
	}
}
