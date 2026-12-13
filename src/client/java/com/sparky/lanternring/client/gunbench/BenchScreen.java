package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.client.wound.GunSounds;
import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.client.wound.HitboxLayout.Box;
import com.sparky.lanternring.client.wound.HitboxScreen;
import com.sparky.lanternring.gunbench.BenchNet;
import com.sparky.lanternring.gunbench.GunBench;
import com.sparky.lanternring.gunbench.GunBenchBlockEntity;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunNum;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * 🔧 GUNBENCH: the bench's screen. The gun large, to turn and to fire; its parts by slot, every number of it, and the presets J
 * has named. A change is here at once and goes to the server, which has the last word. {@code held}: the gun in hand, anywhere;
 * else the one that lies on the bench at {@code pos}.
 */
public class BenchScreen extends Screen {
	private static final int GREEN = 0xFF55FF77, RED = 0xFFFF6A5A, GREY = 0xFF9A9A9A, WHITE = 0xFFF2F2F2, DIM = 0xFF6C6C6C, AMBER = 0xFFFFC04A, EDGE = 0xFF4A4A4A;
	private static final Identifier TARGET = LanternRing.id("textures/block/shooting_target.png");
	/** Less of these is better; of these more. The rest is a matter of taste. */
	private static final Set<GunNum> LESS = EnumSet.of(GunNum.KICK, GunNum.PUSH, GunNum.SETTLE, GunNum.BOUNCE, GunNum.SIDE, GunNum.VIEW, GunNum.CLIMB, GunNum.SPREAD_HIP, GunNum.SPREAD_AIM,
			GunNum.SPREAD_GROW, GunNum.AIM_TIME, GunNum.SWAY, GunNum.RELOAD, GunNum.RELOAD_EMPTY, GunNum.DROP, GunNum.LOUD, GunNum.HEARD, GunNum.FLASH, GunNum.SMOKE);
	private static final Set<GunNum> MORE = EnumSet.of(GunNum.ZOOM, GunNum.RPM, GunNum.BURST, GunNum.MAGAZINE, GunNum.RESERVE, GunNum.DAMAGE, GunNum.DAMAGE_FAR, GunNum.FALL_FROM, GunNum.FALL_TO,
			GunNum.HEADSHOT, GunNum.SPEED, GunNum.PUNCH, GunNum.PIERCE, GunNum.LIGHT_REACH, GunNum.LIGHT_WIDE, GunNum.LASER_REACH);
	/** The target on the screen stands this many blocks away. */
	private static final double FAR = 10;

	// Where the screen was left, for the next time it opens.
	private static BenchLayout.Tab tab = BenchLayout.Tab.PARTS;
	private static GunNum.Group group = GunNum.Group.KICK;
	private static String picked = "sight";
	private static boolean aims;

	private record Hole(float x, float y, long at) {
	}

	private final BlockPos pos;
	private final boolean held;
	private final Map<String, AbstractWidget> widgets = new LinkedHashMap<>();
	private final GunView view = new GunView();
	private final KickSprings springs = new KickSprings();
	private final BenchMoves moves = new BenchMoves();
	private final List<Hole> holes = new ArrayList<>();
	private Map<String, Box> at = Map.of();
	private EditBox name;
	private ItemStack stack = ItemStack.EMPTY;
	private String typed = "", sure = "";
	private int sinceAct = 99, scroll;
	/** A number while its slider is dragged. */
	private GunNum dragged;
	private double draggedTo;
	private boolean turning, turned, trigger;
	private double downX, downY;
	private int burst, shots;
	private long lastFrame, shotAt, nextAt = System.nanoTime();
	private double heat;
	private float aim;

	public BenchScreen(BlockPos pos, boolean held) {
		super(Component.translatable("screen.lanternring.gun_bench"));
		this.pos = pos;
		this.held = held;
	}

	private static Component say(String key, Object... with) {
		return Component.translatable("bench.lanternring." + key, with);
	}

	/* ---------------- the gun ---------------- */

	private GunBenchBlockEntity bench() {
		return !held && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof GunBenchBlockEntity b ? b : null;
	}

	/** The gun as the server has it. */
	private ItemStack real() {
		if (held) return minecraft.player.getMainHandItem();
		GunBenchBlockEntity b = bench();
		return b == null ? ItemStack.EMPTY : b.gun();
	}

	private GunSpec base() {
		return Guns.of(stack);
	}

	private GunBuild build() {
		return GunBuild.of(stack);
	}

	/** Its numbers without its parts, the one under the mouse as far as it is dragged. */
	private GunSpec bare() {
		GunSpec s = GunTuner.bare(base(), build(), HitClient.settings);
		if (dragged != null) dragged.set(s, draggedTo);
		return s;
	}

	/** Its numbers as they count now. */
	private GunSpec spec() {
		return dragged == null ? GunTuner.of(stack, HitClient.settings) : GunTuner.parts(bare(), build());
	}

	private void act(String what, String value) {
		GunBuild was = build();
		GunBench.Did did = GunBench.apply(stack, HitClient.settings, HitClient.mayEdit, what, value);
		if (did == GunBench.Did.NOTHING) return;
		moves.change(base(), was, build());
		sinceAct = 0;
		send(what, value);
	}

	private void send(String what, String value) {
		if (ClientPlayNetworking.canSend(BenchNet.Act.TYPE)) ClientPlayNetworking.send(new BenchNet.Act(pos, held, what, value));
	}

	/** The next or the last thing that goes in this slot. */
	private void step(String slot, int by) {
		picked = slot;
		List<String> all = GunParts.options(base().id, slot);
		int i = Math.max(0, all.indexOf(build().parts().getOrDefault(slot, "")));
		act("part:" + slot, all.get(Math.floorMod(i + by, all.size())));
	}

	private int waited;

	@Override
	public void tick() {
		ItemStack real = real();
		if (Guns.of(real) == null) {
			// The gun may come a moment after the word to open.
			if (base() != null || ++waited > 20) onClose();
			return;
		}
		sinceAct++;
		if (base() == null || !Guns.of(real).id.equals(base().id)) {
			stack = real.copy();
			view.jump();
			springs.clear();
			holes.clear();
			heat = 0;
			shotAt = 0;
			rebuildWidgets();
		} else if (sinceAct > 12 && !ItemStack.isSameItemSameComponents(real, stack)) {
			GunBuild was = build();
			stack = real.copy();
			moves.change(base(), was, build());
		}
		moves.tick();
		heat = GunTuner.cool(spec(), heat);
		holes.removeIf(h -> System.nanoTime() - h.at > 12_000_000_000L);
	}

	/* ---------------- building it ---------------- */

	@Override
	protected void init() {
		widgets.clear();
		dragged = null;
		name = null;
		if (base() == null) stack = real().copy();
		if (base() == null) return;
		at = BenchLayout.of(width, height, tab, group);
		for (BenchLayout.Tab t : BenchLayout.Tab.values()) button("tab." + t.key(), () -> say("tab." + t.key()), () -> tab == t, () -> true, () -> show(t, group));
		switch (tab) {
			case PARTS -> partsPage();
			case NUMBERS -> numbersPage();
			case PRESETS -> presetsPage();
		}
		button("fire", () -> say("fire"), () -> trigger || burst > 0, () -> true, this::pull);
		button("aim", () -> say(aims ? "aim.sights" : "aim.hip"), () -> aims, () -> true, () -> aims = !aims);
		button("take", () -> say("take"), () -> false, () -> !held, () -> {
			send("take", "");
			onClose();
		});
		button("shoot", () -> say("shoot"), () -> false, () -> !held, () -> {
			send("shoot", "");
			onClose();
		});
		button("lane", () -> say(bench() != null && bench().hasLane() ? "lane.away" : "lane.build"), () -> bench() != null && bench().hasLane(), () -> !held, () -> send("lane", ""));
		button("dark", () -> say(!lamps() ? "light.none" : build().dark() ? "light.off" : "light.on"), () -> lamps() && !build().dark(), this::lamps,
				() -> act("dark", Boolean.toString(!build().dark())));
		button("done", () -> Component.translatable("gui.done"), () -> false, () -> true, this::onClose);
	}

	private boolean lamps() {
		return GunParts.byId(build().parts().getOrDefault("light", "")) != null || GunParts.byId(build().parts().getOrDefault("laser", "")) != null;
	}

	private void show(BenchLayout.Tab t, GunNum.Group g) {
		tab = t;
		group = g;
		rebuildWidgets();
	}

	private void partsPage() {
		for (String slot : GunParts.SLOTS) {
			BooleanSupplier more = () -> GunParts.options(base().id, slot).size() > 1;
			button("prev." + slot, () -> Component.literal("◀"), () -> false, more, () -> step(slot, -1));
			button("part." + slot, () -> partName(base(), build(), slot), () -> picked.equals(slot), () -> true, () -> picked = slot);
			button("next." + slot, () -> Component.literal("▶"), () -> false, more, () -> step(slot, 1));
		}
	}

	private void numbersPage() {
		for (GunNum.Group g : GunNum.Group.values()) button("group." + g.key(), () -> say("group." + g.key()), () -> group == g, () -> true, () -> show(tab, g));
		BooleanSupplier may = () -> HitClient.mayEdit;
		button("every", () -> say("every", HitboxScreen.gunName(base())), () -> !build().alone(), may, () -> act("alone", "false"));
		button("alone", () -> say("alone"), () -> build().alone(), may, () -> act("alone", "true"));
		button("reset", () -> say(sure.equals("reset") ? "sure" : "reset"), () -> sure.equals("reset"), may, () -> {
			if (sure.equals("reset")) {
				sure = "";
				act("reset", "");
			} else sure = "reset";
		});
		for (GunNum n : group.nums()) {
			if (n == GunNum.MODE) {
				button("num.mode", () -> say("mode", Component.translatable("hitbox.lanternring.mode." + HitSettings.MODES[bare().mode])), () -> false, may, () -> {
					GunSpec s = bare();
					int m = s.mode;
					do m = (m + 1) % 3; while (!HitSettings.allows(s, m));
					act("num:mode", Integer.toString(m));
				});
				continue;
			}
			HitboxScreen.Slide s = new HitboxScreen.Slide(at.get("num." + n.key), () -> n.place(n.get(bare())), v -> n.at(v), v -> line(n, v), may, v -> {
				dragged = null;
				act("num:" + n.key, Double.toString(v));
			});
			s.drag = v -> {
				dragged = n;
				draggedTo = v;
			};
			widgets.put("num." + n.key, s);
			addRenderableWidget(s);
		}
	}

	private List<String> saved() {
		return new ArrayList<>(HitClient.settings.presets(base().id).keySet());
	}

	private void presetsPage() {
		Box b = at.get("name");
		name = new EditBox(font, b.x(), b.y(), b.w(), b.h(), say("name"));
		name.setMaxLength(HitSettings.NAME);
		name.setHint(say("name").copy().withColor(DIM));
		name.setValue(typed);
		name.setResponder(s -> typed = s);
		widgets.put("name", name);
		addRenderableWidget(name);
		button("save", () -> say(saved().contains(typed.strip()) ? "save.over" : "save"), () -> false,
				() -> HitClient.mayEdit && !typed.isBlank() && (saved().size() < HitSettings.PRESETS || saved().contains(typed.strip())), this::save);
		for (int i = 0; at.containsKey("load." + i); i++) {
			int row = i;
			Supplier<String> who = () -> row + scroll < saved().size() ? saved().get(row + scroll) : "";
			button("load." + i, () -> say("load", who.get()), () -> !who.get().isEmpty() && who.get().equals(build().name()), () -> !who.get().isEmpty(), () -> act("load", who.get()));
			button("delete." + i, () -> Component.literal(sure.equals("delete" + who.get()) ? "?" : "✕"), () -> sure.equals("delete" + who.get()), () -> HitClient.mayEdit && !who.get().isEmpty(), () -> {
				if (sure.equals("delete" + who.get())) {
					sure = "";
					act("delete", who.get());
				} else sure = "delete" + who.get();
			});
		}
		rowsSeen();
	}

	private void rowsSeen() {
		scroll = Math.clamp(scroll, 0, Math.max(0, saved().size() - rows()));
		for (int i = 0; i < rows(); i++) widgets.get("load." + i).visible = widgets.get("delete." + i).visible = i + scroll < saved().size();
	}

	private int rows() {
		int rows = 0;
		while (at.containsKey("load." + rows)) rows++;
		return rows;
	}

	private void save() {
		if (typed.isBlank()) return;
		act("save", typed.strip());
		setFocused(null);
	}

	private void button(String id, Supplier<Component> words, BooleanSupplier on, BooleanSupplier can, Runnable press) {
		HitboxScreen.Flat f = new HitboxScreen.Flat(at.get(id), words, on, can, () -> {
			if (!id.equals("reset") && !id.startsWith("delete")) sure = "";
			press.run();
		});
		widgets.put(id, f);
		addRenderableWidget(f);
	}

	/* ---------------- words ---------------- */

	/** What sits in a slot, in words. */
	private static Component partName(GunSpec s, GunBuild b, String slot) {
		String id = b.parts().getOrDefault(slot, "");
		if (id.isEmpty()) return say((GunParts.own(s.id, slot) != null ? "own." : "came.") + slot);
		return id.equals(GunBuild.OFF) ? say("off." + slot) : say("part." + id);
	}

	private static String number(double v) {
		String s = String.format(java.util.Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
		return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
	}

	/** A number as you would say it, with its unit. */
	private static Component unit(GunNum n, double v) {
		return say("unit." + n.key, value(n, v));
	}

	private static String value(GunNum n, double v) {
		boolean hundred = n == GunNum.PUSH || n == GunNum.BOUNCE || n == GunNum.LOUD;
		return number(hundred ? v * 100 : v);
	}

	private Component line(GunNum n, double v) {
		GunSpec s = GunTuner.bare(base(), build(), HitClient.settings);
		n.set(s, v);
		double with = n.get(GunTuner.parts(s, build()));
		Component is = unit(n, v);
		return Math.abs(with - n.get(s)) < 1e-6 ? say("number", say("num." + n.key), is) : say("number.parts", say("num." + n.key), is, unit(n, with));
	}

	/** What a slot's part does, one line each with its colour. */
	private Map<Component, Integer> does(String slot) {
		Map<Component, Integer> out = new LinkedHashMap<>();
		if (GunParts.asCame(build(), slot)) return out;
		GunSpec now = spec(), was = GunTuner.parts(bare(), build().with(slot, null));
		GunParts.Part p = GunParts.byId(build().parts().get(slot));
		if (slot.equals("light") && p != null) out.put(say("effect.light", number(now.light_reach), number(now.light_wide)), GREEN);
		if (slot.equals("laser") && p != null) out.put(say("effect.laser", number(now.laser_reach)), GREEN);
		for (GunNum n : GunNum.values()) {
			double a = n.get(was), b = n.get(now);
			if (Math.abs(a - b) < 1e-6 || n == GunNum.LASER_REACH || n == GunNum.LIGHT_REACH || n == GunNum.LIGHT_WIDE) continue;
			out.put(say("effect", say("num." + n.key), value(n, a), unit(n, b)), LESS.contains(n) ? b < a ? GREEN : RED : MORE.contains(n) ? b > a ? GREEN : RED : WHITE);
		}
		if (!was.sound.equals(now.sound)) out.put(say(now.sound.startsWith("silenced") ? "effect.quiet" : "effect.sound"), WHITE);
		return out;
	}

	/* ---------------- firing it ---------------- */

	private void pull() {
		GunSpec s = spec();
		trigger = true;
		if (System.nanoTime() >= nextAt) burst = s.mode == HitSettings.BURST ? s.burst : 1;
	}

	private void fire(long now, float dt) {
		GunSpec s = spec();
		if (s.mode == HitSettings.AUTO && trigger && burst == 0) burst = 1;
		for (int i = 0; i < 3 && burst > 0 && now >= nextAt; i++) {
			if (s.mode != HitSettings.AUTO || !trigger) burst--;
			long gap = (long) (60e9 / Math.max(1, s.rpm_max));
			nextAt = now - nextAt < gap ? nextAt + gap : now + gap;
			shot(s, now);
		}
		if (!trigger && s.mode == HitSettings.AUTO) burst = 0;
		aim = Mth.clamp(aim + (aims ? 1 : -1) * dt / (float) Math.max(0.05, s.aim_s), 0, 1);
		springs.step(dt);
	}

	private double spread(GunSpec s) {
		return Mth.lerp(aim * aim * (3 - 2 * aim), s.spread_hip, s.spread_aim) + heat * s.spread_grow * Mth.lerp(aim, 1, 0.6);
	}

	private void shot(GunSpec s, long now) {
		var r = minecraft.level.getRandom();
		// As Ballistics strays a round.
		double off = Math.tan(Math.toRadians(spread(s))) * FAR * Math.sqrt(r.nextDouble()), a = r.nextDouble() * Math.PI * 2;
		holes.add(new Hole((float) (Math.cos(a) * off), (float) (Math.sin(a) * off), now));
		if (holes.size() > 30) holes.remove(0);
		springs.shot(s, 1, 1);
		heat = Math.min(GunTuner.HOT, heat + 1);
		shotAt = now;
		shots++;
		GunSounds.bench(s);
	}

	/* ---------------- the mouse and keys ---------------- */

	private String dot(double x, double y) {
		String best = null;
		double near = 7;
		for (String slot : GunParts.SLOTS) {
			double[] p = spot(slot);
			double d = Math.hypot(p[0] - x, p[1] - y);
			if (d < near) {
				near = d;
				best = slot;
			}
		}
		return best;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (super.mouseClicked(event, twice)) return true;
		Box b = at.get("gun");
		if (b == null || !b.has(event.x(), event.y())) return false;
		turning = true;
		turned = false;
		downX = event.x();
		downY = event.y();
		setFocused(null);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!turning) return super.mouseDragged(event, dx, dy);
		if (!turned && Math.hypot(event.x() - downX, event.y() - downY) < 3) return true;
		turned = true;
		view.yaw += (float) dx * 0.9f;
		view.pitch = Mth.clamp(view.pitch + (float) dy * 0.7f, -85, 85);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		trigger = false;
		if (!turning) return super.mouseReleased(event);
		turning = false;
		String slot = turned ? null : dot(event.x(), event.y());
		if (slot != null) {
			picked = slot;
			AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
			if (tab != BenchLayout.Tab.PARTS) show(BenchLayout.Tab.PARTS, group);
		}
		turned = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (at.isEmpty()) return false;
		if (at.get("gun").has(x, y)) {
			view.toward = Mth.clamp(view.toward * (float) Math.pow(1.2, sy), 1, 5);
			return true;
		}
		if (tab == BenchLayout.Tab.PRESETS && x >= at.get("name").x()) {
			scroll -= (int) Math.signum(sy);
			rowsSeen();
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (name != null && name.isFocused()) {
			if (event.key() == InputConstants.KEY_RETURN) {
				save();
				return true;
			}
			return super.keyPressed(event);
		}
		if (event.key() == InputConstants.KEY_SPACE) {
			if (!trigger) pull();
			return true;
		}
		// The keys that open it and switch its lamp do the same from here.
		if (BenchClient.open.matches(event) && event.key() != InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (BenchClient.dark.matches(event)) {
			if (lamps()) act("dark", Boolean.toString(!build().dark()));
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (event.key() == InputConstants.KEY_SPACE) trigger = false;
		return super.keyReleased(event);
	}

	/* ---------------- drawing ---------------- */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(0, 0, width, height, 0xE80B0D10);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		if (at.isEmpty() || base() == null) return;
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		fire(now, dt);
		GunSpec s = spec();
		Box n = at.get("gun_name");
		Component title = HitboxScreen.gunName(s);
		if (!build().name().isEmpty()) title = say("title.preset", title, build().name());
		HitboxScreen.fit(g, font, title, n.x() + 2, n.y(), n.w() - 4, n.h(), WHITE, true);

		String over = gun(g, s, mouseX, mouseY, dt);
		target(g, s, now);
		curve(g, s, now);
		if (tab == BenchLayout.Tab.PARTS) partWords(g, s);
		if (tab == BenchLayout.Tab.PRESETS) {
			rowsSeen();
			Box a = at.get("name");
			Box save = at.get("save");
			if (saved().isEmpty()) HitboxScreen.wrapped(g, font, say("presets.none"), new Box(a.x(), a.bottom() + 6, save.right() - a.x(), 40), GREY);
		}

		Box w = at.get("words");
		Component line = say(held && tab == BenchLayout.Tab.PARTS ? "words.held" : "words." + tab.key());
		int colour = GREY;
		if (!HitClient.mayEdit && tab != BenchLayout.Tab.PARTS) {
			line = say("words.locked");
			colour = AMBER;
		}
		if (!sure.isEmpty()) {
			line = sure.equals("reset") ? say(build().alone() ? "words.sure.one" : "words.sure.every", HitboxScreen.gunName(s)) : say("words.sure.delete", sure.substring(6));
			colour = AMBER;
		}
		if (over != null) {
			line = say("words.slot", say("slot." + over), partName(s, build(), over));
			colour = WHITE;
		}
		HitboxScreen.fit(g, font, line, w.x(), w.y(), w.w(), w.h(), colour, false);
		super.extractRenderState(g, mouseX, mouseY, partial);
	}

	/** The gun and its dots; returns the slot under the mouse. */
	private String gun(GuiGraphicsExtractor g, GunSpec s, int mouseX, int mouseY, float dt) {
		Box b = at.get("gun");
		g.fillGradient(b.x(), b.y(), b.right(), b.bottom(), 0xFF39424A, 0xFF171B1F);
		// Faint squares behind it: what turns and how big it is can be seen against them.
		for (int x = b.x() + b.w() / 2 % 16; x < b.right(); x += 16) g.fill(x, b.y(), x + 1, b.bottom(), 0x0CFFFFFF);
		for (int y = b.y() + b.h() / 2 % 16; y < b.bottom(); y += 16) g.fill(b.x(), y, b.right(), y + 1, 0x0CFFFFFF);
		view.place(b, s, build(), GunDraw.place(s, build(), picked), springs, dt);
		float len = GunModels.of(s).model().seconds("g_fire"), t = shotAt == 0 ? 99 : (System.nanoTime() - shotAt) / 1e9f;
		view.draw(g, s, build(), t < len ? Rig.Play.of("g_fire", t, false) : Rig.Play.of("g_idle", 0, true), moves);
		g.outline(b.x(), b.y(), b.w(), b.h(), EDGE);
		String over = turning && turned || !b.has(mouseX, mouseY) ? null : dot(mouseX + 0.5, mouseY + 0.5);
		for (String slot : GunParts.SLOTS) {
			double[] p = spot(slot);
			boolean now = slot.equals(over) || tab == BenchLayout.Tab.PARTS && picked.equals(slot);
			int x = (int) Math.floor(p[0]), y = (int) Math.floor(p[1]), r = now ? 4 : 3;
			if (x - r < b.x() || y - r < b.y() || x + r >= b.right() || y + r >= b.bottom()) continue;
			if (now) g.fill(x - r, y - r, x + r + 1, y + r + 1, 0xFFFFFFFF);
			r = 3;
			g.fill(x - r, y - r, x + r + 1, y + r + 1, 0xFF0B0D10);
			g.fill(x - 1, y - 1, x + 2, y + 2, GunParts.byId(build().parts().getOrDefault(slot, "")) != null ? GREEN : GunParts.in(s, build(), slot) != null ? 0xFF2F8A48 : 0xFFA0A6AA);
		}
		return over;
	}

	/** A target ten blocks off: how wide it shoots, and where the last rounds went. */
	private void target(GuiGraphicsExtractor g, GunSpec s, long now) {
		Box b = at.get("target");
		HitboxScreen.panel(g, b.x(), b.y(), b.w(), b.h(), 0xD0141414, EDGE);
		int in = b.w() - 14, x = b.x() + 7, y = b.y() + 2;
		g.blit(RenderPipelines.GUI_TEXTURED, TARGET, x, y, 0, 0, in, in, 32, 32, 32, 32);
		double mx = x + in / 2.0, my = y + in / 2.0, ring = Math.tan(Math.toRadians(spread(s))) * FAR * in;
		int dots = Math.clamp((int) (ring * 3), 4, 90);
		if (ring > 1.5) for (int i = 0; i < dots; i++) {
			int px = (int) Math.floor(mx + Math.cos(i * Math.PI * 2 / dots) * ring), py = (int) Math.floor(my + Math.sin(i * Math.PI * 2 / dots) * ring);
			if (px > b.x() && py > b.y() && px < b.right() - 1 && py < y + in) g.fill(px, py, px + 1, py + 1, GREEN);
		}
		int missed = 0;
		for (Hole h : holes) {
			int px = (int) Math.floor(mx + h.x * in), py = (int) Math.floor(my + h.y * in);
			if (px <= x || py <= y || px >= x + in - 1 || py >= y + in - 1) {
				missed++;
				continue;
			}
			boolean fresh = now - h.at < 120_000_000L;
			g.fill(px - 1, py - 1, px + 2, py + 2, fresh ? 0xFFFFFFFF : 0xFF000000);
			if (!fresh) g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
		}
		HitboxScreen.fit(g, font, missed > 0 ? say("target.missed", missed) : say("target"), b.x() + 3, b.bottom() - 11, b.w() - 6, 9, missed > 0 ? AMBER : GREY, false);
	}

	/** How high the kick throws it and how long until it is still: the line of one shot, the bare gun's behind it, a dot that runs along. */
	private void curve(GuiGraphicsExtractor g, GunSpec s, long now) {
		Box b = at.get("curve");
		HitboxScreen.panel(g, b.x(), b.y(), b.w(), b.h(), 0xD0141414, EDGE);
		float wide = (float) Math.max(0.6, s.settle * 1.5);
		int x0 = b.x() + 4, x1 = b.right() - 4, top = b.y() + 4, bottom = b.bottom() - 13, level = top + (bottom - top) * 70 / 100;
		for (int x = x0; x < x1; x += 3) g.fill(x, level, x + 1, level + 1, EDGE);
		GunSpec bare = bare();
		if (Math.abs(bare.kick_deg - s.kick_deg) + Math.abs(bare.settle - s.settle) > 1e-6) trace(g, bare, x0, x1, level, level - top, bottom, wide, 0xFF565E64);
		trace(g, s, x0, x1, level, level - top, bottom, wide, GREEN);
		float t = (now - shotAt) / 1e9f;
		if (shotAt != 0 && t < wide) {
			int x = x0 + (int) (t / wide * (x1 - x0)), y = Math.clamp(height(s, t, level, level - top), top + 1, bottom - 2);
			g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
		}
		HitboxScreen.fit(g, font, say("curve", number(s.settle)), b.x() + 3, b.bottom() - 11, b.w() - 6, 9, GREY, false);
	}

	private static int height(GunSpec s, float t, int level, int room) {
		// The square root keeps a soft kick readable beside the hardest.
		return level - Math.round(KickSprings.curve(s, t) * (float) Math.sqrt(s.kick_deg / 12) * room);
	}

	private static void trace(GuiGraphicsExtractor g, GunSpec s, int x0, int x1, int level, int room, int bottom, float wide, int colour) {
		int was = level;
		for (int x = x0; x < x1; x++) {
			int y = Math.clamp(height(s, (x - x0) * wide / (x1 - x0), level, room), level - room, bottom);
			g.fill(x, Math.min(y, was), x + 1, Math.max(y, was) + 1, colour);
			was = y;
		}
	}

	private void partWords(GuiGraphicsExtractor g, GunSpec s) {
		for (String slot : GunParts.SLOTS) {
			Box b = at.get("slot." + slot);
			HitboxScreen.fit(g, font, say("slot." + slot), b.x() + 2, b.y(), b.w() - 3, b.h(), picked.equals(slot) ? GREEN : GunParts.asCame(build(), slot) ? GREY : WHITE, true);
		}
		Box b = at.get("does");
		HitboxScreen.panel(g, b.x(), b.y(), b.w(), b.h(), 0xD0141414, EDGE);
		HitboxScreen.fit(g, font, partName(s, build(), picked), b.x() + 5, b.y() + 3, b.w() - 10, 9, WHITE, true);
		Map<Component, Integer> does = does(picked);
		int y = b.y() + 14, room = b.bottom() - 2 - y;
		if (does.isEmpty()) {
			HitboxScreen.wrapped(g, font, say(GunParts.asCame(build(), picked) ? "does.came" : "does.nothing"), new Box(b.x() + 5, y, b.w() - 10, Math.min(room, 20)), GREY);
			return;
		}
		int cols = does.size() * 10 > room ? 2 : 1, rows = (does.size() + cols - 1) / cols, row = Math.min(11, room / rows), wide = (b.w() - 10 - (cols - 1) * 6) / cols, i = 0;
		for (var e : does.entrySet()) {
			HitboxScreen.fit(g, font, e.getKey(), b.x() + 5 + i / rows * (wide + 6), y + i % rows * row, wide, row, e.getValue(), true);
			i++;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/* ---------------- for the test ---------------- */

	public AbstractWidget widget(String id) {
		return widgets.get(id);
	}

	public Map<String, Box> boxes() {
		return at;
	}

	/** Where a slot's dot is on the screen now. */
	public double[] spot(String slot) {
		Vector3f p = view.onScreen(GunDraw.place(spec(), build(), slot));
		return new double[] {p.x, p.y};
	}

	public ItemStack gun() {
		return stack;
	}

	public int shots() {
		return shots;
	}

	/** Whether every part is home. */
	public boolean still() {
		return !moves.moving();
	}

	public void turn(float yaw, float pitch, float zoom) {
		view.yaw = yaw;
		view.pitch = pitch;
		view.toward = zoom;
	}
}
