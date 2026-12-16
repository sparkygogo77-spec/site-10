package com.sparky.lanternring.trees.rip;

import com.sparky.lanternring.toolkit.TreeFell;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP (brief item 4: "cut or blasted trees topple"): a blast that takes a piece out of a trunk knocks the rest of the
 * tree over, away from the blast, as 🪚 TOOLKIT's falling tree (its top falls with its swing, crashes through leaves, breaks
 * into drops; its landing sends animals running through {@link Reactions}). Called by the explosion once its blocks are gone.
 */
public final class TreeBlast {
	private TreeBlast() {
	}

	public static void blasted(ServerLevel level, Vec3 center, List<BlockPos> blown) {
		if (!RipTuning.BLAST_FELLS.on() || blown.isEmpty()) return;
		int max = RipTuning.BLAST_MAX.i(), felled = 0;
		Set<BlockPos> tried = new HashSet<>();
		for (BlockPos b : blown) {
			if (felled >= max) return;
			if (!level.getBlockState(b).isAir()) continue;
			BlockPos up = b.above();
			if (!tried.add(up) || !TreeFell.isLog(level, up)) continue;
			Vec3 way = Vec3.atCenterOf(up).subtract(center);
			if (TreeFell.find(level, up) == null) continue;
			if (TreeFell.fell(level, up, new Vec3(way.x, 0, way.z), null, ItemStack.EMPTY) != null) felled++;
		}
	}
}
