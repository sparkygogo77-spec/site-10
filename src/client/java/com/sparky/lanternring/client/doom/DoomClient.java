package com.sparky.lanternring.client.doom;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.ShiftKey;
import com.sparky.lanternring.doom.Doom;
import com.sparky.lanternring.doom.DoomNet;
import com.sparky.lanternring.doom.DoomTuning;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * 🎭 DOOMGAME, the client: the mask key (Z; with Shift: the next power), Shift + hold the use button with an empty
 * hand to cast, the Doom page (O). It keeps what the server says about every player's suit and casts, and the suit
 * model, the beams, runes and lightning, the poses and the boss are drawn from that.
 */
public final class DoomClient {
	private record Suit(boolean on, long since) {
	}

	private static final Map<Integer, Suit> SUITS = new HashMap<>();
	private static final Map<Integer, Integer> POWERS = new HashMap<>();
	private static KeyMapping maskKey, pageKey;
	private static boolean mayEdit;
	/** What this client last told the server: RELEASE, PRESS (the chosen power) or BEAM (the right click). */
	private static int casting = DoomNet.Input.RELEASE;

	private DoomClient() {
	}

	public static void register(KeyMapping.Category category) {
		maskKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.doom_mask", InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, category));
		pageKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.doom_page", InputConstants.Type.KEYBOARD, InputConstants.KEY_O, category));
		ClientPlayNetworking.registerGlobalReceiver(DoomNet.Suit.TYPE, (p, ctx) -> {
			Suit had = SUITS.get(p.entity());
			if (had == null || had.on != p.on()) SUITS.put(p.entity(), new Suit(p.on(), p.since()));
			POWERS.put(p.entity(), p.power());
		});
		ClientPlayNetworking.registerGlobalReceiver(DoomNet.TuningSync.TYPE, (p, ctx) -> {
			DoomTuning.read(p.json());
			mayEdit = p.mayEdit();
		});
		ClientPlayNetworking.registerGlobalReceiver(DoomNet.Cast.TYPE, (p, ctx) -> DoomFx.cast(p));
		ClientPlayNetworking.registerGlobalReceiver(DoomNet.Fx.TYPE, (p, ctx) -> DoomFx.fx(p));
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			SUITS.clear();
			POWERS.clear();
			DoomFx.clear();
			casting = DoomNet.Input.RELEASE;
			// Back to this PC's own saved numbers.
			DoomTuning.resetAll();
			DoomTuning.load();
		});
		ClientTickEvents.END_CLIENT_TICK.register(DoomClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(DoomFx::render);
		EntityRendererRegistry.register(Doom.BOSS, DoomBossRenderer::new);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				@SuppressWarnings("unchecked")
				RenderLayerParent<AvatarRenderState, PlayerModel> parent = (RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) avatar;
				helper.register(new DoomSuitLayer(parent));
			}
		});
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) return;
		while (maskKey.consumeClick()) {
			boolean next = ShiftKey.local.getAsBoolean() || p.isShiftKeyDown();
			send(next ? DoomNet.Input.NEXT : DoomNet.Input.MASK);
		}
		while (pageKey.consumeClick()) mc.setScreenAndShow(new DoomScreen());
		// Flying on the thrusters, Shift is "down": the use button alone casts, so he hovers and uses his magic.
		boolean held = mc.gui.screen() == null && ready(p) && mc.options.keyUse.isDown() && p.getMainHandItem().isEmpty();
		boolean want = held && (ShiftKey.local.getAsBoolean() || p.isShiftKeyDown() || p.getAbilities().flying);
		// J, 16 Dec: "maybe doom will have his own right click if theres mobs im looking at": the use button alone fires
		// his beam when a mob is in the aim, and it keeps firing while it is held.
		boolean beam = held && !want && (casting == DoomNet.Input.BEAM || mobInAim(mc, p));
		int now = want ? DoomNet.Input.PRESS : beam ? DoomNet.Input.BEAM : DoomNet.Input.RELEASE;
		if (now != casting) {
			casting = now;
			send(now);
		}
		DoomFx.tick(mc);
		DoomTumble.tick(mc);
	}

	/** A living mob within the beam's reach, inside the aim zone (degrees about the look), not behind a wall. */
	// TODO(TREERIP): use the shared aim-zone system once it is merged; this is a small local check until then.
	static boolean mobInAim(Minecraft mc, LocalPlayer p) {
		double zone = DoomTuning.AIM_ZONE.get();
		if (zone <= 0 || mc.level == null) return false;
		double range = DoomTuning.RANGE.get(), cos = Math.cos(Math.toRadians(zone));
		net.minecraft.world.phys.Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
		net.minecraft.world.phys.AABB box = p.getBoundingBox().expandTowards(look.scale(range)).inflate(range * Math.sin(Math.toRadians(zone)) + 1);
		for (net.minecraft.world.entity.Entity e : mc.level.getEntities(p, box, x -> x instanceof net.minecraft.world.entity.Mob m && m.isAlive())) {
			net.minecraft.world.phys.Vec3 c = e.getBoundingBox().getCenter(), to = c.subtract(eye);
			double d = to.length();
			if (d > range || d < 0.5 || to.dot(look) / d < cos) continue;
			if (mc.level.clip(new net.minecraft.world.level.ClipContext(eye, c, net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) continue;
			return true;
		}
		return false;
	}

	private static void send(int action) {
		if (ClientPlayNetworking.canSend(DoomNet.Input.TYPE)) ClientPlayNetworking.send(new DoomNet.Input(action, 0));
	}

	/** How far the suit has spread on an entity, 0 (none) to 1 (whole); running back to 0 once it is taken off. */
	public static float spread(int entity, float age) {
		Suit s = SUITS.get(entity);
		Minecraft mc = Minecraft.getInstance();
		if (s == null || mc.level == null) return 0f;
		float now = mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float f = Mth.clamp((now - s.since) / DoomTuning.SPREAD.ticks(), 0f, 1f);
		return s.on ? f : 1f - f;
	}

	public static boolean ready(LocalPlayer p) {
		return spread(p.getId(), 0) >= 1f && SUITS.get(p.getId()) != null && SUITS.get(p.getId()).on;
	}

	public static int power(int entity) {
		return POWERS.getOrDefault(entity, 0);
	}

	public static boolean mayEdit() {
		Minecraft mc = Minecraft.getInstance();
		return mayEdit || mc.hasSingleplayerServer();
	}

	/** Every entity this client has been told wears the suit (for the thrusters). */
	static java.util.List<Integer> suited() {
		java.util.List<Integer> out = new java.util.ArrayList<>();
		for (Map.Entry<Integer, Suit> e : SUITS.entrySet()) if (e.getValue().on) out.add(e.getKey());
		return out;
	}

	/** For the client game test: whether this client has been told an entity wears the suit. */
	public static boolean seesSuit(int entity) {
		Suit s = SUITS.get(entity);
		return s != null && s.on;
	}
}
