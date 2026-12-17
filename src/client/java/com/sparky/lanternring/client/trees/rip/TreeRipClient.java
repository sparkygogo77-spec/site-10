package com.sparky.lanternring.client.trees.rip;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.client.input.aimzones.AimZonesClient;
import com.sparky.lanternring.input.aimzones.AimZones;
import com.sparky.lanternring.trees.rip.Reactions;
import com.sparky.lanternring.trees.rip.RipNet;
import com.sparky.lanternring.trees.rip.RipTuning;
import com.sparky.lanternring.trees.rip.RippedTree;
import com.sparky.lanternring.trees.rip.TreeRip;
import com.sparky.lanternring.trees.rip.TreeRoots;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP, client: the renderer; the two buttons (the use button on a tree in his tree zone rips it, the attack button
 * throws or swings what he holds; the server decides); the moments everyone sees (arm poses, {@link RipPoses}); and how it
 * feels: a heave and a rumble on the rip, a kick and shake on the throw, a gust and a whoosh when one goes by him.
 */
public final class TreeRipClient {
	/** Whether this player may change the tree numbers (the server says). */
	public static boolean mayEdit;
	/** His own trees this tick: small ones held or rising, a dragged chunk, any at all. */
	public static int ownHeld, ownReady;
	public static boolean ownDragging;

	/** The last power moment of each player as this client heard it: entity id → (kind, game time, strength). */
	public record Moment(int kind, long at, float k) {
	}

	public static final Map<Integer, Moment> SEEN = new HashMap<>();
	/** Everyone holding trees this tick: player entity id → (small trees held, dragging 1/0). */
	public static final Map<Integer, int[]> HOLDERS = new HashMap<>();

	/** Ticks the use button has been down (counted before the game reads the keys), and whether this hold was the trees'. */
	private static int useTicks;
	private static boolean usedThisHold;

	private TreeRipClient() {
	}

	public static void register(KeyMapping.Category category) {
		EntityRendererRegistry.register(TreeRip.RIPPED_TREE, RippedTreeRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(RipNet.TuningSync.TYPE, (m, ctx) -> {
			RipTuning.read(m.json());
			mayEdit = m.mayEdit();
		});
		ClientPlayNetworking.registerGlobalReceiver(RipNet.Fx.TYPE, (m, ctx) -> fx(ctx.client(), m));
		ClientPlayNetworking.registerGlobalReceiver(Reactions.Felt.TYPE, (m, ctx) -> felt(ctx.client(), m));
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			RipTuning.resetAll();
			mayEdit = false;
			SEEN.clear();
		});
		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			if (mc.options.keyUse.isDown()) useTicks++;
			else {
				useTicks = 0;
				usedThisHold = false;
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(TreeRipClient::tick);
		AimZonesClient.register(category);
	}

	private static void tick(Minecraft mc) {
		ownHeld = ownReady = 0;
		ownDragging = false;
		HOLDERS.clear();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof RippedTree t) || t.ownerId() < 0) continue;
			int st = t.state();
			boolean bigOne = st == RippedTree.DRAGGED || (st == RippedTree.RISING && t.massive());
			if (bigOne || st == RippedTree.HELD || st == RippedTree.RISING) {
				int[] h = HOLDERS.computeIfAbsent(t.ownerId(), k -> new int[2]);
				if (bigOne) h[1] = 1;
				else h[0]++;
			}
			if (t.ownerId() != p.getId()) continue;
			if (st == RippedTree.DRAGGED || (st == RippedTree.RISING && t.massive())) ownDragging = true;
			else if (st == RippedTree.HELD || st == RippedTree.RISING) {
				ownHeld++;
				if (st == RippedTree.HELD) ownReady++;
			}
		}
		if (SEEN.size() > 64) SEEN.clear();
	}

	private static void send(int action) {
		if (ClientPlayNetworking.canSend(RipNet.Input.TYPE)) ClientPlayNetworking.send(new RipNet.Input(action));
	}

	/** Ground he might look at beside a tree (never a door, chest or the like: those keep their own use). */
	private static boolean ground(BlockState s) {
		return TreeRoots.soil(s) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES);
	}

	/** The use button pressed (MinecraftMixin.startUseItem): true when it was the trees' (vanilla then does nothing). */
	public static boolean use(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gui.screen() != null || !RipTuning.POWER.on() || !ClientPlayNetworking.canSend(RipNet.Input.TYPE)) return false;
		// One action a press: the use button held repeats this every few ticks.
		if (usedThisHold && useTicks > 1) return true;
		if (ownDragging) {
			usedThisHold = true;
			send(RipNet.Input.RIP);
			return true;
		}
		if (!TreeRip.canUse(p)) return false;
		HitResult h = mc.hitResult;
		if (h != null && h.getType() == HitResult.Type.ENTITY) return false;
		if (h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK && !ground(mc.level.getBlockState(b.getBlockPos()))) return false;
		AimZones.Target t = AimZones.resolve(p);
		if (t.kind() == AimZones.Kind.TREE) {
			usedThisHold = true;
			send(RipNet.Input.RIP);
			return true;
		}
		if (p.isShiftKeyDown() && ownHeld > 0) {
			usedThisHold = true;
			send(RipNet.Input.RIP);
			return true;
		}
		return false;
	}

	/** The attack button pressed (MinecraftMixin.startAttack): with trees held it throws (or swings), never punches. */
	public static boolean attack(Minecraft mc) {
		if (mc.player == null || mc.gui.screen() != null || !RipTuning.POWER.on()) return false;
		if (ownReady > 0 || ownDragging) {
			send(RipNet.Input.THROW);
			return true;
		}
		return ownHeld > 0;
	}

	/** No mining while he holds trees. */
	public static boolean ownsLeftClick(Minecraft mc) {
		return mc.player != null && (ownHeld > 0 || ownDragging);
	}

	private static void fx(Minecraft mc, RipNet.Fx m) {
		if (mc.level == null) return;
		SEEN.put(m.entity(), new Moment(m.kind(), mc.level.getGameTime(), m.strength()));
		if (mc.player == null || m.entity() != mc.player.getId()) return;
		Vec3 at = new Vec3(m.x(), m.y(), m.z());
		switch (m.kind()) {
			case RipNet.Fx.RIP -> Feel.post("tree_rip", Math.min(1.5f, m.strength()), at);
			case RipNet.Fx.THROW -> Feel.post("tree_throw", m.strength());
			case RipNet.Fx.SWING -> Feel.post("tree_swing", m.strength());
			case RipNet.Fx.PIERCE -> Feel.post("tree_pierce", m.strength(), at);
			case RipNet.Fx.STICK, RipNet.Fx.SPLINTER -> {
				double d = mc.player.position().distanceTo(at);
				float k = (float) Math.max(0, 1 - d / 30) * m.strength();
				if (k > 0.03f) Feel.post("tree_stick", k, at);
			}
			case RipNet.Fx.DROP -> Feel.post("tree_fall", 0.6f, at);
			default -> {
			}
		}
	}

	/** The reaction system tells him what he felt: a gust going by (camera shove, roll away from the line, a whoosh) or a landing. */
	private static void felt(Minecraft mc, Reactions.Felt m) {
		if (mc.player == null) return;
		Vec3 at = new Vec3(m.x(), m.y(), m.z());
		if (m.kind() == Reactions.GUST) {
			Feel.post("tree_gust", Math.min(1.5f, m.strength()), at);
			RandomSource r = RandomSource.create();
			mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS,
					Math.min(1.4f, 0.35f + m.strength()), 0.55f + r.nextFloat() * 0.15f, r, at.x, at.y, at.z));
			mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS, Math.min(1.2f, 0.3f + m.strength()), 0.5f, r, at.x, at.y, at.z));
		} else if (m.kind() == Reactions.IMPACT) Feel.post("tree_fall", Math.min(1.2f, m.strength()), at);
	}
}
