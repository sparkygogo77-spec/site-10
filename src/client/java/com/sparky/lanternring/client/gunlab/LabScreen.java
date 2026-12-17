package com.sparky.lanternring.client.gunlab;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Lighting;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.MarkupScreen;
import com.sparky.lanternring.client.RingLabScreen;
import com.sparky.lanternring.client.gunbench.BenchScreen;
import com.sparky.lanternring.client.gunbench.GunClient;
import com.sparky.lanternring.client.gunbench.ViewModel;
import com.sparky.lanternring.client.gunbench.GunDraw;
import com.sparky.lanternring.client.modview.ModelViewScreen;
import com.sparky.lanternring.client.modview.Subject;
import com.sparky.lanternring.client.modview.ViewPicture;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.client.wound.HitboxLayout.Box;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.gunbench.BenchNet;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunLooks;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * 🧪 GUNLAB: B opens the lab of whatever is in your hand (J, 16 Dec: "make B the lab for whatever im holding"). The thing large
 * in the middle to turn and play; down the left its groups, each with an icon and a word; on the right the group's settings.
 * A gun has its reticle, barrel, camo, parts, every model version (to look at before it goes on, or all at once in the world),
 * its model's audit and a note to draw; the ring opens its Ring Lab; anything else has its look, audit, note and the reticle.
 * Every setting row carries a chip J clicks to mark it for players (P) or for him only (D); the Marks group lists them all.
 */
public class LabScreen extends Screen {
	static final int INK = 0xFFEDEFF4, GREY = 0xFF9AA0AA, DIM = 0xFF5D6470, LINE = 0xFF3A3F4A, PANEL = 0xF8141821, RAIL = 0xFF0F1218, GREEN = 0xFF4CFF8A,
			AMBER = 0xFFFFC04A, RED = 0xFFFF6A5A, PICK = 0xFF2BD66A;

	/** The groups, in the order the rail lists them. Their icons are 9 x 9 pixels; a resource pack picture replaces one. */
	public enum Group {
		LOOK("look", ".........", "..#####..", ".#.....#.", "#..###..#", "#..#.#..#", "#..###..#", ".#.....#.", "..#####..", "........."),
		RING("ring", "...###...", "..#####..", ".##...##.", ".#.....#.", ".#.....#.", ".##...##.", "..#####..", "...###...", "........."),
		VIEW("view", "##.....##", "#.......#", ".........", "....#....", "...###...", "....#....", ".........", "#.......#", "##.....##"),
		RETICLE("reticle", "....#....", "....#....", "..#####..", "..#...#..", "###.#.###", "..#...#..", "..#####..", "....#....", "....#...."),
		BARREL("barrel", ".........", ".........", "########.", "#......##", "########.", "......#..", ".........", ".........", "........."),
		CAMO("camo", "##..###..", "##..###.#", "..##...##", "..##.##..", "###..##..", "###....##", "...###.##", "#..###...", "#......##"),
		PARTS("parts", ".......##", "......#.#", ".....#.#.", "....###..", "...###...", "..###....", ".###.....", "###......", "##......."),
		VERSIONS("versions", "...######", "...#....#", ".######.#", ".#....#.#", "######.##", "#....#.#.", "#....###.", "#....#...", "######..."),
		AUDIT("audit", "...###...", ".##...##.", "#..###..#", "#.#...#.#", "#..###..#", "#...#...#", "#...#...#", ".##.#.##.", "...###..."),
		DRAW("draw", ".......##", "......###", ".....###.", "....###..", "...###...", "..###....", ".###.....", "##.......", "#........"),
		MARKS("marks", "#........", "#######..", "#.#.#.#..", "#######..", "#........", "#........", "#........", "#........", "#........");

		public final String id;
		final String[] icon;

		Group(String id, String... icon) {
			this.id = id;
			this.icon = icon;
		}
	}

	/** Every setting J can mark, with the group it lives in, in the order the Marks group lists them. */
	static final Map<String, Group> SETTINGS = new LinkedHashMap<>();

	static {
		for (String s : new String[] {"on", "design", "color", "size", "thickness", "gap", "opacity", "glow", "outline", "dynamic", "hide_aiming", "without_gun"}) SETTINGS.put("reticle." + s, Group.RETICLE);
		for (String s : new String[] {"size", "hand", "fov", "place"}) SETTINGS.put("view." + s, Group.VIEW);
		SETTINGS.put("gun.barrel", Group.BARREL);
		SETTINGS.put("gun.camo", Group.CAMO);
		for (String s : GunParts.SLOTS) if (!s.equals("barrel")) SETTINGS.put("gun.part." + s, Group.PARTS);
		SETTINGS.put("gun.bench", Group.PARTS);
		SETTINGS.put("gun.version", Group.VERSIONS);
		SETTINGS.put("gun.gallery", Group.VERSIONS);
		SETTINGS.put("look.clips", Group.LOOK);
		SETTINGS.put("ring.lab", Group.RING);
		SETTINGS.put("item.audit", Group.AUDIT);
		SETTINGS.put("item.note", Group.DRAW);
	}

	private record Hit(int x, int y, int w, int h, Runnable click, DoubleConsumer slide) {
		boolean has(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	/** Words the next note carries: what was in the lab when J drew it. Taken once. */
	private static String noteAbout = "";
	private static Group lastGroup = Group.LOOK;
	private static final Map<Group, Integer> SCROLL = new EnumMap<>(Group.class);
	private static final Map<Identifier, Boolean> OWN_ICONS = new HashMap<>();
	private static final String[] CLIPS = {"g_idle", "g_fire", "g_reload", "g_reload_empty", "g_inspect", "g_dry"};

	private final ViewPicture view = new ViewPicture();
	private final List<Hit> hits = new ArrayList<>();
	private Group group;
	private ItemStack stack = ItemStack.EMPTY;
	private Box center = new Box(0, 0, 1, 1), panel = new Box(0, 0, 1, 1);
	private Hit dragging;
	private boolean turning;
	private long lastFrame = System.nanoTime();
	private String clip = "g_idle";
	private long clipAt = System.nanoTime();
	private boolean loop = true;
	/** A model version looked at in the middle before it goes on the gun. */
	private String preview;
	private String status = "";
	private int panelHigh;
	/** 🔬 LABFIX: Space freezes the gun (its clip and its sway); drawing a note works on the frozen frame. */
	private boolean paused;
	private long pausedAt;
	/** The gun sways round its side view instead of turning its back to him (J's picture: from behind it read as a stack of boxes). */
	private boolean swaying = true;
	private float swayT;
	/** The bottom rows the hotbar keeps: nothing of the lab is drawn there. */
	static final int HOTBAR = 26, TOP = 34;

	public LabScreen() {
		super(Component.translatable("lab.lanternring.title"));
	}

	/** B: the lab of what is in hand; says so and stays shut with an empty hand. */
	public static void open(Minecraft mc) {
		if (mc.player == null) return;
		if (mc.player.getMainHandItem().isEmpty()) {
			mc.player.sendOverlayMessage(Component.translatable("lab.lanternring.hold"));
			return;
		}
		mc.setScreenAndShow(new LabScreen());
	}

	/** Which special lab an item has (its hotbar badge), or null: guns and the ring. */
	public static String special(ItemStack s) {
		if (s.isEmpty()) return null;
		if (Guns.of(s) != null) return "gun";
		if (s.is(ModRegistry.POWER_RING)) return "ring";
		return null;
	}

	/** The words a note drawn from the lab carries, once (MarkupScreen adds them to where it was drawn). */
	public static String takeNoteLabel() {
		String s = noteAbout;
		noteAbout = "";
		return s;
	}

	private static Component say(String key, Object... with) {
		return Component.translatable("lab.lanternring." + key, with);
	}

	private List<Group> groups() {
		String kind = special(stack);
		if ("gun".equals(kind)) return List.of(Group.LOOK, Group.VIEW, Group.RETICLE, Group.BARREL, Group.CAMO, Group.PARTS, Group.VERSIONS, Group.AUDIT, Group.DRAW, Group.MARKS);
		if ("ring".equals(kind)) return List.of(Group.LOOK, Group.RING, Group.RETICLE, Group.AUDIT, Group.DRAW, Group.MARKS);
		return List.of(Group.LOOK, Group.RETICLE, Group.AUDIT, Group.DRAW, Group.MARKS);
	}

	@Override
	protected void init() {
		stack = minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem().copy();
		group = groups().contains(lastGroup) ? lastGroup : Group.LOOK;
		view.jump();
	}

	/* ---------------- the gun ---------------- */

	private GunSpec gun() {
		GunSpec s = GunClient.spec(stack);
		if (s == null || preview == null) return s;
		GunSpec p = s.copy();
		p.model = preview;
		return p;
	}

	private GunBuild build() {
		GunBuild b = GunBuild.of(stack);
		if (preview == null) return b;
		Map<String, String> m = new HashMap<>(b.parts());
		m.put(GunLooks.MODEL, preview);
		return new GunBuild(m, b.alone(), b.nums(), b.name(), b.dark());
	}

	private void act(String what, String value) {
		if (!ClientPlayNetworking.canSend(BenchNet.Act.TYPE)) {
			status = say("no_server").getString();
			return;
		}
		ClientPlayNetworking.send(new BenchNet.Act(BlockPos.ZERO, true, what, value));
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.35f));
	}

	@Override
	public void tick() {
		if (minecraft.player == null) return;
		ItemStack now = minecraft.player.getMainHandItem();
		// What is in hand is read again each tick: the server's word on its parts and looks.
		if (!ItemStack.isSameItem(now, stack)) {
			if (now.isEmpty()) {
				onClose();
				return;
			}
			stack = now.copy();
			preview = null;
			view.jump();
			if (!groups().contains(group)) group = Group.LOOK;
		} else stack = now.copy();
	}

	/* ---------------- layout ---------------- */

	private int railW() {
		return width < 560 ? 26 : 92;
	}

	private void layout() {
		int top = TOP, foot = HOTBAR, rail = railW(), pw = Mth.clamp(width * 36 / 100, 180, 300);
		panel = new Box(width - pw - 4, top, pw, height - top - foot - 4);
		center = new Box(rail + 8, top, width - rail - pw - 16, height - top - foot - 4 - (special(stack) != null && "gun".equals(special(stack)) ? 20 : 0));
	}

	/* ---------------- drawing ---------------- */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// 🔬 LABFIX: a lit studio behind the thing, never the dark world (J's Five-seveN was lost against a night sky).
		g.fill(0, 0, width, height, 0x50000000);
		g.fillGradient(center.x(), center.y(), center.right(), center.bottom(), 0xFF6B7584, 0xFF2C323C);
		int fy = center.y() + center.h() * 3 / 4, cx = center.x() + center.w() / 2;
		for (int r = 0; r < 6; r++) {
			int hw = center.w() * (6 - r) / 14, hh = 2 + r;
			g.fill(cx - hw, fy - hh / 2, cx + hw, fy + hh / 2 + 1, 0x14000000);
		}
		g.outline(center.x(), center.y(), center.w(), center.h(), LINE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		long t = System.nanoTime();
		float dt = Math.min(0.1f, (t - lastFrame) / 1e9f);
		lastFrame = t;
		hits.clear();
		layout();
		header(g);
		rail(g, mouseX, mouseY);
		middle(g, dt);
		if ("gun".equals(special(stack))) clipBar(g);
		g.fill(panel.x(), panel.y(), panel.right(), panel.bottom(), PANEL);
		g.outline(panel.x(), panel.y(), panel.w(), panel.h(), LINE);
		g.enableScissor(panel.x() + 1, panel.y() + 1, panel.right() - 1, panel.bottom() - 1);
		int y0 = panel.y() + 6 - SCROLL.getOrDefault(group, 0), y = y0;
		y = switch (group) {
			case LOOK -> look(g, y);
			case RING -> ring(g, y);
			case VIEW -> view(g, y);
			case RETICLE -> reticle(g, y);
			case BARREL -> barrel(g, y);
			case CAMO -> camo(g, y);
			case PARTS -> parts(g, y);
			case VERSIONS -> versions(g, y);
			case AUDIT -> audit(g, y);
			case DRAW -> draw(g, y);
			case MARKS -> marks(g, y);
		};
		panelHigh = y - y0 + 6;
		g.disableScissor();
		if (panelHigh > panel.h()) {
			int s = SCROLL.getOrDefault(group, 0), bar = Math.max(12, panel.h() * panel.h() / panelHigh), at = panel.y() + (panel.h() - bar) * s / Math.max(1, panelHigh - panel.h());
			g.fill(panel.right() - 3, at, panel.right() - 1, at + bar, DIM);
		}
		super.extractRenderState(g, mouseX, mouseY, partial);
	}

	private void header(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, 18, RAIL);
		g.fill(0, 18, width, 19, LINE);
		// 🔬 LABFIX: one plain "How to use" line at the top.
		g.fill(0, 19, width, TOP - 2, 0xF0101820);
		g.text(font, font.plainSubstrByWidth(say(paused ? "how_paused" : "how").getString(), width - 12), 6, 22, paused ? AMBER : GREY, false);
		g.item(stack, 4, 1);
		Component name = stack.getHoverName();
		g.text(font, say("of", name), 24, 5, INK, false);
		String kind = special(stack);
		int x = 28 + font.width(say("of", name));
		if (kind != null) {
			Component tag = say("special." + kind);
			g.fill(x, 3, x + font.width(tag) + 8, 15, 0xFF1D3A28);
			g.text(font, tag, x + 4, 5, GREEN, false);
			x += font.width(tag) + 14;
		}
		if ("gun".equals(kind)) {
			GunSpec s = GunClient.spec(stack);
			GunLooks.Version v = s == null ? null : GunLooks.version(s.id, s.model);
			if (v != null) g.text(font, say("version_now", v.name), x, 5, GREY, false);
		}
		if (!status.isEmpty()) g.text(font, status, width - font.width(status) - 6, 5, AMBER, false);
	}

	private void rail(GuiGraphicsExtractor g, int mx, int my) {
		int w = railW(), y = TOP + 4;
		g.fill(0, TOP - 2, w + 4, height - HOTBAR, RAIL);
		for (Group gr : groups()) {
			boolean on = gr == group, over = mx >= 2 && mx < w + 2 && my >= y && my < y + 20;
			g.fill(2, y, w + 2, y + 20, on ? 0xFF22402E : over ? 0xFF1B2230 : 0x00000000);
			if (on) g.fill(2, y, 4, y + 20, PICK);
			icon(g, gr, 8, y + 5, on ? GREEN : INK);
			if (w > 40) g.text(font, say("group." + gr.id), 22, y + 6, on ? INK : GREY, false);
			Group pick = gr;
			hits.add(new Hit(2, y, w, 20, () -> {
				group = lastGroup = pick;
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.3f));
			}, null));
			y += 22;
		}
	}

	/** A group's icon: J's own picture (assets/lanternring/textures/gui/lab/<id>.png in a resource pack) or the pixels here. */
	private void icon(GuiGraphicsExtractor g, Group gr, int x, int y, int colour) {
		Identifier own = LanternRing.id("textures/gui/lab/" + gr.id + ".png");
		if (OWN_ICONS.computeIfAbsent(own, k -> minecraft.getResourceManager().getResource(k).isPresent())) {
			g.blit(RenderPipelines.GUI_TEXTURED, own, x, y, 0, 0, 9, 9, 9, 9);
			return;
		}
		for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (gr.icon[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, colour);
	}

	private void middle(GuiGraphicsExtractor g, float dt) {
		Box v = center;
		GunSpec s = gun();
		if (s != null) {
			GunBuild b = build();
			float[] x = GunDraw.bounds(s, b);
			if (swaying) {
				view.spins = false;
				if (!paused) swayT += dt;
				view.yaw = -35 + 30 * Mth.sin(swayT * 0.5f);
			}
			view.place(v, new Vector3f((x[0] + x[3]) / 2, (x[1] + x[4]) / 2, (x[2] + x[5]) / 2), 0.5f * new Vector3f(x[3] - x[0], x[4] - x[1], x[5] - x[2]).length(), paused ? 0 : dt);
			Rig.Play play = play(s);
			view.draw(g, (pose, out) -> GunDraw.submit(pose, out, s, b, play, false, null, 0xF000F0, OverlayTexture.NO_OVERLAY), Lighting.Entry.ENTITY_IN_UI);
			if (preview != null) {
				Component p = say("previewing");
				g.fill(v.x() + 4, v.y() + 4, v.x() + 12 + font.width(p), v.y() + 18, 0xC0201A08);
				g.text(font, p, v.x() + 8, v.y() + 7, AMBER, false);
			}
			return;
		}
		if (paused) view.spins = false;
		ItemStackRenderState item = new ItemStackRenderState();
		minecraft.getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.FIXED, minecraft.level, minecraft.player, 0);
		AABB box = item.getModelBoundingBox();
		view.place(v, box.getCenter().toVector3f(), 0.5f * (float) Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize()), paused ? 0 : dt);
		view.draw(g, (pose, out) -> item.submit(pose, out, 0xF000F0, OverlayTexture.NO_OVERLAY, 0), item.usesBlockLight() ? Lighting.Entry.ITEMS_3D : Lighting.Entry.ITEMS_FLAT);
	}

	private Rig.Play play(GunSpec s) {
		TexModel m = GunModels.of(s).model();
		float len = m.seconds(clip), t = ((paused ? pausedAt : System.nanoTime()) - clipAt) / 1e9f;
		if (paused) return Rig.Play.of(clip, clip.equals("g_idle") ? t : Math.min(t, Math.max(0, len)), clip.equals("g_idle"));
		if (len <= 0 || clip.equals("g_idle")) return Rig.Play.of("g_idle", t, true);
		if (t > len + 0.4f) {
			if (!loop) {
				clip = "g_idle";
				return Rig.Play.of("g_idle", 0, true);
			}
			clipAt = System.nanoTime();
			t = 0;
		}
		return Rig.Play.of(clip, Math.min(t, len), false);
	}

	/** Under the gun: its moves, to watch as often as he likes. */
	private void clipBar(GuiGraphicsExtractor g) {
		// Short words so every button reads whole; the pause key is a small "||" at the end.
		// Each button as wide as its word plus an even share of what is left, so no word is cut.
		int y = center.bottom() + 3, x = center.x(), pw = 18, n = CLIPS.length + 1, text = 0;
		int[] ww = new int[n];
		Component[] words = new Component[n];
		for (int i = 0; i < n; i++) text += ww[i] = font.width(words[i] = say(i < CLIPS.length ? "clipbar." + CLIPS[i] : "clipbar.loop")) + 8;
		if (text > center.w() - pw - 4 * n) {
			// Too narrow for the words (a big interface size): the first letter of each, the Look group lists them in full.
			text = 0;
			for (int i = 0; i < n; i++) text += ww[i] = font.width(words[i] = Component.literal(words[i].getString().substring(0, 1))) + 8;
		}
		int spare = Math.max(0, center.w() - pw - 4 * n - text) / n;
		g.fill(center.x() - 1, y - 2, center.right() + 1, y + 17, RAIL);
		GunSpec s = gun();
		TexModel m = s == null ? null : GunModels.of(s).model();
		for (int i = 0; i < CLIPS.length; i++) {
			String c = CLIPS[i];
			boolean has = m != null && (m.seconds(c) > 0 || c.equals("g_idle"));
			button(g, words[i], x, y, ww[i] + spare, 15, c.equals(clip), has, () -> {
				clip = c;
				clipAt = System.nanoTime();
			});
			x += ww[i] + spare + 4;
		}
		button(g, words[n - 1], x, y, center.right() - x - pw - 4, 15, loop, true, () -> loop = !loop);
		button(g, Component.literal(paused ? ">" : "||"), center.right() - pw, y, pw, 15, paused, true, this::togglePause);
	}

	/* ---------------- controls ---------------- */

	private boolean over(int x, int y, int w, int h) {
		double mx = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), my = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private boolean seen(int y, int h) {
		return y + h > panel.y() && y < panel.bottom();
	}

	private void button(GuiGraphicsExtractor g, Component label, int x, int y, int w, int h, boolean on, boolean active, Runnable run) {
		boolean hover = active && over(x, y, w, h);
		g.fill(x, y, x + w, y + h, on ? 0xFF1F4A30 : hover ? 0xFF283040 : 0xFF1A1F29);
		g.outline(x, y, w, h, on ? PICK : hover ? GREY : LINE);
		String text = font.plainSubstrByWidth(label.getString(), w - 6);
		g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, active ? on ? INK : GREY : DIM, false);
		if (active && (panel.has(x, y) ? seen(y, h) : true)) hits.add(new Hit(x, y, w, h, run, null));
	}

	/** The chip at the end of a setting's row: P for players, D for him only, a dot when not yet decided. */
	private void mark(GuiGraphicsExtractor g, String setting, int x, int y) {
		String m = LabMarks.of(setting);
		int fill = m.equals(LabMarks.PLAYER) ? 0xFF1F5A35 : m.equals(LabMarks.DEV) ? 0xFF5A4413 : 0xFF222733;
		String letter = m.equals(LabMarks.PLAYER) ? "P" : m.equals(LabMarks.DEV) ? "D" : "·";
		g.fill(x, y, x + 11, y + 11, fill);
		g.outline(x, y, 11, 11, over(x, y, 11, 11) ? INK : LINE);
		g.text(font, letter, x + 6 - font.width(letter) / 2, y + 2, m.isEmpty() ? DIM : INK, false);
		if (seen(y, 11)) hits.add(new Hit(x, y, 11, 11, () -> status = say("marked", say("set." + setting), say("mark." + (LabMarks.cycle(setting).isEmpty() ? "none" : LabMarks.of(setting)))).getString(), null));
	}

	private int heading(GuiGraphicsExtractor g, Component text, int y) {
		g.text(font, text, panel.x() + 6, y, INK, false);
		g.fill(panel.x() + 6, y + 10, panel.right() - 6, y + 11, LINE);
		return y + 15;
	}

	private int words(GuiGraphicsExtractor g, Component text, int y, int colour) {
		for (var line : font.split(text, panel.w() - 14)) {
			g.text(font, line, panel.x() + 6, y, colour, false);
			y += 10;
		}
		return y + 2;
	}

	private int fact(GuiGraphicsExtractor g, Component label, String value, int y) {
		g.text(font, label, panel.x() + 6, y, GREY, false);
		String v = font.plainSubstrByWidth(value, panel.w() / 2 - 8);
		g.text(font, v, panel.right() - 8 - font.width(v), y, INK, false);
		return y + 11;
	}

	/** A setting row: its words, its value between two arrows, its chip. */
	private int row(GuiGraphicsExtractor g, String setting, Component label, Component value, int y, Runnable prev, Runnable next) {
		int x = panel.x() + 6, w = panel.w() - 12, name = w * 40 / 100;
		g.text(font, font.plainSubstrByWidth(label.getString(), name - 2), x, y + 3, GREY, false);
		button(g, Component.literal("<"), x + name, y, 13, 13, false, true, prev);
		int vw = w - name - 13 * 2 - 18;
		g.fill(x + name + 14, y, x + name + 14 + vw, y + 13, 0xFF10141B);
		String v = font.plainSubstrByWidth(value.getString(), vw - 4);
		g.text(font, v, x + name + 14 + (vw - font.width(v)) / 2, y + 3, INK, false);
		button(g, Component.literal(">"), x + name + 15 + vw, y, 13, 13, false, true, next);
		mark(g, setting, x + w - 11, y + 1);
		return y + 16;
	}

	private int toggle(GuiGraphicsExtractor g, String setting, Component label, boolean on, int y, Runnable flip) {
		int x = panel.x() + 6, w = panel.w() - 12;
		boolean hover = over(x, y, w - 14, 13);
		g.fill(x, y, x + w - 14, y + 13, hover ? 0xFF1B2230 : 0x00000000);
		g.fill(x + 1, y + 2, x + 19, y + 11, on ? 0xFF1F7A45 : 0xFF2A2F3A);
		g.fill(on ? x + 11 : x + 2, y + 3, on ? x + 18 : x + 9, y + 10, on ? GREEN : GREY);
		g.text(font, label, x + 24, y + 3, on ? INK : GREY, false);
		if (seen(y, 13)) hits.add(new Hit(x, y, w - 14, 13, flip, null));
		mark(g, setting, x + w - 11, y + 1);
		return y + 15;
	}

	private int slider(GuiGraphicsExtractor g, String setting, Component label, float value, float lo, float hi, String fmt, int y, DoubleConsumer set) {
		int x = panel.x() + 6, w = panel.w() - 12, name = w * 34 / 100, bw = w - name - 18 - 30;
		g.text(font, font.plainSubstrByWidth(label.getString(), name - 2), x, y + 3, GREY, false);
		int bx = x + name, f = Math.round((value - lo) / (hi - lo) * bw);
		g.fill(bx, y + 5, bx + bw, y + 8, 0xFF2A2F3A);
		g.fill(bx, y + 5, bx + Mth.clamp(f, 0, bw), y + 8, 0xFF2BA85A);
		g.fill(bx + Mth.clamp(f, 0, bw) - 2, y + 1, bx + Mth.clamp(f, 0, bw) + 2, y + 12, over(bx, y, bw, 13) ? INK : GREEN);
		String v = String.format(Locale.ROOT, fmt, value);
		g.text(font, v, bx + bw + 4, y + 3, INK, false);
		if (seen(y, 13)) hits.add(new Hit(bx - 3, y, bw + 6, 13, null, mx -> set.accept(lo + Mth.clamp((mx - bx) / bw, 0, 1) * (hi - lo))));
		mark(g, setting, x + w - 11, y + 1);
		return y + 16;
	}

	/* ---------------- the groups ---------------- */

	private int look(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.look"), y);
		y = words(g, say("look.words"), y, GREY);
		String kind = special(stack);
		y = fact(g, say("fact.item"), net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), y);
		if ("gun".equals(kind)) {
			GunSpec s = GunClient.spec(stack);
			GunBuild b = GunBuild.of(stack);
			GunLooks.Version v = GunLooks.version(s.id, s.model);
			y = fact(g, say("fact.version"), v == null ? s.model : v.name, y);
			GunParts.Part barrel = GunParts.byId(b.parts().getOrDefault("barrel", ""));
			y = fact(g, say("fact.barrel"), barrel == null ? say("as_came").getString() : Component.translatable("bench.lanternring.part." + barrel.id).getString(), y);
			GunLooks.Camo c = GunLooks.camo(b.parts().getOrDefault(GunLooks.CAMO, ""));
			y = fact(g, say("fact.camo"), c == null || c.id.isEmpty() ? say("as_came").getString() : c.name, y);
			int on = 0;
			for (String slot : GunParts.SLOTS) if (!GunParts.asCame(b, slot)) on++;
			y = fact(g, say("fact.parts"), Integer.toString(on), y);
			y += 4;
			y = heading(g, say("look.moves"), y);
			y = words(g, say("look.moves_words"), y, GREY);
			int x = panel.x() + 6, w = (panel.w() - 12 - 4) / 2;
			for (int i = 0; i < CLIPS.length; i++) {
				String c2 = CLIPS[i];
				boolean has = GunModels.of(s).model().seconds(c2) > 0 || c2.equals("g_idle");
				button(g, say("clip." + c2), x + (i % 2) * (w + 4), y, w, 15, c2.equals(clip), has, () -> {
					clip = c2;
					clipAt = System.nanoTime();
				});
				if (i % 2 == 1) y += 18;
			}
			mark(g, "look.clips", panel.right() - 17, y + 2);
			y += 16;
		} else {
			y = words(g, say("look.plain"), y, GREY);
		}
		y += 4;
		button(g, say("turn_reset"), panel.x() + 6, y, panel.w() - 12, 15, false, true, () -> {
			view.yaw = -35;
			view.pitch = 12;
			view.toward = 1;
			swayT = 0;
			swaying = true;
			view.spins = special(stack) == null;
		});
		return y + 18;
	}

	private int ring(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.ring"), y);
		y = words(g, say("ring.words"), y, GREY);
		button(g, say("ring.open"), panel.x() + 6, y, panel.w() - 26, 16, false, true, () -> minecraft.setScreenAndShow(new RingLabScreen(this)));
		mark(g, "ring.lab", panel.right() - 17, y + 2);
		return y + 20;
	}

	private int reticle(GuiGraphicsExtractor g, int y) {
		Reticle.Settings s = Reticle.get();
		y = heading(g, say("group.reticle"), y);
		// The reticle as it is now, over a bit of sky and grass, opening and closing as a gun's spread would.
		int px = panel.x() + 6, pw = panel.w() - 12, ph = 58;
		g.fillGradient(px, y, px + pw, y + ph * 2 / 3, 0xFF6E9AD8, 0xFF9CC2EE);
		g.fill(px, y + ph * 2 / 3, px + pw, y + ph, 0xFF4F7A33);
		Reticle.Design now = null;
		for (Reticle.Design d : Reticle.designs()) if (d.id.equals(s.design)) now = d;
		if (now == null) now = Reticle.designs().get(0);
		int spread = s.dynamic ? Math.round(3 + 3 * Mth.sin((System.nanoTime() / 1e9f) * 2.2f)) : 0;
		if (s.on) Reticle.draw(g, px + pw / 2, y + ph / 2, now, s, spread, 1);
		else g.text(font, say("reticle.off"), px + 6, y + 4, INK, false);
		g.outline(px, y, pw, ph, LINE);
		y += ph + 6;
		y = toggle(g, "reticle.on", say("set.reticle.on"), s.on, y, () -> change(() -> s.on = !s.on));
		// Every design as a little cell; his is lit.
		g.text(font, say("set.reticle.design"), px, y + 2, GREY, false);
		mark(g, "reticle.design", panel.right() - 17, y);
		y += 13;
		int cell = 26, per = Math.max(1, (pw + 3) / (cell + 3)), i = 0;
		for (Reticle.Design d : Reticle.designs()) {
			int cx = px + (i % per) * (cell + 3), cy = y + (i / per) * (cell + 3);
			boolean on = d.id.equals(s.design), hover = over(cx, cy, cell, cell);
			g.fill(cx, cy, cx + cell, cy + cell, on ? 0xFF1F4A30 : hover ? 0xFF283040 : 0xFF10141B);
			g.outline(cx, cy, cell, cell, on ? PICK : LINE);
			Reticle.Settings small = new Reticle.Settings();
			small.color = s.color;
			small.outline = false;
			small.size = 0.85f;
			small.gap = 1;
			Reticle.draw(g, cx + cell / 2, cy + cell / 2, d, small, 0, 1);
			if (seen(cy, cell)) hits.add(new Hit(cx, cy, cell, cell, () -> change(() -> s.design = d.id), null));
			if (hover) status = d.name;
			i++;
		}
		y += ((i + per - 1) / per) * (cell + 3) + 4;
		g.text(font, say("set.reticle.color"), px, y + 2, GREY, false);
		mark(g, "reticle.color", panel.right() - 17, y);
		y += 13;
		int sw = 16, k = 0;
		for (String c : Reticle.colors()) {
			int cx = px + k * (sw + 3);
			int rgb = Integer.parseInt(c.substring(1), 16);
			g.fill(cx, y, cx + sw, y + sw, 0xFF000000 | rgb);
			g.outline(cx - 1, y - 1, sw + 2, sw + 2, c.equalsIgnoreCase(s.color) ? INK : LINE);
			if (seen(y, sw)) hits.add(new Hit(cx, y, sw, sw, () -> change(() -> s.color = c), null));
			k++;
		}
		y += sw + 6;
		y = slider(g, "reticle.size", say("set.reticle.size"), s.size, 0.5f, 3, "%.1fx", y, v -> change(() -> s.size = Math.round(v * 10) / 10f));
		y = slider(g, "reticle.thickness", say("set.reticle.thickness"), s.thickness, 1, 4, "%.0f", y, v -> change(() -> s.thickness = Math.round(v)));
		y = slider(g, "reticle.gap", say("set.reticle.gap"), s.gap, 0, 12, "%.0f", y, v -> change(() -> s.gap = Math.round(v)));
		y = slider(g, "reticle.opacity", say("set.reticle.opacity"), s.opacity, 0.1f, 1, "%.0f%%", y, v -> change(() -> s.opacity = Math.round(v * 20) / 20f));
		y = slider(g, "reticle.glow", say("set.reticle.glow"), s.glow, 0, 3, "%.1f", y, v -> change(() -> s.glow = Math.round(v * 10) / 10f));
		y = toggle(g, "reticle.outline", say("set.reticle.outline"), s.outline, y, () -> change(() -> s.outline = !s.outline));
		y = toggle(g, "reticle.dynamic", say("set.reticle.dynamic"), s.dynamic, y, () -> change(() -> s.dynamic = !s.dynamic));
		y = toggle(g, "reticle.hide_aiming", say("set.reticle.hide_aiming"), s.hide_aiming, y, () -> change(() -> s.hide_aiming = !s.hide_aiming));
		y = toggle(g, "reticle.without_gun", say("set.reticle.without_gun"), s.without_gun, y, () -> change(() -> s.without_gun = !s.without_gun));
		y += 2;
		y = words(g, say("reticle.lunar"), y, DIM);
		return y;
	}

	private void change(Runnable r) {
		r.run();
		Reticle.save();
	}

	/** Whether this lab already told the What's New book a View setting was changed (once per lab, not every slider step). */
	private boolean toldView;

	/**
	 * 🔍 VIEWMODEL: how this gun sits in first person, for this player: its size, the hand's size, its own field of view (apart
	 * from the world's, so Quake Pro does not stretch it) and where it is held. U moves it round the places in game too.
	 */
	private int view(GuiGraphicsExtractor g, int y) {
		GunSpec gun = GunClient.spec(stack);
		if (gun == null) return y;
		ViewModel.Settings v = ViewModel.get(gun.id);
		y = heading(g, say("group.view"), y);
		y = words(g, say("view.words"), y, GREY);
		y = slider(g, "view.size", say("set.view.size"), v.size, ViewModel.SIZE_MIN, ViewModel.SIZE_MAX, "%.2fx", y, x -> viewChange(() -> v.size = Math.round(x * 20) / 20f));
		y = slider(g, "view.hand", say("set.view.hand"), v.hand, ViewModel.HAND_MIN, ViewModel.HAND_MAX, "%.2fx", y, x -> viewChange(() -> v.hand = Math.round(x * 20) / 20f));
		y = slider(g, "view.fov", say("set.view.fov"), v.fov, ViewModel.FOV_MIN, ViewModel.FOV_MAX, "%.0f°", y, x -> viewChange(() -> v.fov = Math.round(x)));
		y = row(g, "view.place", say("set.view.place"), say("view.place." + v.place), y, () -> viewChange(() -> v.place = ViewModel.Place.of(v.place).next(-1).id),
				() -> viewChange(() -> v.place = ViewModel.Place.of(v.place).next(1).id));
		int x = panel.x() + 6, w = (panel.w() - 12 - 8) / 3;
		for (int i = 0; i < ViewModel.Place.values().length; i++) {
			ViewModel.Place p = ViewModel.Place.values()[i];
			button(g, say("view.place." + p.id), x + i * (w + 4), y, w, 15, p.id.equals(v.place), true, () -> viewChange(() -> v.place = p.id));
		}
		y += 19;
		button(g, say("view.reset"), x, y, panel.w() - 12, 15, false, true, () -> {
			ViewModel.reset(gun.id);
			status = say("view.reset_done").getString();
		});
		y += 19;
		y = words(g, say("view.keys"), y, DIM);
		return y;
	}

	private void viewChange(Runnable r) {
		r.run();
		ViewModel.save();
		if (!toldView) {
			toldView = true;
			com.sparky.lanternring.client.WhatsNewClient.tell("viewmodel.lab");
		}
	}

	/** The parts of one slot, round and round. */
	private void cycle(String slot, int by) {
		GunSpec s = GunClient.spec(stack);
		if (s == null) return;
		List<String> opts = GunParts.options(s.id, slot);
		String now = GunBuild.of(stack).parts().getOrDefault(slot, "");
		int at = Math.max(0, opts.indexOf(now));
		act("part:" + slot, opts.get(Math.floorMod(at + by, opts.size())));
	}

	private Component partName(String id) {
		return id.isEmpty() ? say("as_came") : id.equals(GunBuild.OFF) ? say("off") : Component.translatable("bench.lanternring.part." + id);
	}

	private int barrel(GuiGraphicsExtractor g, int y) {
		GunSpec s = GunClient.spec(stack);
		y = heading(g, say("group.barrel"), y);
		y = words(g, say("barrel.words"), y, GREY);
		String now = GunBuild.of(stack).parts().getOrDefault("barrel", "");
		mark(g, "gun.barrel", panel.right() - 17, y - 2);
		y += 10;
		for (String id : GunParts.options(s.id, "barrel")) {
			boolean on = id.equals(now);
			int x = panel.x() + 6, w = panel.w() - 12;
			button(g, partName(id), x, y, w, 16, on, true, () -> act("part:barrel", id));
			y += 18;
			GunParts.Part p = GunParts.byId(id);
			if (p != null && !p.change.isEmpty()) {
				StringBuilder sb = new StringBuilder();
				p.change.forEach((k, v) -> sb.append(sb.isEmpty() ? "" : " · ").append(Component.translatable("bench.lanternring.num." + k).getString()).append(' ').append(v.replace("x", "×").replace("=", "")));
				y = words(g, Component.literal(sb.toString()), y, DIM);
			}
		}
		return y;
	}

	private int camo(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.camo"), y);
		y = words(g, say("camo.words"), y, GREY);
		String now = GunBuild.of(stack).parts().getOrDefault(GunLooks.CAMO, "");
		mark(g, "gun.camo", panel.right() - 17, y - 2);
		y += 10;
		int x0 = panel.x() + 6, w = (panel.w() - 12 - 4) / 2, i = 0;
		for (GunLooks.Camo c : GunLooks.camos()) {
			int x = x0 + (i % 2) * (w + 4), cy = y + (i / 2) * 34;
			boolean on = c.id.equals(now), hover = over(x, cy, w, 30);
			g.fill(x, cy, x + w, cy + 30, on ? 0xFF1F4A30 : hover ? 0xFF283040 : 0xFF10141B);
			g.outline(x, cy, w, 30, on ? PICK : LINE);
			int n = Math.max(1, c.colors.size());
			for (int k = 0; k < 4; k++) g.fill(x + 3 + k * 9, cy + 3, x + 11 + k * 9, cy + 15, c.colors.isEmpty() ? 0xFF3A3F4A : 0xFF000000 | Camos.swatch(c, k % n));
			g.text(font, font.plainSubstrByWidth(c.name, w - 6), x + 3, cy + 19, on ? INK : GREY, false);
			if (seen(cy, 30)) hits.add(new Hit(x, cy, w, 30, () -> act("look:" + GunLooks.CAMO, c.id), null));
			i++;
		}
		return y + ((i + 1) / 2) * 34;
	}

	private int parts(GuiGraphicsExtractor g, int y) {
		GunSpec s = GunClient.spec(stack);
		GunBuild b = GunBuild.of(stack);
		y = heading(g, say("group.parts"), y);
		y = words(g, say("parts.words"), y, GREY);
		for (String slot : GunParts.SLOTS) {
			if (slot.equals("barrel") || GunParts.options(s.id, slot).size() < 2) continue;
			String now = b.parts().getOrDefault(slot, "");
			y = row(g, "gun.part." + slot, Component.translatable("bench.lanternring.slot." + slot), partName(now), y, () -> cycle(slot, -1), () -> cycle(slot, 1));
		}
		y += 4;
		button(g, say("parts.strip"), panel.x() + 6, y, (panel.w() - 16) / 2, 16, false, true, () -> act("strip", ""));
		button(g, say(b.dark() ? "parts.lamp_on" : "parts.lamp_off"), panel.x() + 10 + (panel.w() - 16) / 2, y, (panel.w() - 16) / 2, 16, false, true, () -> act("dark", Boolean.toString(!b.dark())));
		y += 20;
		button(g, say("parts.bench"), panel.x() + 6, y, panel.w() - 26, 16, false, true, () -> minecraft.setScreenAndShow(new BenchScreen(BlockPos.ZERO, true)));
		mark(g, "gun.bench", panel.right() - 17, y + 2);
		return y + 20;
	}

	private int versions(GuiGraphicsExtractor g, int y) {
		GunSpec s = GunClient.spec(stack);
		y = heading(g, say("group.versions"), y);
		y = words(g, say("versions.words"), y, GREY);
		List<GunLooks.Version> list = GunLooks.versions(s.id);
		button(g, say("versions.gallery", list.size()), panel.x() + 6, y, panel.w() - 26, 16, false, true, () -> {
			act("gallery", s.id);
			onClose();
		});
		mark(g, "gun.gallery", panel.right() - 17, y + 2);
		y += 20;
		if (preview != null) {
			GunLooks.Version pv = GunLooks.version(s.id, preview);
			y = words(g, say("versions.looking", pv == null ? preview : pv.name), y, AMBER);
			int w = (panel.w() - 16) / 2;
			String pick = preview;
			button(g, say("versions.use_it"), panel.x() + 6, y, w, 16, true, true, () -> {
				act("look:" + GunLooks.MODEL, list.isEmpty() || list.get(0).model.equals(pick) ? "" : pick);
				preview = null;
			});
			button(g, say("versions.back"), panel.x() + 10 + w, y, w, 16, false, true, () -> preview = null);
			y += 20;
		}
		mark(g, "gun.version", panel.right() - 17, y);
		y += 14;
		int n = 0;
		for (GunLooks.Version v : list) {
			n++;
			boolean inUse = v.model.equals(s.model), looking = v.model.equals(preview);
			int x = panel.x() + 6, w = panel.w() - 12, h = 24;
			boolean hover = over(x, y, w - 44, h);
			g.fill(x, y, x + w, y + h, looking ? 0xFF3A3012 : inUse ? 0xFF1F4A30 : hover ? 0xFF1B2230 : 0xFF10141B);
			g.outline(x, y, w, h, inUse ? PICK : looking ? AMBER : LINE);
			g.text(font, font.plainSubstrByWidth(n + ". " + v.name, w - 50), x + 4, y + 3, INK, false);
			g.text(font, font.plainSubstrByWidth(v.when.isEmpty() ? v.model : v.when + " · " + v.model, w - 50), x + 4, y + 13, DIM, false);
			if (seen(y, h)) hits.add(new Hit(x, y, w - 44, h, () -> {
				preview = v.model.equals(s.model) ? null : v.model;
				view.jump();
			}, null));
			button(g, say(inUse ? "versions.in_use" : "versions.use"), x + w - 42, y + 4, 38, 16, inUse, !inUse, () -> {
				act("look:" + GunLooks.MODEL, v == list.get(0) ? "" : v.model);
				preview = null;
			});
			y += h + 3;
		}
		return y;
	}

	private int audit(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.audit"), y);
		y = words(g, say("audit.words"), y, GREY);
		List<String[]> facts = auditFacts();
		for (String[] f : facts) y = fact(g, Component.literal(f[0]), f[1], y);
		y += 4;
		int w = (panel.w() - 26) / 2;
		button(g, say("audit.viewer"), panel.x() + 6, y, w, 16, false, true, () -> minecraft.setScreenAndShow(new ModelViewScreen(List.of(Subject.hand(stack)))));
		button(g, say("audit.copy"), panel.x() + 10 + w, y, w, 16, false, true, () -> {
			StringBuilder sb = new StringBuilder();
			for (String[] f : facts) sb.append(f[0]).append(": ").append(f[1]).append('\n');
			minecraft.keyboardHandler.setClipboard(sb.toString());
			status = say("copied").getString();
		});
		mark(g, "item.audit", panel.right() - 17, y + 2);
		return y + 20;
	}

	/** What the model is made of: for J to check a version before he keeps it. */
	private List<String[]> auditFacts() {
		List<String[]> out = new ArrayList<>();
		out.add(new String[] {"Item", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()});
		GunSpec s = gun();
		if (s == null) {
			out.add(new String[] {"Model", "the game's item model"});
			return out;
		}
		TexModel m = GunModels.of(s).model();
		int meshes = 0, tris = 0;
		for (int i = 0; i < m.rig.n; i++) if (m.rig.meshOf[i] >= 0) {
			meshes++;
			tris += m.rig.mesh[m.rig.meshOf[i]].idx().length / 3;
		}
		float[] b = m.bounds();
		out.add(new String[] {"Model", m.id});
		out.add(new String[] {"Nodes / parts", m.rig.n + " / " + meshes});
		out.add(new String[] {"Triangles", Integer.toString(tris)});
		out.add(new String[] {"Size (mm)", String.format(Locale.ROOT, "%.0f x %.0f x %.0f", (b[3] - b[0]) * 1000, (b[4] - b[1]) * 1000, (b[5] - b[2]) * 1000)});
		StringBuilder clips = new StringBuilder();
		for (String c : new String[] {"g_idle", "g_fire", "g_fire_last", "g_dry", "g_reload", "g_reload_empty", "g_inspect"}) {
			float len = m.seconds(c);
			if (len > 0) clips.append(clips.isEmpty() ? "" : ", ").append(c.substring(2)).append(String.format(Locale.ROOT, " %.2fs", len));
		}
		out.add(new String[] {"Clips", clips.isEmpty() ? "none" : clips.toString()});
		out.add(new String[] {"Glow picture", m.glow == null ? "no" : "yes"});
		GunLooks.Version v = GunLooks.version(s.id, s.model);
		if (v != null && !v.from.isEmpty()) out.add(new String[] {"From", v.from});
		return out;
	}

	private int draw(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.draw"), y);
		y = words(g, say("draw.words"), y, GREY);
		button(g, say("draw.go"), panel.x() + 6, y, panel.w() - 26, 18, false, true, () -> {
			GunSpec s = GunClient.spec(stack);
			GunLooks.Version v = s == null ? null : GunLooks.version(s.id, s.model);
			noteAbout = " · B lab: " + stack.getHoverName().getString() + (v == null ? "" : " (" + v.name + ")") + ", " + say("group." + group.id).getString() + (paused ? ", paused" : "");
			onClose();
			MarkupScreen.open(minecraft, true);
		});
		mark(g, "item.note", panel.right() - 17, y + 3);
		y += 24;
		return words(g, say("draw.f7"), y, DIM);
	}

	private int marks(GuiGraphicsExtractor g, int y) {
		y = heading(g, say("group.marks"), y);
		y = words(g, say("marks.words"), y, GREY);
		int player = 0, dev = 0;
		for (String m : LabMarks.copy().values()) if (m.equals(LabMarks.PLAYER)) player++;
		else if (m.equals(LabMarks.DEV)) dev++;
		y = words(g, say("marks.count", player, dev, SETTINGS.size() - player - dev), y, INK);
		Group last = null;
		for (Map.Entry<String, Group> e : SETTINGS.entrySet()) {
			if (!groups().contains(e.getValue())) continue;
			if (e.getValue() != last) {
				last = e.getValue();
				icon(g, last, panel.x() + 6, y + 2, GREEN);
				g.text(font, say("group." + last.id), panel.x() + 18, y + 3, INK, false);
				y += 13;
			}
			g.text(font, font.plainSubstrByWidth(say("set." + e.getKey()).getString(), panel.w() - 40), panel.x() + 14, y + 2, GREY, false);
			mark(g, e.getKey(), panel.right() - 17, y);
			y += 13;
		}
		y += 4;
		button(g, say("marks.copy"), panel.x() + 6, y, panel.w() - 12, 16, false, true, () -> {
			minecraft.keyboardHandler.setClipboard(LabMarks.asText());
			status = say("copied").getString();
		});
		y += 20;
		return words(g, say("marks.icons"), y, DIM);
	}

	/* ---------------- input ---------------- */

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		double mx = event.x(), my = event.y();
		if (event.button() == 0) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (!h.has(mx, my)) continue;
				if (h.slide() != null) {
					dragging = h;
					h.slide().accept(mx);
				} else h.click().run();
				return true;
			}
		}
		if (center.has(mx, my)) {
			turning = true;
			return true;
		}
		return super.mouseClicked(event, twice);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null) {
			dragging.slide().accept(event.x());
			return true;
		}
		if (turning) {
			view.spins = false;
			swaying = false;
			view.yaw += (float) dx * 0.9f;
			view.pitch = Mth.clamp(view.pitch + (float) dy * 0.7f, -85, 85);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean was = turning || dragging != null;
		turning = false;
		dragging = null;
		return super.mouseReleased(event) || was;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (panel.has(x, y)) {
			int max = Math.max(0, panelHigh - panel.h());
			SCROLL.put(group, Mth.clamp(SCROLL.getOrDefault(group, 0) - (int) Math.signum(sy) * 18, 0, max));
			return true;
		}
		if (center.has(x, y)) {
			view.toward = Mth.clamp(view.toward * (float) Math.pow(1.15, sy), 0.4f, 6);
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// B shuts it again; up and down walk the groups.
		KeyMapping b = com.sparky.lanternring.client.gunbench.BenchClient.openKey();
		if (b != null && b.matches(event) && event.key() != InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (event.key() == InputConstants.KEY_SPACE) {
			togglePause();
			return true;
		}
		List<Group> gs = groups();
		if (event.key() == InputConstants.KEY_DOWN || event.key() == InputConstants.KEY_UP) {
			int at = gs.indexOf(group);
			group = lastGroup = gs.get(Math.floorMod(at + (event.key() == InputConstants.KEY_DOWN ? 1 : -1), gs.size()));
			return true;
		}
		return super.keyPressed(event);
	}

	/** Space or the Pause key: the gun holds still where it is; again and it goes on from there. */
	private void togglePause() {
		long now = System.nanoTime();
		if (paused) clipAt += now - pausedAt;
		else pausedAt = now;
		paused = !paused;
		if (paused) view.spins = false;
	}

	public boolean paused() {
		return paused;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/* ---------------- for tests ---------------- */

	public Group group() {
		return group;
	}

	public void show(Group g) {
		group = lastGroup = g;
	}

	public void preview(String model) {
		preview = model;
		view.jump();
	}

	public List<Group> shownGroups() {
		return groups();
	}

	public void turn(float yaw, float pitch) {
		view.spins = false;
		view.yaw = yaw;
		view.pitch = pitch;
	}
}
