package com.sparky.lanternring.client.wound;

import java.util.List;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Matrix4f;

/**
 * 🩹 WOUNDSALL: a renderer that draws a body of its own (not one of the game's models) and can say where its parts are, so
 * bullets find them and holes stay on them.
 */
public interface Carved {
	/**
	 * One part: its name, its skin in its own space, and where that space is now. The body stands at 0, faces -z, right is +x.
	 * {@code at} is already posed. The {@code key} is the same every time, so what was worked out for it is kept.
	 */
	record Placed(Object key, String name, Cut.Skin skin, Matrix4f at) {
	}

	List<Placed> placed(EntityRenderState state);
}
