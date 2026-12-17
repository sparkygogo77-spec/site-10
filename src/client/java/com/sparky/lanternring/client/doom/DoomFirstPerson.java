package com.sparky.lanternring.client.doom;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** 🎭 DOOMGAME: in first person, your own arm in the suit's sleeve and steel gauntlet (called after vanilla's hand). */
public final class DoomFirstPerson {
	/** Its own model, so the third-person suits drawn this frame never move these arms. */
	private static DoomSuitModel model;

	private DoomFirstPerson() {
	}

	public static void arm(PoseStack stack, SubmitNodeCollector collector, int light, ModelPart arm, boolean right) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || DoomClient.spread(mc.player.getId(), 0) < 0.34f) return;
		if (model == null) model = new DoomSuitModel(DoomSuitModel.create().bakeRoot());
		ModelPart suit = right ? model.rightArm : model.leftArm;
		suit.x = arm.x;
		suit.y = arm.y;
		suit.z = arm.z;
		suit.xRot = arm.xRot;
		suit.yRot = arm.yRot;
		suit.zRot = arm.zRot;
		suit.xScale = suit.yScale = suit.zScale = 1f;
		suit.visible = true;
		for (String c : new String[] {"right_sleeve", "left_sleeve"}) if (suit.hasChild(c)) suit.getChild(c).visible = true;
		collector.submitModelPart(suit, stack, RenderTypes.entityCutout(DoomSuitModel.texture()), light, OverlayTexture.NO_OVERLAY, null);
	}
}
