package com.sparky.lanternring.client.gunplay;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.mixin.SpecialModelRenderersAccessor;
import com.sparky.lanternring.client.zombies.TexModel;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 🎯 GUNPLAY: one of the blocky .ktm models as an item (the grenades): its middle in the middle of the item, {@code size} times
 * its real size; models/item/&lt;id&gt;.json turns and sizes it for each place. In an item file:
 * {@code {"type": "lanternring:ktm", "model": "nade_frag", "size": 6}}.
 */
public record KtmItemRenderer(String model, float size) implements SpecialModelRenderer<Void> {
	public record Unbaked(String model, float size) implements SpecialModelRenderer.Unbaked<Void> {
		public static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Codec.STRING.fieldOf("model").forGetter(Unbaked::model),
				Codec.FLOAT.optionalFieldOf("size", 1f).forGetter(Unbaked::size)).apply(i, Unbaked::new));

		@Override
		public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
			return new KtmItemRenderer(model, size);
		}

		@Override
		public MapCodec<Unbaked> type() {
			return CODEC;
		}
	}

	static void register() {
		SpecialModelRenderersAccessor.lanternring$types().put(LanternRing.id("ktm"), Unbaked.CODEC);
	}

	@Override
	public Void extractArgument(ItemStack stack) {
		return null;
	}

	@Override
	public void submit(Void v, PoseStack stack, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
		TexModel m = TexModel.get(model);
		float[] b = m.bounds();
		stack.pushPose();
		stack.translate(0.5f, 0.5f, 0.5f);
		stack.scale(size, size, size);
		stack.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
		m.submit(stack, collector, null, light, overlay, 0xFFFFFFFF);
		stack.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> out) {
		float h = 0.1f * size;
		for (int i = 0; i < 8; i++) out.accept(new Vector3f(0.5f + (i % 2 == 0 ? -h : h), 0.5f + (i / 2 % 2 == 0 ? -h : h), 0.5f + (i < 4 ? -h : h)));
	}
}
