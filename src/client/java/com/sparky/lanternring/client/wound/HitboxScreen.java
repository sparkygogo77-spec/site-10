package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Zombies;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * 🩸 BULLETWOUND: J's hitbox screen ({@code /lrhitbox} or its key). Bodies: the creature itself, every part of it coloured by
 * the hearts a shot there takes; click a part and set it, pick the piece of the head that holds the brain. Guns: how fast and
 * which way each one fires. Every change goes to the server as it is made and holds for everyone on it.
 */
public class HitboxScreen extends Screen {
	private static final int GREEN = 0xFF55FF77, GREY = 0xFF9A9A9A, WHITE = 0xFFF2F2F2, DIM = 0xFF6C6C6C;
	private static final int BRAIN = 0xE545FF;
	/** What a heart count looks like, from nothing to the most. */
	private static final float[] AT = {0, 1, 3, 5, 8, 20};
	private static final int[] RAMP = {0x6C8799, 0x3FB04E, 0xB9D136, 0xFFC02E, 0xF2592A, 0x9A0F14};
	private static final float MOST = 20;

	// Where the screen was left, for the next time it opens.
	private static boolean guns, whole, physics, holes;
	private static HitProfile.Kind kind = HitProfile.Kind.ZOMBIE;
	private static EntityType<?> one;
	private static BodyPart part = BodyPart.HEAD_LEFT;
	/** Every living creature there is, by kind and name; worked out once. */
	private static Map<HitProfile.Kind, List<EntityType<?>>> creatures;

	private final Map<String, AbstractWidget> widgets = new LinkedHashMap<>();
	private Map<String, HitboxLayout.Box> at = Map.of();
	private HitboxBody body;
	private BodyPart under;
	private boolean holding, turned, sure;
	private double downX, downY;
	private int gunScroll;

	public HitboxScreen() {
		super(Component.translatable("screen.lanternring.hitboxes"));
	}

	private static Component say(String key, Object... with) {
		return Component.translatable("hitbox.lanternring." + key, with);
	}

	/* ---------------- who is on the table ---------------- */

	private static Map<HitProfile.Kind, List<EntityType<?>>> creatures(Minecraft mc) {
		if (creatures != null) return creatures;
		Map<HitProfile.Kind, List<EntityType<?>>> all = new EnumMap<>(HitProfile.Kind.class);
		for (HitProfile.Kind k : HitProfile.Kind.values()) all.put(k, new ArrayList<>());
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			if (t == EntityTypes.ARMOR_STAND || t == EntityTypes.PLAYER) continue;
			try {
				Entity e = t.create(mc.level, EntitySpawnReason.LOAD);
				if (e instanceof LivingEntity l) all.get(HitSettings.kind(l)).add(t);
			} catch (RuntimeException e) {
				LanternRing.LOGGER.warn("hitbox screen leaves out {}: {}", t, e.toString());
			}
		}
		for (List<EntityType<?>> l : all.values()) l.sort(Comparator.comparing(t -> t.getDescription().getString()));
		return creatures = all;
	}

	/** Who stands for a whole kind. */
	private static EntityType<?> stand(HitProfile.Kind k) {
		return switch (k) {
			case ZOMBIE -> Zombies.ROTWALKER;
			case PLAYER -> EntityTypes.PLAYER;
			case VILLAGER -> EntityTypes.VILLAGER;
			case PEOPLE -> EntityTypes.PILLAGER;
			case ANIMAL -> EntityTypes.COW;
			case OTHER -> EntityTypes.IRON_GOLEM;
		};
	}

	private void bring() {
		EntityType<?> t = one != null ? one : stand(kind);
		if (body != null && body.creature.getType() == t) return;
		LivingEntity e = t == EntityTypes.PLAYER ? new RemotePlayer(minecraft.level, minecraft.player.getGameProfile())
				: (LivingEntity) t.create(minecraft.level, EntitySpawnReason.LOAD);
		// Its own number, so no wound of a body in the world is drawn on it.
		e.setId(-90210);
		e.setPos(minecraft.player.position());
		float yaw = body == null ? 24 : body.yaw, pitch = body == null ? -8 : body.pitch, zoom = body == null ? 0 : body.toward;
		body = new HitboxBody(e);
		body.yaw = yaw;
		body.pitch = pitch;
		body.zoom = body.toward = zoom;
		var has = BodyMap.parts(e).keySet();
		if (!has.contains(part) && !has.isEmpty()) part = has.contains(BodyPart.CHEST) ? BodyPart.CHEST : has.iterator().next();
	}

	private static String key() {
		return one != null ? HitSettings.key(one) : HitSettings.key(kind);
	}

	private static HitProfile profile() {
		HitProfile own = one == null ? null : HitClient.settings.saved(key());
		return own != null ? own : one != null ? HitClient.settings.start(key(), kind) : HitClient.settings.of(kind);
	}

	private interface Change {
		void on(HitProfile p);
	}

	private void change(Change c) {
		HitProfile p = profile().copy();
		c.on(p);
		HitClient.put(key(), p);
	}

	private void step(int by) {
		List<EntityType<?>> l = creatures(minecraft).get(kind);
		int i = Math.floorMod(l.indexOf(one) + 1 + by, l.size() + 1);
		one = i == 0 ? null : l.get(i - 1);
		bring();
	}

	static int colour(HitProfile p, BodyPart b) {
		return b == p.brain ? BRAIN : colour(p.hearts(b));
	}

	private static int colour(float hearts) {
		for (int i = 1; i < AT.length; i++) if (hearts <= AT[i]) {
			float k = (hearts - AT[i - 1]) / (AT[i] - AT[i - 1]);
			int a = RAMP[i - 1], b = RAMP[i], out = 0;
			for (int s = 16; s >= 0; s -= 8) out |= Math.round(Mth.lerp(k, a >> s & 255, b >> s & 255)) << s;
			return out;
		}
		return RAMP[RAMP.length - 1];
	}

	private Component name(BodyPart b) {
		if (body == null) return say("part." + b.key());
		// Front legs are not arms, a fish has fins, a squid has arms under it.
		String own = switch (Creatures.of(body.creature).plan()) {
			case QUAD, SPIDER, FLYER -> "part4.";
			case FISH -> "partsea.";
			default -> "part.";
		} + b.key();
		return say(Language.getInstance().has("hitbox.lanternring." + own) ? own : "part." + b.key());
	}

	private static Component hearts(double h) {
		return h == 0 ? say("hearts.none") : h == 1 ? say("hearts.one") : say("hearts", number(h));
	}

	private static String number(double h) {
		return h == Math.rint(h) ? Integer.toString((int) h) : String.format(java.util.Locale.ROOT, "%.1f", h);
	}

	/* ---------------- building it ---------------- */

	@Override
	protected void init() {
		widgets.clear();
		sure = false;
		List<GunSpec> all = gunList();
		if (holes) physics = false;
		if (physics || holes) guns = false;
		at = holes ? HitboxLayout.holes(width, height) : physics ? HitboxLayout.physics(width, height) : guns ? HitboxLayout.guns(width, height, all.size()) : HitboxLayout.bodies(width, height, whole);
		button("tab.bodies", () -> say("bodies"), () -> !guns && !physics && !holes, () -> true, () -> page(0));
		button("tab.guns", () -> say("guns"), () -> guns, () -> true, () -> page(1));
		button("tab.physics", () -> say("physics"), () -> physics, () -> true, () -> page(2));
		button("tab.holes", () -> say("holes"), () -> holes, () -> true, () -> page(3));
		if (holes) holesPage();
		else if (physics) physicsPage();
		else if (guns) gunPage(all);
		else bodyPage();
		button("reset_all", () -> say(sure ? "reset_all.sure" : holes ? "reset_all.holes" : physics ? "reset_all.physics" : guns ? "reset_all.guns" : "reset_all.bodies"), () -> sure, () -> HitClient.mayEdit, this::resetAll);
		button("count", () -> say(WoundHud.on() ? "count.on" : "count.off"), WoundHud::on, () -> true, () -> WoundHud.set(!WoundHud.on()));
		button("done", () -> Component.translatable("gui.done"), () -> false, () -> true, this::onClose);
	}

	private void bodyPage() {
		bring();
		for (HitProfile.Kind k : HitProfile.Kind.values()) button("kind." + k.ordinal(), () -> say("kind." + k.key()), () -> kind == k, () -> true, () -> {
			kind = k;
			one = null;
			bring();
		});
		button("prev", () -> Component.literal("◀"), () -> false, () -> !creatures(minecraft).get(kind).isEmpty(), () -> step(-1));
		button("next", () -> Component.literal("▶"), () -> false, () -> !creatures(minecraft).get(kind).isEmpty(), () -> step(1));
		button("zoom", () -> say(body.toward > 0.5f ? "zoom.body" : "zoom.head"), () -> false, () -> true, () -> body.toward = body.toward > 0.5f ? 0 : 1);

		BooleanSupplier may = () -> HitClient.mayEdit;
		button("side.part", () -> say("side.part"), () -> !whole, () -> true, () -> side(false));
		button("side.whole", () -> say("side.whole"), () -> whole, () -> true, () -> side(true));
		button("reset", () -> say("reset"), () -> false, () -> HitClient.mayEdit && ownNumbers(), () -> HitClient.resetBody(key()));
		if (whole) {
			wholePage(may);
			return;
		}
		button("brain", () -> say(profile().brain == part ? "brain.here" : "brain.put"), () -> profile().brain == part, may,
				() -> change(p -> p.brain = p.brain == part ? null : part));
		slider("hearts", () -> Math.min(MOST, profile().hearts(part)) / MOST, v -> Math.round(v * MOST * 2) / 2.0, HitboxScreen::hearts,
				() -> HitClient.mayEdit && profile().brain != part, v -> change(p -> p.hearts[part.ordinal()] = (float) v));
		for (int i = 0; i < HitProfile.EFFECTS.length; i++) {
			int fx = HitProfile.EFFECTS[i];
			button("add." + i, () -> say(((fx == HitProfile.ARM_DROP || fx == HitProfile.LIMP) && kind == HitProfile.Kind.PLAYER ? "add.sway." : "add.") + HitProfile.EFFECT_KEYS[Integer.numberOfTrailingZeros(fx)]), () -> profile().has(part, fx), may,
					() -> change(p -> p.effects[part.ordinal()] ^= fx)).tick = true;
		}
		button("mirror", () -> say("mirror"), () -> false, () -> HitClient.mayEdit && part.mirror() != part, () -> change(p -> {
			p.hearts[part.mirror().ordinal()] = p.hearts(part);
			p.effects[part.mirror().ordinal()] = p.effects[part.ordinal()];
		}));
	}

	private void side(boolean toWhole) {
		whole = toWhole;
		rebuildWidgets();
	}

	/** 🩹 WOUNDSALL: what holds for the whole creature. */
	private void wholePage(BooleanSupplier may) {
		slider("hide", () -> Math.sqrt(profile().hide / HitProfile.MAX_HIDE), v -> Math.round(v * v * HitProfile.MAX_HIDE * 10) / 10.0, HitboxScreen::hide, may, v -> change(p -> p.hide = (float) v));
		slider("flinch", () -> Math.sqrt(profile().flinch / 2), v -> v * v * 2 < 0.1 ? Math.round(v * v * 200) / 100.0 : Math.round(v * v * 20) / 10.0, v -> say(v == 0 ? "flinch.none" : "flinch", (int) Math.round(v * 100)), may, v -> change(p -> p.flinch = (float) v));
		for (int i = 0; i < HitProfile.MOODS.length; i++) {
			int m = HitProfile.MOODS[i];
			button("mood." + i, () -> say("mood." + HitProfile.MOOD_KEYS[Integer.numberOfTrailingZeros(m)]), () -> profile().mood(m), may, () -> change(p -> p.moods ^= m)).tick = true;
		}
		button("blood", () -> say(HitClient.settings.blood ? "blood.on" : "blood.off"), () -> HitClient.settings.blood, may, () -> HitClient.blood(!HitClient.settings.blood)).tick = true;
		button("bleeds", () -> say("bleeds"), () -> profile().bleeds, may, () -> change(p -> p.bleeds = !p.bleeds)).tick = true;
		button("apart", () -> say("apart"), () -> profile().comesApart, may, () -> change(p -> p.comesApart = !p.comesApart)).tick = true;
	}

	/** A hide in words: which guns still get through it. */
	private static Component hide(double v) {
		return say(v <= 0.05 ? "hide.none" : v < 1 ? "hide.thin" : v < 2.4 ? "hide.pistol" : v < 3.5 ? "hide.rifle" : "hide.sniper", String.format(java.util.Locale.ROOT, "%.1f", v));
	}

	private static boolean ownNumbers() {
		return HitClient.settings.saved(key()) != null;
	}

	private static List<GunSpec> gunList() {
		List<GunSpec> out = new ArrayList<>();
		Guns.all().forEach(out::add);
		return out;
	}

	private void gunPage(List<GunSpec> all) {
		int rows = HitboxLayout.gunRows(width, height, all.size());
		gunScroll = Math.clamp(gunScroll, 0, all.size() - rows);
		for (int i = 0; i < rows; i++) {
			GunSpec s = all.get(gunScroll + i);
			slider("rate." + i, () -> Math.sqrt(Mth.clamp((HitClient.settings.rate(s).rpm - 20) / 1180, 0, 1)), v -> {
				double r = 20 + 1180 * v * v;
				return r < 100 ? Math.round(r) : Math.round(r / 5) * 5;
			}, v -> say("rate", (int) v), () -> HitClient.mayEdit, v -> HitClient.put(s.id, new HitSettings.Rate(v, HitClient.settings.rate(s).mode)));
			button("mode." + i, () -> say("mode." + HitSettings.MODES[HitClient.settings.rate(s).mode]), () -> false,
					() -> HitClient.mayEdit && HitSettings.allows(s, HitSettings.BURST), () -> {
						HitSettings.Rate r = HitClient.settings.rate(s);
						int m = r.mode;
						do m = (m + 1) % 3; while (!HitSettings.allows(s, m));
						HitClient.put(s.id, new HitSettings.Rate(r.rpm, m));
					});
			button("gun_reset." + i, () -> say("gun_reset"), () -> false, () -> HitClient.mayEdit && changed(s), () -> HitClient.resetGun(s.id));
		}
	}

	private static boolean changed(GunSpec s) {
		HitSettings.Rate r = HitClient.settings.rate(s), f = HitSettings.freshRate(s);
		return r.rpm != f.rpm || r.mode != f.mode;
	}

	/** The gun's own name where the game has one, else what it is in plain words. */
	public static Component gunName(GunSpec s) {
		String item = Guns.item(s.id).getDescriptionId();
		return Language.getInstance().has(item) ? Component.translatable(item) : say("gun." + s.id);
	}

	private void page(int to) {
		guns = to == 1;
		physics = to == 2;
		holes = to == 3;
		rebuildWidgets();
	}

	/**
	 * 🧱 CHIPFALL: how rounds cut blocks, for everyone on the server: the bore, the crater for each material, the exit crater,
	 * the chip size, how many chunks a big cut throws and how long they lie; then whether loose bits fall.
	 */
	private void holesPage() {
		for (int i = 0; i < HitSettings.Holes.KEYS.length; i++) {
			int k = i;
			double lo = HitSettings.Holes.LEAST[k], hi = HitSettings.Holes.MOST[k];
			boolean secs = k == HitSettings.Holes.STAY;
			slider("hole." + k, () -> (HitClient.settings.holes.get(k) - lo) / (hi - lo),
					v -> secs ? Math.round(lo + v * (hi - lo)) : Math.round((lo + v * (hi - lo)) * 20) / 20.0,
					v -> say("hole." + HitSettings.Holes.KEYS[k], secs ? (int) Math.round(v) : (int) Math.round(v * 100)), () -> HitClient.mayEdit, v -> HitClient.holes(k, v));
		}
		button("hole.falls", () -> say(HitClient.settings.holes.falls ? "hole.falls.on" : "hole.falls.off"), () -> HitClient.settings.holes.falls,
				() -> HitClient.mayEdit, () -> HitClient.falls(!HitClient.settings.holes.falls)).tick = true;
	}

	/** 🤸 BODIES2: how every body takes a round, for everyone on the server: one slider each, 100 the way it starts. */
	private void physicsPage() {
		for (int i = 0; i < HitSettings.Physics.KEYS.length; i++) {
			int k = i;
			double lo = HitSettings.Physics.LEAST[k], hi = HitSettings.Physics.MOST[k];
			slider("phys." + k, () -> (HitClient.settings.physics.get(k) - lo) / (hi - lo), v -> Math.round((lo + v * (hi - lo)) * 20) / 20.0,
					v -> say("phys." + HitSettings.Physics.KEYS[k], (int) Math.round(v * 100)), () -> HitClient.mayEdit, v -> HitClient.physics(k, v));
		}
		button("phys.knockdowns", () -> say(HitClient.settings.physics.knockdowns ? "phys.knockdowns.on" : "phys.knockdowns.off"), () -> HitClient.settings.physics.knockdowns,
				() -> HitClient.mayEdit, () -> HitClient.knockdowns(!HitClient.settings.physics.knockdowns)).tick = true;
	}

	/** Everything on this page back to the start numbers; asks once more first, because it takes all of J's own with it. */
	private void resetAll() {
		if (!sure) {
			sure = true;
			return;
		}
		sure = false;
		if (holes) {
			HitClient.resetHoles();
			return;
		}
		if (physics) {
			HitClient.resetPhysics();
			return;
		}
		if (guns) {
			for (GunSpec s : gunList()) if (changed(s)) HitClient.resetGun(s.id);
			return;
		}
		for (HitProfile.Kind k : HitProfile.Kind.values()) if (HitClient.settings.saved(HitSettings.key(k)) != null) HitClient.resetBody(HitSettings.key(k));
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) if (HitClient.settings.saved(HitSettings.key(t)) != null) HitClient.resetBody(HitSettings.key(t));
	}

	/* ---------------- what is on it: flat buttons and sliders whose words always fit ---------------- */

	private Flat button(String id, Supplier<Component> words, BooleanSupplier on, BooleanSupplier can, Runnable press) {
		HitboxLayout.Box b = at.get(id);
		Flat f = new Flat(b, words, on, can, () -> {
			if (!id.equals("reset_all")) sure = false;
			press.run();
		});
		widgets.put(id, f);
		return addRenderableWidget(f);
	}

	private void slider(String id, DoubleSupplier now, java.util.function.DoubleUnaryOperator snap, DoubleFunction<Component> words, BooleanSupplier can,
			java.util.function.DoubleConsumer set) {
		Slide s = new Slide(at.get(id), now, snap, words, can, set);
		widgets.put(id, s);
		addRenderableWidget(s);
	}

	/** Text in the middle of a box, smaller when it would not fit. */
	public static void fit(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int w, int h, int colour, boolean left) {
		int tw = Math.max(1, font.width(text));
		float k = Math.min(1, Math.min(w / (float) tw, h / 8f));
		g.pose().pushMatrix();
		g.pose().translate(left ? x : x + (w - tw * k) / 2f, y + (h - 8 * k) / 2f);
		g.pose().scale(k, k);
		g.text(font, text, 0, 0, colour);
		g.pose().popMatrix();
	}

	/** Text over as many lines as it needs, small enough to stay in its box. */
	public static void wrapped(GuiGraphicsExtractor g, Font font, Component text, HitboxLayout.Box b, int colour) {
		float k = 1;
		List<FormattedCharSequence> lines = font.split(text, b.w());
		while (lines.size() * 9 * k > b.h() + 1 && k > 0.5f) {
			k -= 0.05f;
			lines = font.split(text, (int) (b.w() / k));
		}
		g.pose().pushMatrix();
		g.pose().translate(b.x(), b.y() + (b.h() - (lines.size() * 9 - 1) * k) / 2f);
		g.pose().scale(k, k);
		for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), 0, i * 9, colour);
		g.pose().popMatrix();
	}

	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int edge) {
		g.fill(x, y, x + w, y + h, fill);
		g.outline(x, y, w, h, edge);
	}

	public static final class Flat extends AbstractButton {
		private final Supplier<Component> words;
		private final BooleanSupplier on, can;
		private final Runnable press;
		/** Shows a box that is ticked when it is on. */
		boolean tick;

		public Flat(HitboxLayout.Box b, Supplier<Component> words, BooleanSupplier on, BooleanSupplier can, Runnable press) {
			super(b.x(), b.y(), b.w(), b.h(), words.get());
			this.words = words;
			this.on = on;
			this.can = can;
			this.press = press;
			active = can.getAsBoolean();
		}

		@Override
		public void onPress(InputWithModifiers input) {
			if (can.getAsBoolean()) press.run();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
			active = can.getAsBoolean();
			setMessage(words.get());
			boolean lit = on.getAsBoolean(), hot = active && isHoveredOrFocused();
			int edge = hot ? 0xFFFFFFFF : lit ? active ? GREEN : 0xFF3F7A4C : 0xFF4A4A4A;
			panel(g, getX(), getY(), width, height, lit ? active ? 0xE0204A2B : 0xC01A2E1F : hot ? 0xE0383838 : active ? 0xD0262626 : 0xB0181818, edge);
			int colour = !active ? lit ? 0xFF8FB39A : DIM : WHITE;
			Font font = Minecraft.getInstance().font;
			if (!tick) {
				fit(g, font, getMessage(), getX() + 3, getY(), width - 6, height, colour, false);
				return;
			}
			int s = Math.min(9, height - 4), x = getX() + 4, y = getY() + (height - s) / 2;
			panel(g, x, y, s, s, 0xFF101010, lit ? edge : 0xFF6A6A6A);
			if (lit) g.fill(x + 2, y + 2, x + s - 2, y + s - 2, active ? GREEN : 0xFF3F7A4C);
			fit(g, font, getMessage(), x + s + 4, getY(), width - s - 11, height, colour, true);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	public static final class Slide extends AbstractSliderButton {
		private final DoubleSupplier now;
		private final java.util.function.DoubleUnaryOperator snap;
		private final DoubleFunction<Component> words;
		private final BooleanSupplier can;
		private final java.util.function.DoubleConsumer set;
		private boolean held;
		/** Told the value while it is dragged, before it is set. */
		public java.util.function.DoubleConsumer drag;

		public Slide(HitboxLayout.Box b, DoubleSupplier now, java.util.function.DoubleUnaryOperator snap, DoubleFunction<Component> words, BooleanSupplier can,
				java.util.function.DoubleConsumer set) {
			super(b.x(), b.y(), b.w(), b.h(), Component.empty(), now.getAsDouble());
			this.now = now;
			this.snap = snap;
			this.words = words;
			this.can = can;
			this.set = set;
			active = can.getAsBoolean();
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(words.apply(snap.applyAsDouble(value)));
		}

		@Override
		protected void applyValue() {
			if (held && drag != null) drag.accept(snap.applyAsDouble(value));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean twice) {
			held = true;
			super.onClick(event, twice);
		}

		@Override
		public void onRelease(MouseButtonEvent event) {
			super.onRelease(event);
			if (held) set.accept(snap.applyAsDouble(value));
			held = false;
		}

		/** Left and right go one step at a time. */
		@Override
		public boolean keyPressed(KeyEvent event) {
			if (!active || !event.isLeft() && !event.isRight()) return false;
			double was = snap.applyAsDouble(value);
			for (int i = 0; i < 400 && snap.applyAsDouble(value) == was; i++) value = Mth.clamp(value + (event.isLeft() ? -0.0025 : 0.0025), 0, 1);
			updateMessage();
			if (snap.applyAsDouble(value) != was) set.accept(snap.applyAsDouble(value));
			return true;
		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
			active = can.getAsBoolean();
			if (!active) held = false;
			if (!held) {
				value = now.getAsDouble();
				updateMessage();
			}
			boolean hot = active && (held || isHoveredOrFocused());
			panel(g, getX(), getY(), width, height, 0xD0141414, hot ? 0xFFFFFFFF : 0xFF4A4A4A);
			int x = getX() + 4 + (int) Math.round((width - 8) * value);
			g.fill(getX() + 1, getY() + 1, Math.max(getX() + 1, x - 1), getY() + height - 1, active ? 0xFF2C5A38 : 0xFF222B25);
			// The handle is a notch above and below, so the number between stays readable.
			int grip = active ? hot ? 0xFFFFFFFF : GREEN : 0xFF222B25, notch = Math.max(2, (height - 9) / 2);
			g.fill(x - 1, getY() + 1, x, getY() + height - 1, active ? 0xFF4C9A60 : 0xFF222B25);
			g.fill(x - 2, getY() + 1, x + 1, getY() + notch, grip);
			g.fill(x - 2, getY() + height - notch, x + 1, getY() + height - 1, grip);
			fit(g, Minecraft.getInstance().font, getMessage(), getX() + 6, getY(), width - 12, height, active ? WHITE : DIM, false);
		}
	}

	/* ---------------- the mouse and keys ---------------- */

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (super.mouseClicked(event, twice)) return true;
		HitboxLayout.Box b = at.get("body");
		if (b == null || !b.has(event.x(), event.y())) return false;
		holding = true;
		turned = false;
		downX = event.x();
		downY = event.y();
		setFocused(null);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!holding) return super.mouseDragged(event, dx, dy);
		// A hand shakes a little on a click; only a real pull turns the body.
		if (!turned && Math.hypot(event.x() - downX, event.y() - downY) < 3) return true;
		turned = true;
		body.yaw += (float) dx * 0.9f;
		body.pitch = Mth.clamp(body.pitch - (float) dy * 0.7f, -80, 80);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (!holding) return super.mouseReleased(event);
		holding = false;
		if (!turned) {
			BodyPart p = body.at(event.x(), event.y());
			if (p != null) {
				part = p;
				AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
				if (whole) side(false);
			}
		}
		turned = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (physics || holes) return super.mouseScrolled(x, y, sx, sy);
		if (guns) {
			int was = gunScroll, most = gunList().size() - HitboxLayout.gunRows(width, height, gunList().size());
			gunScroll = Math.clamp(gunScroll - (int) Math.signum(sy), 0, most);
			if (was != gunScroll) rebuildWidgets();
			return true;
		}
		if (x < at.get("body").x() && !creatures(minecraft).get(kind).isEmpty()) {
			step(sy > 0 ? -1 : 1);
			return true;
		}
		if (!at.get("body").has(x, y)) return super.mouseScrolled(x, y, sx, sy);
		body.toward = Mth.clamp(body.toward + (float) sy * 0.2f, 0, 1.4f);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// The key that opened it closes it.
		if (HitClient.key.matches(event) && event.key() != InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	/* ---------------- drawing ---------------- */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// Nearly solid: the chat and the hotbar behind must not read through the words.
		g.fill(0, 0, width, height, 0xE80B0D10);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		HitboxLayout.Box words = at.get("words");
		Component line;
		int colour = GREY;
		if (physics) {
			// What the slider under the mouse does, in plain words.
			line = say("words.physics");
			for (int i = 0; i < HitSettings.Physics.KEYS.length; i++) if (widgets.get("phys." + i).isHovered()) {
				line = say("words.phys." + HitSettings.Physics.KEYS[i]);
				colour = WHITE;
			}
			if (widgets.get("phys.knockdowns").isHovered()) {
				line = say("words.phys.knockdowns");
				colour = WHITE;
			}
		} else if (holes) {
			line = say("words.holes");
			for (int i = 0; i < HitSettings.Holes.KEYS.length; i++) if (widgets.get("hole." + i).isHovered()) {
				line = say("words.hole." + HitSettings.Holes.KEYS[i]);
				colour = WHITE;
			}
			if (widgets.get("hole.falls").isHovered()) {
				line = say("words.hole.falls");
				colour = WHITE;
			}
		} else if (guns) {
			line = say("words.guns");
			List<GunSpec> all = gunList();
			for (int i = 0; at.containsKey("name." + i); i++) {
				HitboxLayout.Box b = at.get("name." + i);
				GunSpec s = all.get(gunScroll + i);
				fit(g, font, gunName(s), b.x(), b.y(), b.w(), b.h(), changed(s) ? GREEN : WHITE, true);
			}
		} else {
			HitProfile p = profile();
			drawBody(g, p, mouseX, mouseY);
			if (!whole) {
				AbstractWidget brain = widgets.get("brain");
				brain.visible = part.head();
				wrapped(g, font, name(part), at.get("part"), WHITE);
				if (!brain.visible) wrapped(g, font, say("note"), at.get("brain"), GREY);
			}
			HitboxLayout.Box c = at.get("creature"), n = at.get("which");
			int most = creatures(minecraft).get(kind).size(), i = creatures(minecraft).get(kind).indexOf(one) + 1;
			fit(g, font, one == null ? say("all") : one.getDescription(), c.x(), c.y(), c.w(), c.h(), one != null && ownNumbers() ? GREEN : WHITE, false);
			if (most > 0) fit(g, font, one == null ? say("which.all", most) : say("which", i, most), n.x(), n.y(), n.w(), n.h(), GREY, false);
			colours(g, at.get("colours"));
			if (under != null) {
				line = under == p.brain ? say("words.brain", name(under)) : say("words.part", name(under), hearts(p.hearts(under)));
				colour = WHITE;
			} else if (one != null) line = say(ownNumbers() ? "words.own" : "words.same", one.getDescription(), say("kind." + kind.key()));
			else line = say("words.sides");
		}
		if (!HitClient.mayEdit && under == null) {
			line = say("words.locked");
			colour = 0xFFFFC04A;
		}
		if (sure) {
			line = say(holes ? "words.sure.holes" : physics ? "words.sure.physics" : guns ? "words.sure.guns" : "words.sure.bodies");
			colour = 0xFFFFC04A;
		}
		fit(g, font, line, words.x(), words.y(), words.w(), words.h(), colour, false);
		super.extractRenderState(g, mouseX, mouseY, partial);
	}

	private void drawBody(GuiGraphicsExtractor g, HitProfile p, int mouseX, int mouseY) {
		HitboxLayout.Box b = at.get("body");
		g.fillGradient(b.x(), b.y(), b.right(), b.bottom(), 0xD01C2126, 0xD00C0E10);
		body.place(b);
		under = turned ? null : body.at(mouseX + 0.5, mouseY + 0.5);
		g.enableScissor(b.x(), b.y(), b.right(), b.bottom());
		body.draw(g, p, part, under, turned);
		g.disableScissor();
		g.outline(b.x(), b.y(), b.w(), b.h(), 0xFF4A4A4A);
	}

	/** What the colours mean: a strip from no hearts to the most, and the brain's own. */
	private void colours(GuiGraphicsExtractor g, HitboxLayout.Box b) {
		Component brain = say("colours.brain"), most = say("colours.most", (int) MOST);
		float k = 0.75f;
		int bw = Math.round(font.width(brain) * k), mw = Math.round(font.width(most) * k), x1 = b.right() - bw - 12 - mw - 5, x0 = b.x() + 8;
		fit(g, font, Component.literal("0"), b.x(), b.y(), 5, b.h(), GREY, true);
		for (int x = x0; x < x1; x++) g.fill(x, b.y() + 2, x + 1, b.bottom() - 2, 0xFF000000 | colour(MOST * (x - x0) / (float) Math.max(1, x1 - x0)));
		fit(g, font, most, x1 + 3, b.y(), mw, b.h(), GREY, true);
		g.fill(b.right() - bw - 8, b.y() + 2, b.right() - bw - 2, b.bottom() - 2, 0xFF000000 | BRAIN);
		fit(g, font, brain, b.right() - bw, b.y(), bw, b.h(), GREY, true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/* ---------------- for the test ---------------- */

	/** The button or slider under a name of {@link HitboxLayout}. */
	public AbstractWidget widget(String id) {
		return widgets.get(id);
	}

	public Map<String, HitboxLayout.Box> boxes() {
		return at;
	}

	/** Where on the screen a click picks this part now, or null when it is turned away. */
	public double[] spot(BodyPart p) {
		return body.spot(p);
	}

	/** Puts this creature on the table. */
	public void show(EntityType<?> t, HitProfile.Kind k) {
		kind = k;
		one = t;
		bring();
	}

	public BodyPart picked() {
		return part;
	}

	public void turn(float yaw, float pitch) {
		body.yaw = yaw;
		body.pitch = pitch;
	}
}
