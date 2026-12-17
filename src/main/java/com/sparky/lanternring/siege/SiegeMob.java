package com.sparky.lanternring.siege;

import org.jspecify.annotations.Nullable;

/** 🏰 One of a siege's horde: a walker, a Dread Runner, the brute or a ram. Belongs to its siege; never saved. */
public interface SiegeMob {
	@Nullable Siege siege();

	void join(Siege siege, int role);

	/** What it is there to do (Siege's roles). */
	int role();
}
