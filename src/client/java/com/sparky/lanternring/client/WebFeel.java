package com.sparky.lanternring.client;

import com.sparky.lanternring.web.WebState;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;

/**
 * The web-shooters' state machine on the local player (WEB3): each tick it reads every hand's {@link WebState} from
 * WebShooterClient, eases the wrist's turn and the fist's reach from where they were to the new state's over the
 * longer of the old state's leave and the new one's enter (J: "every state change above gets its in-between
 * animation"), plays the new state's sound, eases the view (narrower as the slingshot is pulled, snapped back wide
 * on the launch) and tells {@link FeelEvents}.
 */
public final class WebFeel {
	private static final class Hand {
		WebState state = WebState.IDLE;
		float roll = 90f, reach, prevRoll = 90f, prevReach, fromRoll = 90f, fromReach, shake;
		int t, len = 1;
	}

	private static final Hand[] HANDS = {new Hand(), new Hand()};
	private static WebState lead = WebState.IDLE;
	private static float fov = 1f, prevFov = 1f, rush;
	/** Tests: state changes seen, and the last leading state. */
	public static int changes;

	private WebFeel() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(WebFeel::tick);
	}

	/** The leading state now. */
	public static WebState lead() {
		return lead;
	}

	/** Line {@code hand}'s state now. */
	public static WebState state(int hand) {
		return HANDS[hand].state;
	}

	/** The wrist's turn for {@code hand}, degrees (0 palm up, 90 palm in, 180 palm down), between ticks. */
	public static float roll(int hand, float partial) {
		Hand a = HANDS[hand];
		return Mth.lerp(partial, a.prevRoll, a.roll);
	}

	/** The fist along the arm for {@code hand}, blocks (+ out, - drawn in), between ticks. */
	public static float reach(int hand, float partial) {
		Hand a = HANDS[hand];
		return Mth.lerp(partial, a.prevReach, a.reach);
	}

	/** How hard {@code hand}'s fist shakes, blocks. */
	public static float tremble(int hand) {
		return HANDS[hand].shake;
	}

	/** The web view's multiplier, scaled by the game's FOV effects slider. */
	public static float fov(float effectScale) {
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		return 1f + (Mth.lerp(partial, prevFov, fov) - 1f) * effectScale;
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) return;
		// GAMEANIMMAP2: an animation map step sets both hands' state (and a stand-in pull) for its ticks.
		WebState forced = AnimRehearsal.web();
		double tension = forced != null ? AnimRehearsal.webTension() : WebShooterClient.tension();
		// The rush: a fling's own, else the speed (zips and slams), 0..1.
		float speed = (float) player.getDeltaMovement().length();
		rush = Math.max(WebShooterClient.rush(1f), Mth.clamp((speed - 0.4f) / 1.2f, 0f, 1f));
		for (int h = 0; h < 2; h++) {
			Hand a = HANDS[h];
			a.prevRoll = a.roll;
			a.prevReach = a.reach;
			WebState s = forced != null ? forced : WebShooterClient.state(h);
			if (s != a.state) {
				a.fromRoll = a.roll;
				a.fromReach = a.reach;
				a.len = Math.max(1, Math.max(a.state.leave, s.enter));
				a.t = 0;
				for (FeelEvents l : FeelEvents.LISTENERS) l.webHand(h, a.state, s);
				a.state = s;
				changes++;
			}
			if (a.t < a.len) a.t++;
			float k = a.t / (float) a.len;
			k = k * k * (3 - 2 * k);
			boolean pull = s == WebState.PULLING || s == WebState.ARMED;
			float roll = (float) s.roll(tension), reach = (float) (pull ? s.reach * Math.max(0.15, tension) : s.reach);
			a.roll = Mth.lerp(k, a.fromRoll, roll);
			a.reach = Mth.lerp(k, a.fromReach, reach);
			a.shake = (float) (s.tremble * (pull ? tension : 1) * k);
		}
		WebState next = WebState.lead(HANDS[0].state, HANDS[1].state);
		prevFov = fov;
		if (next != lead) {
			// The launch snaps the narrowed view straight back (J: "launch in preparation").
			if (next == WebState.LAUNCHED) prevFov = fov = Math.max(fov, 1f);
			if (next.feelPlaysSound && next.sound != null) play(player, next.sound, next == WebState.ARMED ? 0.9f : 0.5f);
			for (FeelEvents l : FeelEvents.LISTENERS) l.webLead(lead, next);
			lead = next;
		}
		float want = (float) next.fov(tension, rush);
		fov += (want - fov) * (want < fov ? 0.2f : 0.3f);
		for (FeelEvents l : FeelEvents.LISTENERS) l.webTick(lead, tension, rush);
	}

	private static void play(LocalPlayer player, String id, float volume) {
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		if (sound != null) player.playSound(sound, volume, 1f);
	}
}
