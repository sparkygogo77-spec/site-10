package com.sparky.lanternring.client;

import com.sparky.lanternring.web.WebPosePlayer;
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
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((h, s, c) -> {
			SENT_STATE[0] = SENT_STATE[1] = -1;
			REMOTE.clear();
			REMOTE_BODY.clear();
		});
	}

	/** WEB5: another player's wrist, eased to the turn their client last sent. */
	private static final class Remote {
		float roll = (float) WebState.SWINGING.roll, prev = roll, target = roll;
		WebState state = WebState.SWINGING;
	}

	/** Other players' wrists by entity id x 2 + hand; what this client last sent for each hand. */
	private static final it.unimi.dsi.fastutil.ints.Int2ObjectMap<Remote> REMOTE = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
	private static final int[] SENT_STATE = {-1, -1};
	private static final float[] SENT_ROLL = new float[2];

	/** Player {@code entity}'s hand {@code hand} is now in state {@code state} (ordinal) turning to {@code roll} degrees. */
	static void remote(int entity, int hand, int state, float roll) {
		if (state < 0 || state >= WebState.values().length) return;
		Remote r = REMOTE.computeIfAbsent(entity * 2 + hand, k -> new Remote());
		r.state = WebState.values()[state];
		r.target = roll;
	}

	/** Player {@code entity}'s wrist turn on {@code hand}, degrees, between ticks (the swing's turn until one is sent). */
	public static float remoteRoll(int entity, int hand, float partial) {
		Remote r = REMOTE.get(entity * 2 + hand);
		return r == null ? (float) WebState.SWINGING.roll : Mth.lerp(partial, r.prev, r.roll);
	}

	/**
	 * How far a remote wrist moves toward its target in one tick for a state that eases in over {@code enter} ticks:
	 * most of the way by then, as the shooter's own does.
	 */
	public static float remoteEase(int enter) {
		return Math.min(1f, 2.2f / Math.max(1, enter));
	}

	/** Whether a hand's new state or turn is worth sending: a new state, or the turn moved more than 4 degrees. */
	public static boolean worthSending(int sentState, float sentRoll, int state, float roll) {
		return state != sentState || Math.abs(roll - sentRoll) > 4f;
	}

	/** WEB6: this player's body take, and other players' by entity id. */
	private static final WebPosePlayer BODY = new WebPosePlayer();
	private static final it.unimi.dsi.fastutil.ints.Int2ObjectMap<WebPosePlayer> REMOTE_BODY = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

	/** WEB6: the take player for entity {@code entity}'s body (this player's own, or another's), or null. */
	public static WebPosePlayer body(int entity, boolean self) {
		return self ? BODY : REMOTE_BODY.get(entity);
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
			// WEB5: everyone watching sees this wrist turn: the state and the turn it is heading to.
			if (worthSending(SENT_STATE[h], SENT_ROLL[h], s.ordinal(), roll)
					&& net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.sparky.lanternring.net.WebLinePayload.TYPE)) {
				SENT_STATE[h] = s.ordinal();
				SENT_ROLL[h] = roll;
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
						new com.sparky.lanternring.net.WebLinePayload(player.getId(), h, com.sparky.lanternring.net.WebLinePayload.STATE, roll, 0, 0, s.ordinal()));
			}
		}
		for (var it = REMOTE.int2ObjectEntrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (mc.level == null || mc.level.getEntity(e.getIntKey() / 2) == null) {
				it.remove();
				continue;
			}
			Remote r = e.getValue();
			r.prev = r.roll;
			r.roll += (r.target - r.roll) * remoteEase(r.state.enter);
		}
		WebState next = WebState.lead(HANDS[0].state, HANDS[1].state);
		// WEB6: the body plays the leading state's take; others' bodies theirs, from the states they send.
		BODY.tick(next);
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (int key : REMOTE.keySet()) {
			int entity = key / 2;
			if (!seen.add(entity)) continue;
			Remote r0 = REMOTE.get(entity * 2), r1 = REMOTE.get(entity * 2 + 1);
			WebState a = r0 == null ? WebState.IDLE : r0.state, b = r1 == null ? WebState.IDLE : r1.state;
			REMOTE_BODY.computeIfAbsent(entity, k -> new WebPosePlayer()).tick(WebState.lead(a, b));
		}
		REMOTE_BODY.keySet().removeIf(e -> !seen.contains(e));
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
