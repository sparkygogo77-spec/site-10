package com.sparky.lanternring.client.toolkit;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.FallingTree;
import com.sparky.lanternring.toolkit.ToolFx;
import com.sparky.lanternring.toolkit.Toolkit;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 🪚 TOOLKIT, client: renderers, the tool moments everyone sees, the engine sounds and the feel of each moment. */
public final class ToolkitClient {
	private static final Set<Integer> LANDED = new HashSet<>();

	private ToolkitClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Toolkit.FALLING_TREE, FallingTreeRenderer::new);
		EntityRendererRegistry.register(Toolkit.THROWN_AXE, ThrownAxeRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(ToolFx.Payload.TYPE, (m, ctx) -> {
			Minecraft mc = ctx.client();
			if (mc.level == null) return;
			ToolFx.SEEN.put(m.entity(), new ToolFx.Moment(m.kind(), mc.level.getGameTime(), m.ticks(), new Vec3(m.x(), m.y(), m.z())));
			if (mc.player == null || m.entity() != mc.player.getId()) return;
			Vec3 at = new Vec3(m.x(), m.y(), m.z());
			switch (m.kind()) {
				case ToolFx.AXE_STICK, ToolFx.AXE_STICK_BODY -> Feel.post("axe_chop", 1f, at);
				case ToolFx.AXE_PULL -> Feel.post("axe_pull", 0.8f);
				case ToolFx.AXE_SWING -> Feel.post("axe_throw", 1f);
				case ToolFx.SAW_PULL -> Feel.post("saw_pull", 1f);
				case ToolFx.SAW_START -> Feel.post("saw_start", 1f);
				case ToolFx.SAW_KICK -> Feel.post(mc.player.getMainHandItem().getItem() instanceof ChainsawItem
						&& ChainsawItem.state(mc.player.getMainHandItem()) == ChainsawItem.CUT_FLESH ? "saw_bite" : "saw_kick", 1f, at);
				default -> {
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			ChainsawSounds.tick(mc);
			trees(mc);
		});
		ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
			if (stack.getItem() instanceof ChainsawItem) lines.add(1, ChainsawItem.fuelLine(stack));
		});
	}

	/** A tree landing near you shakes the ground under you, more the closer and bigger it is. */
	private static void trees(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			LANDED.clear();
			return;
		}
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof FallingTree t) || LANDED.contains(e.getId())) continue;
			if (t.age(0) < t.fallTicks()) continue;
			LANDED.add(e.getId());
			double d = mc.player.position().distanceTo(t.position());
			float k = (float) Math.max(0, 1 - d / 28) * Math.min(1.2f, 0.4f + t.pieces().size() / 120f);
			if (k > 0.02f) Feel.post("tree_fall", k, t.position());
		}
		if (LANDED.size() > 64) LANDED.clear();
	}
}
