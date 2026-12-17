package com.sparky.lanternring.client.doom;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.TakePoses;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * 🎭 DOOMGAME: Doom's suit as a blocky textured model worn over the player (J's mask A Calm with B's cheek plates, the
 * green hood, steel armour and gauntlets, the red cape with its gold edge; tools/doom_textures.py draws the texture).
 * A player model a little bigger than the skin, a hood a size up from the head, a cape off the back. It takes the
 * player's pose (all the mod's poses included) and then the spread: from the mask out over hood, body, arms, legs and
 * cape as the suit forms, and back the other way as it runs into the mask.
 */
public class DoomSuitModel extends PlayerModel {
	public static final Identifier TEXTURE = LanternRing.id("textures/entity/doom/suit.png");
	private static final Identifier[] LOOKS = new Identifier[7], GLOWS = new Identifier[7];

	/** The suit look the server has set (0 the one he wears now; 1-6 the looks J rates, A-F). */
	public static Identifier texture() {
		int n = com.sparky.lanternring.doom.DoomTuning.STYLE.i();
		if (n <= 0 || n > 6) return TEXTURE;
		if (LOOKS[n] == null) LOOKS[n] = LanternRing.id("textures/entity/doom/suit_" + n + ".png");
		return LOOKS[n];
	}

	/** The lit parts of that look: the eyes, and the cores on the steel ones. */
	public static Identifier glow() {
		int n = com.sparky.lanternring.doom.DoomTuning.STYLE.i();
		if (n <= 0 || n > 6) return DoomSuitLayer.GLOW;
		if (GLOWS[n] == null) GLOWS[n] = LanternRing.id("textures/entity/doom/suit_glow_" + n + ".png");
		return GLOWS[n];
	}
	final ModelPart hood, cape;

	public DoomSuitModel(ModelPart root) {
		super(root, false);
		this.hood = root.getChild("head").getChild("doom_hood");
		this.cape = root.getChild("body").getChild("doom_cape");
	}

	public static LayerDefinition create() {
		MeshDefinition mesh = PlayerModel.createMesh(new CubeDeformation(0.32f), false);
		PartDefinition root = mesh.getRoot();
		root.getChild("head").addOrReplaceChild("doom_hood", CubeListBuilder.create().texOffs(64, 24).addBox(-5f, -9.3f, -4.6f, 10, 10, 10, new CubeDeformation(0.05f)),
				PartPose.ZERO);
		root.getChild("body").addOrReplaceChild("doom_cape", CubeListBuilder.create().texOffs(64, 0).addBox(-6f, 0f, 0f, 12, 20, 1),
				PartPose.offset(0f, 0.2f, 2.45f));
		// The mod's knees, so a charge take's kneel bends the suit's legs too.
		TakePoses.addKnees(mesh);
		return LayerDefinition.create(mesh, 128, 64);
	}

	@Override
	public void setupAnim(AvatarRenderState state) {
		super.setupAnim(state);
		float p = DoomClient.spread(state.id, state.ageInTicks);
		// The cape swings back with speed and settles, and lifts when he falls or flies.
		float walk = Math.min(1f, state.walkAnimationSpeed * 1.4f);
		cape.xRot = 0.08f + walk * 0.55f + Mth.sin(state.ageInTicks * 0.09f) * 0.04f + (state.fallFlyingTimeInTicks > 0 ? 1.0f : 0f);
		cape.zRot = Mth.sin(state.ageInTicks * 0.06f) * 0.03f;
		show(head, p, 0.00f);
		show(hood, p, 0.10f);
		show(body, p, 0.20f);
		show(jacket, p, 0.26f);
		show(rightArm, p, 0.34f);
		show(leftArm, p, 0.34f);
		show(rightSleeve, p, 0.40f);
		show(leftSleeve, p, 0.40f);
		show(rightLeg, p, 0.52f);
		show(leftLeg, p, 0.52f);
		show(rightPants, p, 0.58f);
		show(leftPants, p, 0.58f);
		show(cape, p, 0.72f);
		hat.visible = false;
	}

	/** A part grows in from 70 % as the green front passes it (over a fifth of the spread). */
	private static void show(ModelPart part, float p, float at) {
		float k = Mth.clamp((p - at) / 0.2f, 0f, 1f);
		part.visible = k > 0f;
		float s = 0.7f + 0.3f * k * k * (3 - 2 * k);
		part.xScale = s;
		part.yScale = s;
		part.zScale = s;
	}
}
