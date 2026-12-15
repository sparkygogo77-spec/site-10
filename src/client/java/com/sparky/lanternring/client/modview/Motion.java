package com.sparky.lanternring.client.modview;

import com.sparky.lanternring.client.RingModels;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * 🗺 MODVIEW: what plays on the viewer. A mob walks, attacks or stands; a ring's power comes on, goes off, or both in turn; a gun
 * fires. Each picture of a mob is its own live picture with these few things set over it, so the mob's own model does the moving.
 */
final class Motion {
	enum Play {
		WALK, ATTACK, STILL, CYCLE, ON, OFF, FIRE;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		/** What can play for each kind, the first by itself when it opens. */
		static List<Play> of(Subject.Kind kind) {
			return switch (kind) {
				case MOB -> List.of(WALK, ATTACK, STILL);
				case RING -> List.of(CYCLE, ON, OFF);
				case GUN -> List.of(FIRE, STILL);
				default -> List.of();
			};
		}
	}

	/** One attack, in ticks, then it starts again. */
	static final int ATTACK_TICKS = 30;
	/** A ring's turn: on for this long, then off for {@link #RING_OFF}. */
	static final float RING_ON = 3.2f, RING_OFF = 1.8f, FADE = 0.45f;
	/** How long a gun's round takes before the next. */
	static final float FIRE_EVERY = 1.4f;

	Play play = Play.STILL;
	private long since = System.nanoTime();
	/** The ring's light when it was last switched, so off fades from where it was. */
	private float from;

	void set(Play p) {
		from = power();
		play = p;
		since = System.nanoTime();
	}

	/** Seconds since this play began. */
	float seconds() {
		return (System.nanoTime() - since) / 1e9f;
	}

	/** Ticks since this play began, smooth between ticks. */
	float ticks() {
		return seconds() * 20f;
	}

	/** A ring's light now: 0 dark, 1 full (1.3 at the swell as it lights). */
	float power() {
		float t = seconds();
		return switch (play) {
			case ON -> RingModels.poweredFor(t);
			case OFF -> from * Math.max(0, 1 - t / FADE);
			case CYCLE -> {
				float c = t % (RING_ON + RING_OFF);
				if (c < RING_ON) yield RingModels.poweredFor(c);
				yield RingModels.poweredFor(RING_ON) * Math.max(0, 1 - (c - RING_ON) / FADE);
			}
			default -> 1;
		};
	}

	/** Whether the ring's power is on now (for the facts and the test). */
	boolean powered() {
		return power() > 0.5f;
	}

	/** Seconds into the gun's last round, or -1 while it rests. */
	float fired() {
		return play == Play.FIRE ? seconds() % FIRE_EVERY : -1;
	}

	/** Sets a mob's picture to stand in the viewer's light, face it and move as this play has it. */
	void pose(EntityRenderState st) {
		float t = ticks();
		st.lightCoords = 0xF000F0;
		st.outlineColor = 0;
		st.nameTag = null;
		st.scoreText = null;
		st.leashStates = null;
		st.shadowRadius = 0;
		st.shadowPieces.clear();
		st.displayFireAnimation = false;
		st.isInvisible = false;
		st.ageInTicks = t;
		if (!(st instanceof LivingEntityRenderState l)) return;
		l.bodyRot = 0;
		l.yRot = 0;
		l.xRot = 0;
		l.deathTime = 0;
		l.hasRedOverlay = false;
		l.isInvisibleToPlayer = false;
		boolean walk = play == Play.WALK, attack = play == Play.ATTACK;
		l.walkAnimationPos = walk ? t * 0.6f : 0;
		l.walkAnimationSpeed = walk ? 1f : 0;
		float phase = t % ATTACK_TICKS;
		Hooks h = Hooks.of(st.getClass());
		for (Field f : h.angry) set(f, st, attack);
		for (Field f : h.countdown) set(f, st, attack ? Math.max(0, 10 - phase) : 0);
		for (Field f : h.anims) {
			try {
				AnimationState a = (AnimationState) f.get(st);
				if (attack) a.start((int) (t - phase));
				else a.stop();
			} catch (ReflectiveOperationException | ClassCastException ignored) {
			}
		}
		if (st instanceof ArmedEntityRenderState armed) {
			boolean swing = attack && phase < 6;
			armed.swingAnimation = swing ? phase / 6f : 0;
			armed.currentSwing = swing ? new LivingEntity.SwingDescription(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, 6) : null;
		}
	}

	private static void set(Field f, Object o, Object v) {
		try {
			Class<?> t = f.getType();
			if (t == boolean.class) f.setBoolean(o, (Boolean) v);
			else if (t == float.class) f.setFloat(o, v instanceof Boolean b ? b ? 1 : 0 : ((Number) v).floatValue());
			else if (t == int.class) f.setInt(o, v instanceof Boolean b ? b ? 1 : 0 : Math.round(((Number) v).floatValue()));
		} catch (ReflectiveOperationException | IllegalArgumentException ignored) {
		}
	}

	/**
	 * The fields of a mob's picture that its model reads for an attack, found by name once per kind of picture: whether it is
	 * angry ({@code isAggressive}, {@code isCharging}, {@code isAngry}), how many ticks of a blow are left
	 * ({@code attackTicksRemaining} for golems and ravagers, {@code attackAnimationRemainingTicks} for hoglins), and the
	 * attack's own animation (wardens, creakings, and any of the mod's mobs that name theirs so).
	 */
	private record Hooks(List<Field> angry, List<Field> countdown, List<Field> anims) {
		private static final Map<Class<?>, Hooks> SEEN = new ConcurrentHashMap<>();

		static Hooks of(Class<?> c) {
			return SEEN.computeIfAbsent(c, k -> {
				List<Field> angry = new ArrayList<>(), countdown = new ArrayList<>(), anims = new ArrayList<>();
				for (Class<?> at = k; at != null && at != Object.class; at = at.getSuperclass()) for (Field f : at.getDeclaredFields()) {
					if (Modifier.isStatic(f.getModifiers())) continue;
					String n = f.getName();
					try {
						if (f.getType() == boolean.class && (n.equals("isAggressive") || n.equals("isCharging") || n.equals("isAngry") || n.equals("aggressive"))) {
							f.setAccessible(true);
							angry.add(f);
						} else if ((f.getType() == float.class || f.getType() == int.class) && n.toLowerCase(java.util.Locale.ROOT).contains("attack")
								&& (n.contains("Remaining") || n.contains("Ticks"))) {
							f.setAccessible(true);
							countdown.add(f);
						} else if (f.getType() == AnimationState.class && n.toLowerCase(java.util.Locale.ROOT).contains("attack")) {
							f.setAccessible(true);
							anims.add(f);
						}
					} catch (RuntimeException ignored) {
					}
				}
				return new Hooks(angry, countdown, anims);
			});
		}
	}
}
