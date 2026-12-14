package com.sparky.lanternring.wound;

import java.util.Arrays;

/**
 * 🩸 BULLETWOUND: what a bullet does to one kind of body, every number J's to set on the hitbox screen: which piece of the
 * head holds the brain (one shot there kills), how many hearts a 1911 round takes anywhere else, and what else a part's
 * wound adds. Plain numbers, no Minecraft classes.
 */
public final class HitProfile {
	/** What a wound adds. */
	public static final int SLOW = 1, STAGGER = 2, LIMP = 4, ARM_DROP = 8, GROUND = 16;
	public static final int[] EFFECTS = {SLOW, STAGGER, LIMP, ARM_DROP, GROUND};
	public static final String[] EFFECT_KEYS = {"slow", "stagger", "limp", "arm_drop", "ground"};

	/** 🩹 WOUNDSALL: what a shot creature does about it. */
	public static final int TURN = 1, FLEE = 2, PACK = 4, HERD = 8, YELP = 16, BLINK = 32;
	public static final int[] MOODS = {TURN, FLEE, PACK, HERD, YELP, BLINK};
	public static final String[] MOOD_KEYS = {"turn", "flee", "pack", "herd", "yelp", "blink"};
	public static final float MAX_HIDE = 8;

	/** The kinds of body, each with its own numbers. */
	public enum Kind {
		ZOMBIE, PLAYER, VILLAGER, PEOPLE, ANIMAL, OTHER;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** The brain's piece, or null for none. */
	public BodyPart brain;
	public boolean bleeds, comesApart;
	/** The force a round needs to go in (a 1911 up close is 1); below it, it stops in the skin. */
	public float hide;
	/** How far a round throws it: 1 a person, 0 not at all. */
	public float flinch = 1;
	public int moods;
	public final float[] hearts = new float[BodyPart.ALL.length];
	public final int[] effects = new int[BodyPart.ALL.length];

	public float hearts(BodyPart p) {
		return hearts[p.ordinal()];
	}

	public boolean has(BodyPart p, int effect) {
		return (effects[p.ordinal()] & effect) != 0;
	}

	public boolean mood(int m) {
		return (moods & m) != 0;
	}

	/** How thick the hide is on this part: soft under the belly, at the jaw and on a trunk, nothing on a wing. */
	public float hide(BodyPart p) {
		return hide * switch (p) {
			case JAW, TRUNK -> 0.45f;
			case BELLY, NECK -> 0.6f;
			case WING_LEFT, WING_RIGHT -> 0;
			case SHELL -> 2;
			case CHEST, SIDE_LEFT, SIDE_RIGHT, HORN, CROWN, FOREHEAD -> 1;
			default -> 0.75f;
		};
	}

	/**
	 * These numbers with what J changed for the whole kind laid over them: each one of {@code kind} that is not as it starts
	 * ({@code was}) wins, the rest stays this creature's own.
	 */
	public HitProfile under(HitProfile kind, HitProfile was) {
		HitProfile c = copy();
		if (kind.brain != was.brain) c.brain = kind.brain;
		if (kind.bleeds != was.bleeds) c.bleeds = kind.bleeds;
		if (kind.comesApart != was.comesApart) c.comesApart = kind.comesApart;
		if (kind.hide != was.hide) c.hide = kind.hide;
		if (kind.flinch != was.flinch) c.flinch = kind.flinch;
		c.moods = c.moods & ~(kind.moods ^ was.moods) | kind.moods & (kind.moods ^ was.moods);
		for (int i = 0; i < hearts.length; i++) {
			if (kind.hearts[i] != was.hearts[i]) c.hearts[i] = kind.hearts[i];
			int d = kind.effects[i] ^ was.effects[i];
			c.effects[i] = c.effects[i] & ~d | kind.effects[i] & d;
		}
		return c;
	}

	public HitProfile copy() {
		HitProfile c = new HitProfile();
		c.set(this);
		return c;
	}

	public void set(HitProfile o) {
		brain = o.brain;
		bleeds = o.bleeds;
		comesApart = o.comesApart;
		hide = o.hide;
		flinch = o.flinch;
		moods = o.moods;
		System.arraycopy(o.hearts, 0, hearts, 0, hearts.length);
		System.arraycopy(o.effects, 0, effects, 0, effects.length);
	}

	public boolean same(HitProfile o) {
		return brain == o.brain && bleeds == o.bleeds && comesApart == o.comesApart && hide == o.hide && flinch == o.flinch && moods == o.moods && Arrays.equals(hearts, o.hearts) && Arrays.equals(effects, o.effects);
	}

	private HitProfile put(float h, int e, BodyPart... parts) {
		for (BodyPart p : parts) {
			hearts[p.ordinal()] = h;
			effects[p.ordinal()] = e;
		}
		return this;
	}

	/** The numbers a kind starts with (Reset goes back to these). A 1911 round in the chest takes 4 hearts, as it always did. */
	public static HitProfile fresh(Kind kind) {
		HitProfile p = new HitProfile();
		p.put(8, STAGGER, BodyPart.HEAD_LEFT, BodyPart.HEAD_RIGHT, BodyPart.FOREHEAD, BodyPart.CROWN, BodyPart.HEAD_BACK);
		p.put(5, STAGGER, BodyPart.JAW).put(6, STAGGER, BodyPart.NECK).put(4, 0, BodyPart.CHEST).put(3, STAGGER | SLOW, BodyPart.BELLY);
		p.put(3, LIMP | ARM_DROP | STAGGER, BodyPart.SIDE_LEFT, BodyPart.SIDE_RIGHT);
		p.put(2, ARM_DROP, BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_ARM_RIGHT, BodyPart.LOWER_ARM_LEFT, BodyPart.LOWER_ARM_RIGHT);
		p.put(1, ARM_DROP, BodyPart.HAND_LEFT, BodyPart.HAND_RIGHT);
		p.put(2.5f, LIMP, BodyPart.UPPER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT, BodyPart.LOWER_LEG_LEFT, BodyPart.LOWER_LEG_RIGHT);
		p.put(1.5f, LIMP, BodyPart.FOOT_LEFT, BodyPart.FOOT_RIGHT);
		p.put(1, 0, BodyPart.TAIL).put(1.5f, GROUND, BodyPart.WING_LEFT, BodyPart.WING_RIGHT).put(2, STAGGER, BodyPart.TRUNK).put(0.5f, 0, BodyPart.HORN).put(2, 0, BodyPart.SHELL);
		p.brain = BodyPart.HEAD_LEFT;
		p.comesApart = kind == Kind.ZOMBIE;
		p.bleeds = kind == Kind.PLAYER || kind == Kind.VILLAGER || kind == Kind.ANIMAL;
		if (kind == Kind.PLAYER) {
			// 🩹 WOUNDSALL: a leg slows a player and an arm sways the aim; nothing freezes or throws him about, and no round kills him at once.
			for (int i = 0; i < p.effects.length; i++) p.effects[i] &= BodyPart.ALL[i].side() ? 0 : LIMP | ARM_DROP;
			p.brain = null;
		}
		return p;
	}

	/** 🩹 WOUNDSALL: the numbers one creature starts with: its kind's, then what it is itself. */
	public static HitProfile fresh(Kind kind, Creatures.Creature c) {
		HitProfile p = fresh(kind);
		p.bleeds = c.bleeds();
		p.comesApart = kind == Kind.ZOMBIE || c.stuff() == Creatures.Stuff.BONE && c.plan() == Creatures.Plan.PERSON;
		p.hide = c.hide();
		p.flinch = c.flinch();
		p.moods = c.moods();
		if (!c.brain()) p.brain = null;
		if (c.plan() == Creatures.Plan.PERSON) return p;
		for (BodyPart b : BodyPart.ALL) {
			int i = b.ordinal();
			if (b.side()) p.effects[i] = STAGGER | SLOW;
			// What are arms on a person are its front legs.
			if (b.arm() && c.plan() != Creatures.Plan.GIANT) {
				BodyPart leg = BodyPart.ALL[i - BodyPart.UPPER_ARM_LEFT.ordinal() + BodyPart.UPPER_LEG_LEFT.ordinal()];
				p.hearts[i] = p.hearts[leg.ordinal()];
				p.effects[i] = p.effects[leg.ordinal()];
			}
			if (b == BodyPart.TAIL && c.plan() == Creatures.Plan.FISH) p.effects[i] = SLOW | LIMP;
			if (b.wing() && c.plan() == Creatures.Plan.FISH) p.effects[i] = LIMP;
			if (b.wing() && c.plan() == Creatures.Plan.BIRD) p.effects[i] = STAGGER;
		}
		return p;
	}
}
