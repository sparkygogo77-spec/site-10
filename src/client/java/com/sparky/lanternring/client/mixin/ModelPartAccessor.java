package com.sparky.lanternring.client.mixin;

import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 🩸 BULLETWOUND: a model part's own boxes, to cut them up where bullets went (client wound/Cut). */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> lanternring$cubes();

	@Accessor("children")
	java.util.Map<String, ModelPart> lanternring$children();
}
