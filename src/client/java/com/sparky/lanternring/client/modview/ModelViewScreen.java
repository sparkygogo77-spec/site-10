package com.sparky.lanternring.client.modview;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Lighting;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.client.CorpsTint;
import com.sparky.lanternring.client.LabSettings;
import com.sparky.lanternring.client.RingModels;
import com.sparky.lanternring.client.gunbench.GunDraw;
import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.client.wound.HitboxLayout.Box;
import com.sparky.lanternring.client.wound.HitboxScreen;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🗺 MODVIEW: the model viewer over the running world. What you hold or look at turns large on the left with the world still
 * going behind it; drag turns it, the wheel brings it nearer; its facts stand on the right, and what it can do plays (a mob
 * walks and attacks, a ring's power comes on and off, a gun fires). The game is not paused.
 */
public class ModelViewScreen extends Screen {
	private static final int GREY = 0xFFA6A6A6, WHITE = 0xFFF2F2F2, EDGE = 0xFF3A4046;

	private final List<Subject> all;
	private final Map<String, AbstractWidget> widgets = new LinkedHashMap<>();
	private final ViewPicture view = new ViewPicture();
	private final Motion motion = new Motion();
	private Map<String, Box> at = Map.of();
	private Subject now;
	private List<Facts.Line> facts = List.of();
	private int scroll, factsHigh, sinceFacts = 99;
	private boolean turning;
	private long lastFrame;

	public ModelViewScreen(List<Subject> subjects) {
		super(Facts.say("title"));
		this.all = new ArrayList<>(subjects);
		show(all.get(0));
	}

	/** Opens on what is under the crosshair, else what is in hand; says so and stays shut when there is nothing. */
	public static boolean open(net.minecraft.client.Minecraft mc) {
		List<Subject> s = Subject.around(mc);
		if (s.isEmpty()) {
			if (mc.player != null) mc.player.sendOverlayMessage(Facts.say("nothing"));
			return false;
		}
		mc.setScreenAndShow(new ModelViewScreen(s));
		com.sparky.lanternring.client.WhatsNewClient.tell("modview." + s.get(0).kind().key());
		return true;
	}

	private Subject from(Subject.From f) {
		for (Subject s : all) if (s.from() == f) return s;
		return null;
	}

	private void show(Subject s) {
		if (now != null && s.same(now)) return;
		now = s;
		view.jump();
		view.spins = true;
		view.toward = 1;
		scroll = 0;
		List<Motion.Play> plays = Motion.Play.of(s.kind());
		motion.set(plays.isEmpty() ? Motion.Play.STILL : plays.get(0));
		sinceFacts = 99;
		if (!at.isEmpty()) rebuild();
	}

	/* ---------------- widgets ---------------- */

	@Override
	protected void init() {
		at = ViewLayout.of(width, height);
		rebuild();
	}

	private void rebuild() {
		clearWidgets();
		widgets.clear();
		for (Subject.From f : Subject.From.values()) {
			Subject s = from(f);
			button("from." + f.key(), () -> Facts.say("from." + f.key()), () -> now != null && now.from() == f, () -> s != null, () -> show(s));
		}
		List<Motion.Play> plays = Motion.Play.of(now.kind());
		for (int i = 0; i < ViewLayout.PLAYS && i < plays.size(); i++) {
			Motion.Play p = plays.get(i);
			button("play." + i, () -> Facts.say("play." + p.key()), () -> motion.play == p, () -> true, () -> {
				motion.set(p);
				sinceFacts = 99;
			});
		}
		button("turn", () -> Facts.say(view.spins ? "turn.on" : "turn.off"), () -> view.spins, () -> true, () -> view.spins = !view.spins);
		button("done", () -> Facts.say("done"), () -> false, () -> true, this::onClose);
	}

	private void button(String id, java.util.function.Supplier<Component> words, java.util.function.BooleanSupplier on, java.util.function.BooleanSupplier can, Runnable press) {
		HitboxScreen.Flat b = new HitboxScreen.Flat(at.get(id), words, on, can, press);
		widgets.put(id, b);
		addRenderableWidget(b);
	}

	/* ---------------- input ---------------- */

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (super.mouseClicked(event, twice)) return true;
		if (!at.isEmpty() && at.get("view").has(event.x(), event.y())) {
			turning = true;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!turning) return super.mouseDragged(event, dx, dy);
		view.spins = false;
		view.yaw += (float) dx * 0.9f;
		view.pitch = Mth.clamp(view.pitch + (float) dy * 0.7f, -85, 85);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean was = turning;
		turning = false;
		return super.mouseReleased(event) || was;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (at.isEmpty()) return false;
		if (at.get("facts").has(x, y)) {
			scroll = Math.clamp(scroll - (int) Math.signum(sy) * 10, 0, Math.max(0, factsHigh - at.get("facts").h()));
			return true;
		}
		if (at.get("view").has(x, y)) {
			view.toward = Mth.clamp(view.toward * (float) Math.pow(1.15, sy), 0.4f, 6);
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// The key that opens it shuts it again.
		if (ModelViewClient.key != null && ModelViewClient.key.matches(event) && event.key() != InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		// What is in hand is read again each tick (its charge, its parts); a mob or dropped item is live already.
		Subject hand = from(Subject.From.HAND);
		if (hand != null && minecraft.player != null) {
			ItemStack h = minecraft.player.getItemInHand(InteractionHand.MAIN_HAND);
			if (h.isEmpty()) h = minecraft.player.getItemInHand(InteractionHand.OFF_HAND);
			if (ItemStack.isSameItem(h, hand.held())) {
				Subject fresh = Subject.hand(h);
				all.set(all.indexOf(hand), fresh);
				if (now == hand) now = fresh;
			}
		}
		sinceFacts++;
	}

	/* ---------------- drawing ---------------- */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// The world stays in sight: only a soft shade under the model so it reads against bright sky.
		if (at.isEmpty()) return;
		Box v = at.get("view");
		g.fillGradient(v.x(), v.y(), v.right(), v.bottom(), 0x14000000, 0x50000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		if (at.isEmpty() || now == null) return;
		long t = System.nanoTime();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (t - lastFrame) / 1e9f);
		lastFrame = t;
		model(g, partial, dt);

		Box p = at.get("panel");
		HitboxScreen.panel(g, p.x(), p.y(), p.w(), p.h(), 0xD8101214, EDGE);
		Box n = at.get("name");
		HitboxScreen.fit(g, font, now.name(), n.x(), n.y(), n.w(), n.h(), WHITE, true);
		Box k = at.get("kind");
		HitboxScreen.fit(g, font, Facts.kind(now), k.x(), k.y(), k.w(), k.h(), GREY, true);
		// Facts that change (health, charge, drops once rolled) are read again four times a second.
		if (sinceFacts >= 5) {
			facts = Facts.of(now, motion);
			sinceFacts = 0;
		}
		facts(g, at.get("facts"));
		Box w = at.get("words");
		HitboxScreen.fit(g, font, Facts.say("words"), w.x(), w.y(), w.w(), w.h(), GREY, true);
		super.extractRenderState(g, mouseX, mouseY, partial);
	}

	private void facts(GuiGraphicsExtractor g, Box b) {
		g.enableScissor(b.x(), b.y(), b.right(), b.bottom());
		int y = b.y() - scroll;
		for (Facts.Line l : facts) {
			if (l.head()) {
				y += 3;
				if (y + 9 > b.y() && y < b.bottom()) {
					HitboxScreen.fit(g, font, l.label(), b.x(), y, b.w(), 9, l.colour(), true);
					g.fill(b.x(), y + 9, b.right(), y + 10, 0x40FFFFFF);
				}
				y += 12;
			} else if (l.words()) {
				for (FormattedCharSequence line : font.split(l.value(), b.w() - 2)) {
					if (y + 9 > b.y() && y < b.bottom()) g.text(font, line, b.x() + 1, y, l.colour());
					y += 9;
				}
				y += 1;
			} else {
				if (y + 9 > b.y() && y < b.bottom()) {
					int vw = Math.min(font.width(l.value()), b.w() * 3 / 5);
					HitboxScreen.fit(g, font, l.label(), b.x() + 1, y, b.w() - vw - 6, 9, GREY, true);
					HitboxScreen.fit(g, font, l.value(), b.right() - vw - 1, y, vw, 9, l.colour(), true);
				}
				y += 10;
			}
		}
		g.disableScissor();
		factsHigh = y + scroll - b.y();
		if (factsHigh > b.h()) {
			// A thin bar says there is more below.
			int bar = Math.max(8, b.h() * b.h() / factsHigh), top = b.y() + (b.h() - bar) * scroll / Math.max(1, factsHigh - b.h());
			g.fill(b.right() + 1, top, b.right() + 3, top + bar, 0x80FFFFFF);
		}
	}

	/** The model: its middle and size first, so the camera holds it whole, then the picture. */
	private void model(GuiGraphicsExtractor g, float partial, float dt) {
		Box v = at.get("view");
		var mc = minecraft;
		switch (now.kind()) {
			case MOB, THING -> {
				Entity e = now.entity();
				EntityRenderState st = mc.getEntityRenderDispatcher().extractEntity(e, partial);
				motion.pose(st);
				float w = e.getBbWidth(), h = e.getBbHeight();
				view.place(v, new Vector3f(0, h / 2, 0), 0.6f * (float) Math.sqrt(2 * w * w + h * h), dt);
				CameraRenderState camera = new CameraRenderState();
				camera.orientation = new Quaternionf();
				var dispatcher = mc.getEntityRenderDispatcher();
				view.draw(g, (pose, out) -> dispatcher.submit(st, camera, 0, 0, 0, pose, out), Lighting.Entry.ENTITY_IN_UI);
			}
			case RING -> {
				Corps corps = Corps.of(now.stack());
				float power = motion.power();
				LabSettings.RingModel ring = LabSettings.get().ringModel;
				view.place(v, new Vector3f(0, 0, 0), RING_SIZE, dt);
				view.draw(g, (pose, out) -> {
					Corps before = CorpsTint.enter(corps);
					RingModels.renderShown(pose, out, ring, 1f, power);
					CorpsTint.restore(before);
				}, Lighting.Entry.ENTITY_IN_UI);
			}
			case GUN -> {
				ItemStack stack = now.stack();
				GunSpec s = GunTuner.of(stack, HitClient.settings);
				GunBuild b = GunBuild.of(stack);
				float[] x = GunDraw.bounds(s, b);
				view.place(v, new Vector3f((x[0] + x[3]) / 2, (x[1] + x[4]) / 2, (x[2] + x[5]) / 2), 0.5f * new Vector3f(x[3] - x[0], x[4] - x[1], x[5] - x[2]).length(), dt);
				float fired = motion.fired();
				Rig.Play play = fired >= 0 ? Rig.Play.of("g_fire", fired, false) : Rig.Play.of("g_idle", 0, true);
				view.draw(g, (pose, out) -> GunDraw.submit(pose, out, s, b, play, false, null, 0xF000F0, OverlayTexture.NO_OVERLAY), Lighting.Entry.ENTITY_IN_UI);
			}
			case ITEM, BLOCK -> {
				ItemStack stack = now.kind() == Subject.Kind.BLOCK ? new ItemStack(now.block().getBlock().asItem()) : now.stack();
				if (stack.isEmpty()) {
					HitboxScreen.wrapped(g, font, Facts.say("no_model"), new Box(v.x() + 10, v.y() + v.h() / 2 - 15, v.w() - 20, 30), GREY);
					return;
				}
				ItemStackRenderState item = new ItemStackRenderState();
				mc.getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.FIXED, mc.level, mc.player, 0);
				AABB box = item.getModelBoundingBox();
				view.place(v, box.getCenter().toVector3f(), 0.5f * (float) Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize()), dt);
				view.draw(g, (pose, out) -> item.submit(pose, out, 0xF000F0, OverlayTexture.NO_OVERLAY, 0), item.usesBlockLight() ? Lighting.Entry.ITEMS_3D : Lighting.Entry.ITEMS_FLAT);
			}
		}
	}

	/** Half the span of a ring drawn at size 1, so it fills the box as anything else does. */
	static float RING_SIZE = 0.12f;

	/* ---------------- for the test ---------------- */

	public Subject subject() {
		return now;
	}

	public List<Subject> subjects() {
		return all;
	}

	public AbstractWidget widget(String id) {
		return widgets.get(id);
	}

	public Map<String, Box> boxes() {
		return at;
	}

	public List<Facts.Line> facts() {
		return Facts.of(now, motion);
	}

	public String play() {
		return motion.play.key();
	}

	public boolean powered() {
		return motion.powered();
	}

	public float zoom() {
		return view.toward;
	}

	public float yaw() {
		return view.yaw;
	}

	public void turn(float yaw, float pitch) {
		view.spins = false;
		view.yaw = yaw;
		view.pitch = pitch;
	}
}
