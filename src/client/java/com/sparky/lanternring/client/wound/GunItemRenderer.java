package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.gunbench.GunDraw;
import com.sparky.lanternring.client.mixin.SpecialModelRenderersAccessor;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 🩸 BULLETWOUND: a gun as an item, wherever the game draws one (in other people's hands, on the ground, in a slot): J's model
 * with the clip it is playing. It stands on its grip in the middle of the item, barrel ahead (-z); models/item/gun_*.json turn
 * and size it for each place.
 */
public record GunItemRenderer(String gun) implements SpecialModelRenderer<GunItemRenderer.Held> {
	/** What the stack says: the clip it plays and whether a round is left. */
	public record Held(GunAnim anim, int rounds, GunBuild build) {
	}

	/** In an item file: {@code {"type": "lanternring:gun", "gun": "pistol_1911"}}. */
	public record Unbaked(String gun) implements SpecialModelRenderer.Unbaked<Held> {
		public static final MapCodec<Unbaked> CODEC = Codec.STRING.fieldOf("gun").xmap(Unbaked::new, Unbaked::gun);

		@Override
		public SpecialModelRenderer<Held> bake(SpecialModelRenderer.BakingContext context) {
			return new GunItemRenderer(gun);
		}

		@Override
		public MapCodec<Unbaked> type() {
			return CODEC;
		}
	}

	/** Before any item model is read. */
	static void register() {
		SpecialModelRenderersAccessor.lanternring$types().put(LanternRing.id("gun"), Unbaked.CODEC);
	}

	@Override
	public Held extractArgument(ItemStack stack) {
		return new Held(GunModels.anim(stack), GunModels.rounds(stack), GunBuild.of(stack));
	}

	@Override
	public void submit(Held held, PoseStack stack, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
		if (Guns.byId(gun) == null) return;
		GunBuild build = held == null ? GunBuild.NONE : held.build;
		GunSpec s = GunTuner.of(Guns.byId(gun), build, HitClient.settings);
		GunModels.Places g = GunModels.of(s);
		stack.pushPose();
		stack.translate(0.5f, 0.5f, 0.5f);
		stack.rotateDegrees(Axis.YP, 90);
		stack.translate(-g.grip().x, -g.grip().y, 0);
		GunDraw.submit(stack, collector, s, build, GunModels.play(g.model(), held == null ? GunAnim.NONE : held.anim, held == null ? 1 : held.rounds), false, null, light, overlay);
		stack.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> out) {
		GunSpec s = Guns.byId(gun);
		if (s == null) return;
		GunModels.Places g = GunModels.of(s);
		for (int i = 0; i < 8; i++) out.accept(new Vector3f(0.5f + (i % 2 == 0 ? -0.04f : 0.04f), 0.5f + (i / 2 % 2 == 0 ? -0.12f : g.sights() - g.grip().y), 0.5f - ((i < 4 ? g.back() : g.muzzle()) - g.grip().x)));
	}
}
