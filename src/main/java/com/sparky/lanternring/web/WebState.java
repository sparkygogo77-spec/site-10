package com.sparky.lanternring.web;

/**
 * Every state the web-shooters can be in, each with its own arm animation, view change and sound (WEB3, J 6 Dec:
 * "the animations for every action, for everything coded nearly and change in the game we may need a corresponding
 * animation in reaction"; "when pulling back slingshotting with the web since were going into another state").
 * The client (WebFeel) eases from one state's pose to the next over {@link #enter} ticks (the state being left
 * gives {@link #leave}; the longer wins), so no change is a snap. The same table is handovers/open/web3-states.json.
 * <p>
 * Arm numbers: {@link #roll} is the wrist's turn about the forearm in degrees, 0 = palm up (the nozzle on the inside
 * of the wrist faces up: "when you initially shoot you are shooting from your wrist upward"), growing as the wrist
 * turns in (90 = palm toward the body, 180 = palm down). {@link #reach} moves the fist along the arm, blocks (+ out,
 * - drawn in). {@link #tremble} is a shake of the fist, blocks. {@link #fov} multiplies the view (1 = none).
 */
public enum WebState {
	IDLE("Nothing out", "arm low and forward, palm in", 90, 0, 0, 4, 4, "none", null, true),
	FIRED("Line shot, flying", "the wrist flips palm up and the fist kicks out as the line leaves the wrist", 0, 0.06, 0, 2, 3,
			"none", "entity.slime.squish_small", false),
	ATTACHED("Line stuck", "a small recoil back toward the shoulder as it bites, palm up", 10, -0.05, 0, 2, 3,
			"none", "block.slime_block.step", false),
	SWINGING("Swinging on the line", "the arm reaches along the line to its anchor, palm up and a little in", 25, 0, 0, 4, 4,
			"none (FEEL adds wind)", null, true),
	PULLING("Pulling back on the line (the slingshot)",
			"the wrist turns in, then rolls further in with the pull toward nearly palm down; the fist draws back toward the shoulder",
			Double.NaN, -0.22, 0.012, 5, 3, "narrows with the pull, to 0.92 at full", "item.crossbow.loading_start", true),
	ARMED("Slingshot armed (pulled nearly full)", "held nearly palm down and in, drawn right back, the fist shaking with the strain",
			Double.NaN, -0.24, 0.022, 2, 1, "held narrow (0.92)", "item.crossbow.loading_end", true),
	LAUNCHED("Let go: flung over the wall", "both fists thrown forward, the wrists snapping back to palm up", 0, 0.12, 0, 1, 6,
			"snaps back wide at once, then widens with the speed (up to 1.1)", "item.crossbow.shoot", false),
	ZIP("Zipping to a surface", "the arm hauls the line in, fist drawn back, palm in", 70, -0.12, 0.004, 3, 4,
			"a little wider with the zip's speed (up to 1.05)", "entity.fishing_bobber.retrieve", true),
	SLAM("Dragged down into a ground slam", "the arm drives down along the line, palm down", 180, 0.08, 0.006, 2, 5,
			"widens as you are dragged down (up to 1.08)", "item.trident.riptide_1", true),
	GRAB("Holding something on the line", "palm down and in, taking the weight, fist drawn in", 130, -0.1, 0.003, 4, 3,
			"none", "item.lead.tied", true),
	THROW("Throwing what the line held", "the fist whips forward and the wrist opens palm up", 0, 0.15, 0, 1, 6,
			"a small kick wider (1.03), easing back", "item.trident.throw", true);

	/** Plain words for the state, the arm animation and the view (the Builder's table). */
	public final String label, arm, view;
	/** The wrist's turn, degrees (NaN: driven by the line's tension, {@link #pullRoll}). */
	public final double roll;
	/** The fist along the arm (blocks) and its shake (blocks). */
	public final double reach, tremble;
	/** Ticks to ease into this state, and out of it into the next. */
	public final int enter, leave;
	/** The sound played on entering (a sound id), or null; whether WebFeel plays it (false: the move itself already does). */
	public final String sound;
	public final boolean feelPlaysSound;

	/** Pulling back: the wrist first turns this far in, then rolls on with the tension to {@link #PULL_DOWN_IN} at full. */
	public static final double PULL_TURN = 60, PULL_DOWN_IN = 160;
	/** The pull counts as armed from this tension on. */
	public static final double ARMED_AT = 0.85;
	/** The narrowest the view goes at full pull. */
	public static final double PULL_FOV = 0.92;

	WebState(String label, String arm, double roll, double reach, double tremble, int enter, int leave, String view, String sound,
			boolean feelPlaysSound) {
		this.label = label;
		this.arm = arm;
		this.roll = roll;
		this.reach = reach;
		this.tremble = tremble;
		this.enter = enter;
		this.leave = leave;
		this.view = view;
		this.sound = sound;
		this.feelPlaysSound = feelPlaysSound;
	}

	/**
	 * The wrist's turn when pulling back with {@code tension} 0..1 (J: "when you pull back and start walking back i need
	 * them to turn then slowly rotate further inward toward being nearly face down but in"): {@link #PULL_TURN} at once,
	 * then eased on with the pull to {@link #PULL_DOWN_IN}.
	 */
	public static double pullRoll(double tension) {
		double t = Math.max(0, Math.min(1, tension));
		double s = t * t * (3 - 2 * t);
		return PULL_TURN + (PULL_DOWN_IN - PULL_TURN) * s;
	}

	/** This state's wrist turn, degrees, at {@code tension}. */
	public double roll(double tension) {
		return Double.isNaN(roll) ? pullRoll(tension) : roll;
	}

	/** The view's multiplier in this state at {@code tension} 0..1 and a fling's {@code rush} 0..1 (1 = unchanged). */
	public double fov(double tension, double rush) {
		return switch (this) {
			case PULLING, ARMED -> 1 - (1 - PULL_FOV) * Math.max(0, Math.min(1, tension));
			case LAUNCHED -> 1 + 0.1 * rush;
			case ZIP -> 1 + 0.05 * rush;
			case SLAM -> 1 + 0.08 * rush;
			case THROW -> 1.03;
			default -> 1;
		};
	}

	/** How a hand is pulling back: {@link #ARMED} from {@link #ARMED_AT}, else {@link #PULLING}. */
	public static WebState pull(double tension) {
		return tension >= ARMED_AT ? ARMED : PULLING;
	}

	/**
	 * WEB5: the WEBPOSES Blender move this state's whole-body take comes from (handovers/open/webposes.md, packed by
	 * tools/web_poses_pack.py into assets/lanternring/poses/web_poses.json), or null when the state has none (the
	 * arm aimed along the line is the whole animation).
	 */
	public String poseMove() {
		return switch (this) {
			case FIRED -> "aim";
			case PULLING, ARMED -> "sling";
			case LAUNCHED -> "boost";
			case ZIP -> "pull";
			case SLAM -> "slam";
			case THROW -> "throw";
			default -> null;
		};
	}

	/** The take this state plays (a WEBPOSES code such as "S1"), or null: the first of each move until J keeps one. */
	public String poseTake() {
		String move = poseMove();
		if (move == null) return null;
		String prefix = switch (move) {
			case "aim" -> "A";
			case "sling" -> "S";
			case "boost" -> "B";
			case "pull" -> "U";
			case "slam" -> "M";
			default -> "T";
		};
		return prefix + 1;
	}

	/** Which of two states leads the view and the sounds (the one further along a move). */
	public static WebState lead(WebState a, WebState b) {
		return a.ordinal() >= b.ordinal() ? a : b;
	}
}
