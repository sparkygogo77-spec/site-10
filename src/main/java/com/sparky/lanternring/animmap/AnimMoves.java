package com.sparky.lanternring.animmap;

import com.sparky.lanternring.web.WebState;
import java.util.Locale;
import java.util.Map;

/**
 * GAMEANIMMAP2: which real move in the game a map step plays (plain Java, so AnimMapUnitTest reads the table with no
 * game). The ring's Charging steps drive the charge poses (ChargeMotion's arms, and ChargeTakes' whole-body takes) on
 * a stand-in charge clock; the variation picks the take. Construct steps build the matching construct's preview.
 * Webshooter steps set WEB3's {@link WebState} by name (the step id minus "web-").
 */
public final class AnimMoves {
	public enum Kind {
		CHARGE, CONSTRUCT, WEB, NONE
	}

	/** Where in the charge a step sits: lifting into it, the light building, or letting go. */
	public enum Phase {
		IN, LOOP, OUT
	}

	/**
	 * A step's move. {@code what}: for CHARGE the take (GAME = the mod's own arm motion, SLOW = the same held up slower,
	 * L1C = the lean and push into the port, K3C = the kneel and lift); for CONSTRUCT the construct (WALL, SHIELD,
	 * HAMMER); for WEB the {@link WebState} name.
	 */
	public record Move(Kind kind, Phase phase, String what) {
		public static final Move NONE = new Move(Kind.NONE, Phase.LOOP, "");

		public boolean plays() {
			return kind != Kind.NONE;
		}

		/** Plain words for the action bar ("charge, lean and push", "web: PULLING"). */
		public String words() {
			return switch (kind) {
				case CHARGE -> "charge " + phase.name().toLowerCase(Locale.ROOT) + ", " + TAKE_WORDS.getOrDefault(what, what);
				case CONSTRUCT -> "construct, " + what.toLowerCase(Locale.ROOT);
				case WEB -> "web state " + what;
				case NONE -> "";
			};
		}
	}

	/**
	 * The Builder's charge takes (lantern-charge clip takes) to the game's. "game" is the mod's own; the Builder's three
	 * other takes have no exact twin in the jar, so each plays the nearest one (guessed, J to say): the slow hold-up is
	 * the game's arms on a slower build, the quick pump is L1c's two pushes into the port, the two-handed cradle is K3c's
	 * lantern lifted to the chest.
	 */
	public static final Map<String, String> TAKES = Map.of("charge-game", "GAME", "charge-slow", "SLOW", "charge-pump", "L1C",
			"charge-cradle", "K3C");
	static final Map<String, String> TAKE_WORDS = Map.of("GAME", "as in the game", "SLOW", "slow hold-up",
			"L1C", "lean and push (L1c)", "K3C", "kneel and lift (K3c)");
	public static final Map<String, String> CONSTRUCTS = Map.of("construct-wall", "WALL", "construct-shield", "SHIELD",
			"construct-hammer", "HAMMER");

	private AnimMoves() {
	}

	/** The move for a step id and its picked variation id ("" or null when it has none). */
	public static Move of(String step, String variant) {
		if (step == null) return Move.NONE;
		String v = variant == null ? "" : variant;
		if (step.startsWith("web-")) {
			String name = step.substring(4).toUpperCase(Locale.ROOT);
			try {
				WebState.valueOf(name);
			} catch (IllegalArgumentException e) {
				return Move.NONE;
			}
			return new Move(Kind.WEB, Phase.LOOP, name);
		}
		if (step.startsWith("charge")) {
			Phase phase = step.endsWith("-in") ? Phase.IN : step.endsWith("-out") ? Phase.OUT : Phase.LOOP;
			String take = phase == Phase.LOOP ? TAKES.getOrDefault(v, "GAME") : "GAME";
			return new Move(Kind.CHARGE, phase, take);
		}
		if (step.startsWith("construct")) return new Move(Kind.CONSTRUCT, Phase.LOOP, CONSTRUCTS.getOrDefault(v, "WALL"));
		return Move.NONE;
	}
}
