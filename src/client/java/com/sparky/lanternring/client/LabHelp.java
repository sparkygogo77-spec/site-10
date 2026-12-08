package com.sparky.lanternring.client;

import java.util.Map;

/** One plain line for every Ring Lab row: what it changes in the game (J, 2026-12-06: "controls arent explained well"). */
public final class LabHelp {
	private LabHelp() {
	}

	public static final Map<String, String> LINES = Map.ofEntries(
			Map.entry("super_sprint", "How fast the ring's super sprint runs."),
			Map.entry("sprint_carry", "How the lantern is held while you sprint."),
			Map.entry("takeoff", "The animation when you lift off into flight."),
			Map.entry("takeoff_stand", "The take-off pose when you start flying from standing still."),
			Map.entry("free_arm", "What your free arm does while you dart or glide."),
			Map.entry("soft_landing", "The landing you get by tapping down twice before the ground."),
			Map.entry("ground_halt", "How you stop when ground flight hits a wall."),
			Map.entry("super_fall_arm", "Where the ring arm points during a super fall."),
			Map.entry("super_landing", "The animation when a super jump lands."),
			Map.entry("super_wall", "The wall of force a super landing throws up."),
			Map.entry("super_crater", "Whether a super landing digs a crater everywhere or only when primed."),
			Map.entry("landing_slide", "How you slide out of a power landing."),
			Map.entry("arm_lead", "How much the ring arm points the way you fly."),
			Map.entry("flight_fx", "The trail or glow left behind while you fly."),
			Map.entry("flight_shake", "How hard the screen shakes at the sonic boom."),
			Map.entry("blast_fx", "The look of the blast when it hits."),
			Map.entry("drill_model", "The model of the blast drill."),
			Map.entry("ram_hole", "The hole the ram barrier leaves in a wall."),
			Map.entry("flight_slam", "How high you must be for a flight slam to trigger."),
			Map.entry("absorb_hold", "How the held shot looks while you absorb it."),
			Map.entry("hammer_swing", "Which swing the hammer uses."),
			Map.entry("punch", "The punch animation."),
			Map.entry("fp_arms", "The size of your arms in first-person punches."),
			Map.entry("blast_pose", "Where your free hand goes when you fire a blast."),
			Map.entry("wall_pose", "Your pose when you raise a wall."),
			Map.entry("dash_strike", "Whether a dash ends in a strike."),
			Map.entry("use_fx", "The look of a beam or tether when you use the ring."),
			Map.entry("beam_look", "The look of the ring beam."),
			Map.entry("omega_start", "How an omega beam starts."),
			Map.entry("omega_chain", "How omega beams chain from one target to the next."),
			Map.entry("construct_look", "The surface of the constructs you make."),
			Map.entry("wall_look", "The bricks of constructed walls."),
			Map.entry("barrier_surface", "The surface of barriers."),
			Map.entry("construct_opacity", "How see-through constructs are."),
			Map.entry("block_glow", "Which blocks give off light."),
			Map.entry("construct_rays", "Whether constructs shine rays of light."),
			Map.entry("construct_pig", "The look of the construct pig in the army."),
			Map.entry("construct_warden", "The look of the construct warden in the army."),
			Map.entry("ring_model", "The model of the ring in your hand and in the slot."),
			Map.entry("hand_pose", "How your first-person hand holds the ring."),
			Map.entry("ring_glow", "The glow around the ring."),
			Map.entry("charge_glow", "The glow while the ring charges."),
			Map.entry("charge_meter", "How the charge is shown on screen: levels, a bar or nothing."),
			Map.entry("lantern_model", "The model of the lantern."),
			Map.entry("nebula_light", "The light of the nebula lantern."),
			Map.entry("charge_style", "How you charge the lantern: in hand or on the ground."),
			Map.entry("set_down_size", "How big the lantern is when you set it down."),
			Map.entry("lantern_sun", "The light the lantern pulls in while it charges."),
			Map.entry("red_look", "The surface of the red corps' constructs."),
			Map.entry("red_lantern", "Which red lantern model is used."),
			Map.entry("dark_light", "The light of the dark lantern."),
			Map.entry("red_material", "The material of the red lantern."),
			Map.entry("yellow_look", "The surface of the yellow corps' constructs."),
			Map.entry("violet_look", "The surface of the violet corps' constructs."),
			Map.entry("blue_look", "The surface of the blue corps' constructs."),
			Map.entry("strength", "How many particles effects make: subtle, normal or intense."),
			Map.entry("screen_shake", "How much the screen shakes on hits and shots."),
			Map.entry("soul_sight", "Whom the soul stone lets you see through walls."));

	/** The line for a row; a row with no line says so rather than staying blank. */
	public static String of(String key) {
		return LINES.getOrDefault(key, "Steps through the takes of this feature.");
	}
}
