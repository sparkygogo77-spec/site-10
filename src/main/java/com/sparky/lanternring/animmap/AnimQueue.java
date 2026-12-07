package com.sparky.lanternring.animmap;

import com.sparky.lanternring.testview.TickStepper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * GAMEANIMMAP: the queue row under the map. Click a step (or a whole chain) to add it; Play runs the queue in the
 * world one step after another. The clock is TESTVIEW's {@link TickStepper}: a tick of the queue happens only on a
 * tick the world runs, so F7 freezes it on the same tick and a step moves it one. Plain Java, unit-tested.
 */
public final class AnimQueue {
	/** One queued step: which animation, which step, which variant of it (may be empty), how long. */
	public record Item(String anim, String step, String variant, String label, int ticks) {
	}

	public static final int MAX = 24;

	private final List<Item> items = new ArrayList<>();
	private TickStepper clock;
	private int playing = -1;

	public List<Item> items() {
		return Collections.unmodifiableList(items);
	}

	public boolean add(Item it) {
		if (items.size() >= MAX) return false;
		items.add(it);
		stop();
		return true;
	}

	/** Adds every step of the chain (a step with variants adds the picked one). */
	public int addChain(AnimMap.Anim a, java.util.function.Function<AnimMap.Step, AnimMap.Variant> picked) {
		int n = 0;
		for (AnimMap.Step s : a.chain()) {
			AnimMap.Variant v = s.variants().isEmpty() ? null : picked.apply(s);
			if (add(item(a, s, v))) n++;
		}
		return n;
	}

	public static Item item(AnimMap.Anim a, AnimMap.Step s, AnimMap.Variant v) {
		String label = a.label() + ": " + (v == null ? s.label() : v.label());
		return new Item(a.id(), s.id(), v == null ? "" : v.id(), label, s.ticks());
	}

	public void remove(int i) {
		if (i < 0 || i >= items.size()) return;
		items.remove(i);
		stop();
	}

	public void clear() {
		items.clear();
		stop();
	}

	public int totalTicks() {
		int t = 0;
		for (Item it : items) t += it.ticks();
		return t;
	}

	/** Starts from the first item; false when the queue is empty. */
	public boolean play() {
		if (items.isEmpty()) return false;
		clock = new TickStepper(totalTicks());
		playing = -1;
		return true;
	}

	public void stop() {
		clock = null;
		playing = -1;
	}

	public boolean running() {
		return clock != null && !clock.done();
	}

	public TickStepper clock() {
		return clock;
	}

	/** The item the current tick falls in (-1 when not playing). */
	public int playing() {
		return playing;
	}

	/** Tick inside the playing item, 1-based (0 when not playing). */
	public int tickInItem() {
		if (clock == null || playing < 0) return 0;
		int t = clock.tick();
		for (int i = 0; i < playing; i++) t -= items.get(i).ticks();
		return t;
	}

	/**
	 * One world tick. Returns the index of an item that STARTS on this tick (the world plays it), -1 otherwise.
	 * {@code worldRuns} false (F7 freeze) holds the queue on its tick.
	 */
	public int tick(boolean worldRuns) {
		if (clock == null || !clock.advance(worldRuns)) return -1;
		int t = clock.tick(), at = 0;
		for (int i = 0; i < items.size(); i++) {
			int end = at + items.get(i).ticks();
			if (t <= end) {
				boolean starts = i != playing;
				playing = i;
				return starts ? i : -1;
			}
			at = end;
		}
		return -1;
	}

	/** "2/4 Charging: Slow hold-up  tick 12/60", or "" when not playing. */
	public String label() {
		if (clock == null || playing < 0) return "";
		Item it = items.get(playing);
		return (playing + 1) + "/" + items.size() + " " + it.label() + "  tick " + tickInItem() + "/" + it.ticks()
				+ (clock.done() ? " (done)" : clock.paused() ? " (paused)" : "");
	}
}
