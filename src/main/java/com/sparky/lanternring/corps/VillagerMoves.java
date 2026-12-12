package com.sparky.lanternring.corps;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

/**
 * BLUEVILLAGE: a Blue Lantern villager's clothes and moves by name, the same names tools/bluevillage writes into
 * cuberig/bluevillager.json. What a villager is doing is decided on the server ({@link Act}); the clip that shows it
 * is picked on each client.
 */
public final class VillagerMoves {
	/** What it's busy with, synced to the clients. */
	public enum Act {
		NONE, WORK, TALK, TRADE, WAVE, CHEER;

		static Act of(int i) {
			return i >= 0 && i < values().length ? values()[i] : NONE;
		}
	}

	/** Every outfit in the rig, and the clip of its trade. */
	public static final List<String> JOBS = List.of("farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric", "armorer",
			"weaponsmith", "toolsmith", "butcher", "leatherworker", "mason", "coachman");

	private VillagerMoves() {
	}

	/** Its outfit: its job's, the coachman's, or "" for the plain suit. */
	public static String outfit(CorpsVillager v) {
		if (v.isCoachman()) return "coachman";
		Holder<VillagerProfession> p = v.getVillagerData().profession();
		String name = p.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return JOBS.contains(name) ? name : "";
	}

	/** The move each job does at its block. */
	public static String workClip(String outfit) {
		return switch (outfit) {
			case "farmer" -> "work_till";
			case "fisherman" -> "work_cast";
			case "shepherd" -> "work_shear";
			case "fletcher", "leatherworker" -> "work_whittle";
			case "librarian" -> "work_read";
			case "cartographer" -> "work_map";
			case "cleric" -> "work_pray";
			case "armorer", "weaponsmith", "toolsmith", "mason" -> "work_hammer";
			case "butcher" -> "work_chop";
			default -> "talk";
		};
	}
}
