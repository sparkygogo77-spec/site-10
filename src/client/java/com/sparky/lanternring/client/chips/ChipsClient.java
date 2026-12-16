package com.sparky.lanternring.client.chips;

import com.sparky.lanternring.chips.Chips;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** 🧱 CHIPFALL, client: draws falling pieces of cut blocks and the chunks big cuts throw. */
public final class ChipsClient {
	private ChipsClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Chips.FALLING_PIECE, PieceRenderer::new);
		EntityRendererRegistry.register(Chips.CHUNK, ChunkRenderer::new);
	}

	/** The block's tint where it is now (grass, leaves), or -1. */
	static int tint(BlockState real, BlockPos at) {
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.level instanceof ClientLevel cl)) return -1;
		var src = mc.getBlockColors().getTintSource(real, 0);
		return src == null ? -1 : src.colorInWorld(real, cl, at);
	}
}
