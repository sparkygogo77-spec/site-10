package com.sparky.lanternring.client.sea;

import com.sparky.lanternring.sea.DiveLight;
import com.sparky.lanternring.sea.SeaCreature;
import com.sparky.lanternring.sea.SeaKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Light that swims: the lamp you carry and the few nearest glowing animals light the water and rock round them. Each is an
 * invisible light block in your own client's world only, put in still water and taken away as it moves on; the server never
 * sees one.
 */
public final class SeaLights {
	private static final int MOST = 6;
	private static final Map<BlockPos, Integer> placed = new HashMap<>();
	private static ClientLevel in;

	private SeaLights() {
	}

	public static void tick(Minecraft mc) {
		if (mc.level != in) {
			placed.clear();
			in = mc.level;
		}
		if (mc.level == null || mc.player == null || mc.level.getGameTime() % 2 != 0) return;
		Map<BlockPos, Integer> want = new HashMap<>();
		List<Entity> sources = new ArrayList<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e.distanceToSqr(mc.player) > 44 * 44 || e.isSpectator()) continue;
			if (e instanceof SeaCreature c ? c.kind.glow() > 0 && c.isAlive() : e instanceof Player p && p.isInWater() && DiveLight.level(p) > 0) sources.add(e);
		}
		sources.sort(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)));
		for (Entity e : sources.subList(0, Math.min(MOST, sources.size()))) {
			int level = e instanceof SeaCreature c ? c.kind.glow() : DiveLight.level((Player) e);
			BlockPos at = BlockPos.containing(e instanceof SeaCreature c && c.kind == SeaKind.ANGLER ? e.getEyePosition().add(e.getLookAngle().scale(1.4)).add(0, 0.7, 0) : e.getBoundingBox().getCenter());
			if (e == mc.player) at = BlockPos.containing(e.getEyePosition());
			BlockState there = mc.level.getBlockState(at);
			if (there.is(Blocks.WATER) && there.getFluidState().isSource() || placed.containsKey(at) && there.is(Blocks.LIGHT)) want.merge(at, level, Math::max);
		}
		for (Iterator<Map.Entry<BlockPos, Integer>> it = placed.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<BlockPos, Integer> old = it.next();
			if (old.getValue().equals(want.get(old.getKey()))) continue;
			if (mc.level.getBlockState(old.getKey()).is(Blocks.LIGHT) && !want.containsKey(old.getKey())) mc.level.setBlock(old.getKey(), Blocks.WATER.defaultBlockState(), 3);
			it.remove();
		}
		want.forEach((p, l) -> {
			if (placed.put(p, l) == null) mc.level.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, l).setValue(LightBlock.WATERLOGGED, true), 3);
		});
	}
}
