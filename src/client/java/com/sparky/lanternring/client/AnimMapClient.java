package com.sparky.lanternring.client;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.animmap.AnimMap;
import com.sparky.lanternring.animmap.AnimQueue;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * GAMEANIMMAP: the animation maps in the game (the panel's Anims tab). The maps are the Builder's own
 * {@code <id>.animmap.json} files, shipped under assets/lanternring/animmap, so F3+T reloads them (JARSWAP ladder a).
 * Which map shows follows the mob in front of him, else what he holds (ring and lantern share the ring's map). Picking
 * a step plays it in the world on him; the queue plays one step after another on TESTVIEW's tick stepper (F7 freezes it).
 */
public final class AnimMapClient {
	/** What the map is for: the map, and how he has it ("held" or "looking at"). */
	public record Target(AnimMap map, String how, String key) {
	}

	private static final Map<String, AnimMap> MAPS = new TreeMap<>();
	public static final AnimQueue QUEUE = new AnimQueue();
	/** Picked animation per map, picked step per animation, picked variant per step. */
	private static final Map<String, String> PICKED_ANIM = new HashMap<>();
	private static final Map<String, Integer> PICKED_STEP = new HashMap<>(), PICKED_VARIANT = new HashMap<>();
	public static String loadError = "";
	/** The map the queue was filled from (so the queue still plays when he looks away). */
	private static AnimMap queueMap;

	private AnimMapClient() {
	}

	public static void register() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(LanternRing.id("animmap"),
				(ResourceManagerReloadListener) AnimMapClient::reload);
		ClientTickEvents.END_CLIENT_TICK.register(AnimMapClient::tick);
	}

	static void reload(ResourceManager manager) {
		MAPS.clear();
		StringBuilder bad = new StringBuilder();
		Map<Identifier, Resource> found = manager.listResources("animmap", id -> id.getPath().endsWith(".animmap.json"));
		for (Map.Entry<Identifier, Resource> e : found.entrySet()) {
			try (Reader r = e.getValue().openAsReader()) {
				StringBuilder sb = new StringBuilder();
				char[] buf = new char[4096];
				for (int n; (n = r.read(buf)) > 0; ) sb.append(buf, 0, n);
				AnimMap m = AnimMap.parse(e.getKey().getPath(), sb.toString());
				MAPS.put(m.id, m);
			} catch (Exception ex) {
				if (bad.length() > 0) bad.append("; ");
				bad.append(ex.getMessage());
				LanternRing.LOGGER.warn("Animation map {} not read: {}", e.getKey(), ex.toString());
			}
		}
		loadError = bad.toString();
		LanternRing.LOGGER.info("Animation maps: {} read ({})", MAPS.size(), String.join(", ", MAPS.keySet()));
	}

	public static Map<String, AnimMap> maps() {
		return MAPS;
	}

	/** The mob in front of him first, else the main hand, else the off hand. */
	public static Target target(Minecraft mc) {
		if (mc.player == null) return null;
		Entity e = mc.crosshairPickEntity;
		if (e != null && e != mc.player) {
			String key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
			AnimMap m = AnimMap.pick(MAPS, key);
			if (m != null) return new Target(m, "looking at", key);
		}
		for (ItemStack s : new ItemStack[] {mc.player.getMainHandItem(), mc.player.getOffhandItem()}) {
			if (s.isEmpty()) continue;
			String key = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
			AnimMap m = AnimMap.pick(MAPS, key);
			if (m != null) return new Target(m, "held", key);
		}
		if (e != null && e != mc.player) return new Target(null, "looking at", BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
		ItemStack main = mc.player.getMainHandItem();
		return new Target(null, "held", main.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(main.getItem()).getPath());
	}

	// ---- what is picked

	public static AnimMap.Anim anim(AnimMap m) {
		String id = PICKED_ANIM.get(m.id);
		AnimMap.Anim a = id == null ? null : m.anim(id);
		if (a != null) return a;
		// First made one of the model's own, else the first made, else the first.
		for (int i = m.firstOwn(); i < m.anims.size(); i++) if (m.anims.get(i).made()) return m.anims.get(i);
		for (AnimMap.Anim x : m.anims) if (x.made()) return x;
		return m.anims.isEmpty() ? null : m.anims.get(0);
	}

	public static void pickAnim(AnimMap m, AnimMap.Anim a) {
		PICKED_ANIM.put(m.id, a.id());
	}

	public static int step(AnimMap.Anim a) {
		int i = PICKED_STEP.getOrDefault(a.id(), -1);
		if (i >= 0 && i < a.chain().size()) return i;
		for (int k = 0; k < a.chain().size(); k++) if (a.chain().get(k).role().equals("loop")) return k;
		return 0;
	}

	public static void pickStep(AnimMap.Anim a, int i) {
		PICKED_STEP.put(a.id(), i);
	}

	public static int variant(AnimMap.Step s) {
		if (s.variants().isEmpty()) return -1;
		return Math.floorMod(PICKED_VARIANT.getOrDefault(s.id(), 0), s.variants().size());
	}

	public static AnimMap.Variant variantOf(AnimMap.Step s) {
		int v = variant(s);
		return v < 0 ? null : s.variants().get(v);
	}

	public static void cycleVariant(AnimMap.Step s, int dir) {
		if (s.variants().isEmpty()) return;
		PICKED_VARIANT.put(s.id(), Math.floorMod(variant(s) + dir, s.variants().size()));
	}

	/** The wheel over the tab: cycles the picked step's variations, else moves along the chain. */
	public static void wheel(AnimMap m, int dir) {
		AnimMap.Anim a = anim(m);
		if (a == null || !a.made()) return;
		AnimMap.Step s = a.chain().get(step(a));
		if (!s.variants().isEmpty()) cycleVariant(s, dir);
		else pickStep(a, Math.floorMod(step(a) + dir, a.chain().size()));
	}

	// ---- the queue

	public static void enqueue(AnimMap m, AnimMap.Anim a, AnimMap.Step s) {
		queueMap = m;
		if (!QUEUE.add(AnimQueue.item(a, s, variantOf(s)))) PanelDraft.DRAFT.say("The queue is full (" + AnimQueue.MAX + ").", 0xFFFF6A6A);
	}

	public static void enqueueChain(AnimMap m, AnimMap.Anim a) {
		queueMap = m;
		QUEUE.addChain(a, AnimMapClient::variantOf);
	}

	public static void playOrStop() {
		if (QUEUE.running()) QUEUE.stop();
		else if (!QUEUE.play()) PanelDraft.DRAFT.say("Click + on a step to queue it first.", 0xFF8E97B5);
	}

	/** True while the world really ticks (F7 freeze or the pause menu hold the queue on its tick). */
	static boolean worldRuns(Minecraft mc) {
		if (mc.level == null || mc.isPaused()) return false;
		var t = mc.level.tickRateManager();
		return t.runsNormally() || t.isSteppingForward();
	}

	private static void tick(Minecraft mc) {
		if (!QUEUE.running() && QUEUE.clock() == null) return;
		if (mc.player == null) {
			QUEUE.stop();
			return;
		}
		boolean runs = worldRuns(mc);
		int started = QUEUE.tick(runs);
		AnimQueue.Item it = QUEUE.playing() >= 0 ? QUEUE.items().get(QUEUE.playing()) : null;
		// A loop step keeps its effect going once a second while it plays.
		if (it != null && runs && (started >= 0 || QUEUE.tickInItem() % 20 == 0)) playInWorld(mc, it.anim(), it.step());
		String label = QUEUE.label();
		if (!label.isEmpty()) mc.player.sendOverlayMessage(Component.literal("Anim " + label));
		if (QUEUE.clock() != null && QUEUE.clock().done()) QUEUE.stop();
	}

	/** A step picked in the map plays once on him now. */
	public static void preview(Minecraft mc, AnimMap.Anim a, AnimMap.Step s) {
		AnimMap.Variant v = variantOf(s);
		boolean shown = playInWorld(mc, a.id(), s.id());
		if (mc.player != null) mc.player.sendOverlayMessage(Component.literal(a.label() + ": " + (v == null ? s.label() : v.label())
				+ (shown ? "" : "  (no in-game move for this step yet)")));
	}

	/**
	 * The step on the real thing in the world. Today the ring's moves reuse the Ring Lab's previews (charge light, the
	 * use line for a construct); the webshooter and mob states have no client trigger in this jar, so they only name
	 * themselves on the action bar. Returns whether something played.
	 */
	static boolean playInWorld(Minecraft mc, String anim, String step) {
		String fx = inWorld(anim, step);
		if (fx.isEmpty()) return false;
		LabFx.preview(fx);
		return true;
	}

	/** Which Ring Lab preview stands for a step ("" when none does). Plain words so a test can read it. */
	static String inWorld(String anim, String step) {
		if (anim.equals("charge") || step.startsWith("charge")) return "charge";
		if (anim.equals("construct") || anim.equals("use") || step.startsWith("construct")) return "use";
		return "";
	}

	static AnimMap queueMap() {
		return queueMap;
	}
}
