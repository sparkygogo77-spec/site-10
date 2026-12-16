package com.sparky.lanternring.client.corps;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.Hope;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.BeamChargeGlow;
import com.sparky.lanternring.client.CorpsTint;
import com.sparky.lanternring.client.HopeTint;
import com.sparky.lanternring.client.RingAuraLayer;
import com.sparky.lanternring.client.ShaderGlow;
import com.sparky.lanternring.client.carriage.CubeRig;
import com.sparky.lanternring.client.LabSettings;
import com.sparky.lanternring.client.RingModels;
import com.sparky.lanternring.client.RiggedBb;
import java.util.List;
import java.util.Set;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.corps.CorpsVillager;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Draws the Blue Lantern's villagers (Blue corps villagers, and the Villager Spark's builders while
 * they're still blue), all alike: the suit from J's reference sheet with its circuit lines and
 * emblems glowing, and a blue enchantment-like glint sliding over the whole villager. Both fly and build in ring poses. Other villagers keep the vanilla renderer
 * (EntityRenderDispatcherMixin picks this one only for blue ones).
 */
public class BlueVillagerRenderer extends HumanoidMobRenderer<Villager, BlueVillagerRenderer.State, BlueVillagerModel> {
	private static final Identifier GLOW = LanternRing.id("textures/entity/blue_villager_glow.png");
	/** Faces (tools/villager_faces.py): hopeful by default, focused while building, fierce in a fight, and a blink. */
	private static final Identifier[] FACES = faces("blue_villager");
	/** How much bigger than the body the glint shell is (just enough not to flicker against it), as RingAuraLayer. */
	private static final float GROW = 1.02f;
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int HOPE = 0, FOCUS = 1, FIERCE = 2, BLINK = 3;
	/** Ticks between blinks, and how long the eyes stay shut. */
	private static final int BLINK_EVERY = 97, BLINK_TICKS = 3;
	/** Slow-flight lean, in degrees at full forward speed (as FlightPoses leans a player). */
	private static final float LEAN = 20f, ROLL = 12f;
	/** Height of the turning point, so the body tips around its middle rather than its feet. */
	private static final float PIVOT = 0.95f;
	/** One model pixel in blocks, at this model's size. */
	private static final float PIXEL = 0.9375f / 16;

	@Nullable
	private static BlueVillagerRenderer instance;

	public static class State extends HumanoidRenderState {
		/** 0..1 how far into the flight pose, and into the building pose (arms out at the construct). */
		public float flying, building;
		/** Travel relative to the body, -1..1. */
		public float forward, side;
		/** Fighting: 0..1 how far the ring arm is raised, where it points (radians, body-relative), and the ring's flare as it fires. */
		public float aim, aimYaw, aimPitch, flash;
		/** Wearing its corps ring (drawn on the right hand). */
		public boolean ring;
		/** Blue, or Orange for a fallen Blue villager raised in the Orange Lantern's Horde. */
		public Corps corps = Corps.BLUE;
		/** What it's doing, as the cube rig's pose (null: a vanilla villager's blue twin, or riding a beast: vanilla's own poses). */
		public float @Nullable [][] pose;
		/** In bed or falling down dead: its head stops following things. */
		public boolean lying;
		/** Its job's clothes ("" for the plain suit), and whether the tool of its trade is in hand. */
		public String outfit = "";
		public boolean tool;
		/** Which face to wear (HOPE, FOCUS, FIERCE or BLINK). */
		public int face;
		/**
		 * Its job in a Blue Lantern rescue squad (NONE for a village's own). The hook for the squad's
		 * construct armour and weapons from the Blender session: until they land, squad members wear
		 * the same Blue suit as every Blue villager.
		 */
		public com.sparky.lanternring.corps.BlueSquad.Role squad = com.sparky.lanternring.corps.BlueSquad.Role.NONE;
	}

	public BlueVillagerRenderer(EntityRendererProvider.Context context) {
		super(context, new BlueVillagerModel(BlueVillagerModel.create(false).bakeRoot()),
				new BlueVillagerModel(BlueVillagerModel.create(true).bakeRoot()), 0.5f);
		addLayer(new Glow(this));
		addLayer(new Glint(this));
		addLayer(new Outfit(this));
		addLayer(new Ring(this));
		addLayer(new Armour(this));
		instance = this;
	}

	/** The renderer for this entity, if it's one of the Blue Lantern's villagers. */
	public static @Nullable BlueVillagerRenderer forEntity(Entity entity) {
		return instance != null && isBlue(entity) ? instance : null;
	}

	public static @Nullable BlueVillagerRenderer forState(Object state) {
		return state instanceof State ? instance : null;
	}

	public static boolean isBlue(Entity entity) {
		// The Blue villagers an Orange Lantern killed come back in its Horde wearing the suit, in orange.
		if (entity instanceof CorpsVillager cv) return cv.corps() == Corps.BLUE || cv.corps() == Corps.ORANGE && cv.suited();
		if (!(entity instanceof Villager)) return false;
		Hope.Mark mark = entity.getAttached(Hope.MARK);
		return mark != null && !mark.golem() && mark.blue(entity.level().getGameTime()) > 0;
	}

	private static Identifier[] faces(String name) {
		return new Identifier[] {LanternRing.id("textures/entity/" + name + ".png"), LanternRing.id("textures/entity/" + name + "_focus.png"),
				LanternRing.id("textures/entity/" + name + "_fierce.png"), LanternRing.id("textures/entity/" + name + "_blink.png")};
	}

	static float leanPitch(float forward) {
		return -LEAN * forward;
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return FACES[state.face];
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Villager entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		// The suit replaces the old all-over blue tint.
		((FabricRenderState) state).setData(HopeTint.KEY, 0f);
		if (entity instanceof CorpsVillager cv) {
			state.flying = cv.flyAnim(partialTick);
			state.building = cv.buildAnim(partialTick);
			state.forward = cv.leanForward(partialTick);
			state.side = cv.leanSide(partialTick);
			state.aim = cv.aimAnim(partialTick);
			state.aimYaw = cv.aimYaw();
			state.aimPitch = cv.aimPitch();
			state.flash = cv.flashAnim(partialTick);
			state.ring = cv.getMainHandItem().getItem() instanceof PowerRingItem;
			state.corps = cv.corps() == Corps.ORANGE ? Corps.ORANGE : Corps.BLUE;
			state.squad = cv.squadRole();
			boolean beast = cv.getVehicle() != null && !(cv.getVehicle() instanceof com.sparky.lanternring.carriage.HopeCarriage);
			CubeRig rig = CubeRig.get("bluevillager");
			state.pose = beast ? null : rig.pose(cv.moves, partialTick);
			state.lying = cv.moves.move.equals("sleep") || cv.moves.move.equals("death");
			state.outfit = state.squad == com.sparky.lanternring.corps.BlueSquad.Role.NONE ? com.sparky.lanternring.corps.VillagerMoves.outfit(cv) : "";
			state.tool = rig.showsTool(cv.moves.move);
		} else {
			state.corps = Corps.BLUE;
			state.flying = state.building = state.forward = state.side = 0;
			state.aim = state.flash = 0;
			state.ring = false;
			state.pose = null;
			state.lying = state.tool = false;
			state.outfit = "";
			state.squad = com.sparky.lanternring.corps.BlueSquad.Role.NONE;
		}
		// Each villager blinks on its own beat; otherwise fierce while it fights, focused while it builds.
		long t = entity.tickCount + entity.getId() * 31L;
		if (entity.isSleeping() || entity.deathTime > 8) state.face = BLINK;
		else if (t % BLINK_EVERY < BLINK_TICKS && state.aim < 0.3f) state.face = BLINK;
		else if (state.aim > 0.3f) state.face = FIERCE;
		else if (state.building > 0.3f || state.tool) state.face = FOCUS;
		else state.face = HOPE;
	}

	@Override
	protected void setupRotations(State state, PoseStack poseStack, float bodyRot, float scale) {
		super.setupRotations(state, poseStack, bodyRot, scale);
		if (state.pose != null) {
			// The whole body's own move (sinking to its knees, lying down), about its feet.
			float[] root = state.pose[0];
			poseStack.translate(root[3] * PIXEL, root[4] * PIXEL, root[5] * PIXEL);
			poseStack.rotate(CubeRig.turn(root));
		} else if (state.deathTime > 0) {
			poseStack.rotateDegrees(Axis.ZP, Math.min(1f, Mth.sqrt(Math.max(0, state.deathTime - 1) / 20f * 1.6f)) * 90f);
		}
		float f = state.flying;
		if (f <= 0) return;
		// A slow bob while it hangs in the air, and the lean into where it's going.
		poseStack.translate(0, Mth.sin(state.ageInTicks * 0.1f) * 0.06f * f, 0);
		poseStack.translate(0, PIVOT, 0);
		poseStack.rotateDegrees(Axis.XP, leanPitch(state.forward) * f);
		poseStack.rotateDegrees(Axis.ZP, -ROLL * state.side * f);
		poseStack.translate(0, -PIVOT, 0);
	}

	/** Its clips have their own way of falling. */
	@Override
	protected float getFlipDegrees() {
		return 0f;
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		// Player scale: the suit body is player-sized and the villager head 2 pixels taller.
		poseStack.scale(0.9375f, 0.9375f, 0.9375f);
	}

	/** The clothes of its job, each box on the part it's worn on, and the tool in its hand while it works (cuberig/bluevillager.json). */
	private static class Outfit extends RenderLayer<State, BlueVillagerModel> {
		Outfit(RenderLayerParent<State, BlueVillagerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible || state.outfit.isEmpty() || state.isBaby) return;
			CubeRig rig = CubeRig.get("bluevillager");
			int overlay = CubeRig.overlay(state.hasRedOverlay);
			BlueVillagerModel m = getParentModel();
			wear(poseStack, collector, rig, m.head, "head", state, light, overlay);
			wear(poseStack, collector, rig, m.body, "body", state, light, overlay);
			wear(poseStack, collector, rig, m.rightArm, "right_arm", state, light, overlay);
			wear(poseStack, collector, rig, m.leftArm, "left_arm", state, light, overlay);
			wear(poseStack, collector, rig, m.rightLeg, "right_leg", state, light, overlay);
			wear(poseStack, collector, rig, m.leftLeg, "left_leg", state, light, overlay);
			if (!state.tool) return;
			poseStack.pushPose();
			m.rightArm.translateAndRotate(poseStack);
			// From the shoulder down to the fist (the rig's prop bone, one pixel out and nine down).
			poseStack.translate(-1 / 16f, 9 / 16f, 0f);
			rig.submit(poseStack, collector, rig.bone("prop"), state.outfit, true, 1 / 16f, light, overlay);
			poseStack.popPose();
		}

		private static void wear(PoseStack poseStack, SubmitNodeCollector collector, CubeRig rig, net.minecraft.client.model.geom.ModelPart part, String bone, State state, int light, int overlay) {
			poseStack.pushPose();
			part.translateAndRotate(poseStack);
			rig.submit(poseStack, collector, rig.bone(bone), state.outfit, true, 1 / 16f, light, overlay);
			poseStack.popPose();
		}
	}

	/**
	 * Its Blue Lantern ring on the right hand, the same 3D ring a player wears (the Ring Lab's ring
	 * model), glowing while it aims and flaring each time a beam or the lasso leaves it.
	 */
	private static class Ring extends RenderLayer<State, BlueVillagerModel> {
		/** 💚 RINGLAB (J, note 92: "it shouldnt be a huge block it fits on my arm a way it should also on theirs"): the villager ring is sized as the player's. */
		private static float ringScale() {
			return switch (LabSettings.get().villagerRing) {
				case FINGER -> 1f;
				case SNUG -> 0.85f;
				case BIG -> 1.6f;
			};
		}

		Ring(RenderLayerParent<State, BlueVillagerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible || !state.ring) return;
			LabSettings.RingModel model = LabSettings.get().ringModel;
			Corps before = CorpsTint.enter(state.corps);
			poseStack.pushPose();
			getParentModel().rightArm.translateAndRotate(poseStack);
			// On the finger like the player's (FINGER, SNUG), or the old 1.6x block (BIG); scaled round the ring face.
			float[] face = RingModels.ringFace(model, false, false);
			float scale = ringScale();
			poseStack.translate(face[0] / 16f, face[1] / 16f, face[2] / 16f);
			poseStack.scale(scale, scale, scale);
			poseStack.translate(-face[0] / 16f, -face[1] / 16f, -face[2] / 16f);
			RingModels.render(poseStack, collector, light, model, false, false);
			// Always a soft blue glow on it, brighter while it aims.
			BeamChargeGlow.renderHold(poseStack, collector, 0.35f + 0.55f * state.aim, state.ageInTicks, model, false, false, false);
			BeamChargeGlow.renderFlash(poseStack, collector, state.flash, state.ageInTicks, model, false, false, false);
			poseStack.popPose();
			CorpsTint.restore(before);
		}
	}

	/**
	 * The circuit lines and emblems, drawn again glowing (painted bright: glow isn't additive).
	 * Emissive translucent with the shader glow light, so packs light it up.
	 */
	private static class Glow extends RenderLayer<State, BlueVillagerModel> {
		Glow(RenderLayerParent<State, BlueVillagerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible) return;
			collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(GLOW), ShaderGlow.light(0.8f),
					OverlayTexture.NO_OVERLAY, state.corps == Corps.ORANGE ? ORANGE_LINES : -1, null, 0);
		}
	}

	/**
	 * The squad's hard-light shell armour (J's B2 pick from the lead Blender chat, 2026-10-13), one
	 * look per role, each with its gear: the flyer's wings (folded away for the lasso coil when it
	 * lands), the warrior's hammer over the shoulder, the rider's lance. Its plates move with the
	 * villager's head, arms and legs (RiggedBb); the gear rides on the body.
	 */
	private static class Armour extends RenderLayer<State, BlueVillagerModel> {
		private static final List<String> PARTS = List.of("head", "body", "right_arm", "left_arm", "right_leg", "left_leg");
		private final java.util.Map<String, RiggedBb> looks = new java.util.HashMap<>();

		Armour(RenderLayerParent<State, BlueVillagerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible) return;
			String look = switch (state.squad) {
				case FLYER -> state.flying > 0.5f ? "flyer" : "flyer_lasso";
				case WARRIOR -> "warrior";
				case RIDER -> "rider";
				default -> null;
			};
			if (look == null) return;
			BlueVillagerModel model = getParentModel();
			RiggedBb rig = looks.computeIfAbsent(look, l -> RiggedBb.load("blue_squad_armour_" + l, model.root(), PARTS, gear(l)));
			rig.render(poseStack, collector, model.root(), light, -1);
		}

		/** The cube groups (glow_armour_<n>_...) that are a role's gear rather than plates. */
		private static RiggedBb.Pick gear(String look) {
			Set<Integer> groups = switch (look) {
				case "warrior" -> Set.of(2, 5);
				default -> Set.of(4);
			};
			return (name, bx, by, bz) -> {
				// Anything out on the back (the wings) rides on the body.
				if (bz > 3) return "body";
				String[] f = name.split("_");
				if (f.length >= 3 && f[0].equals("glow")) {
					try {
						if (groups.contains(Integer.parseInt(f[2]))) return "body";
					} catch (NumberFormatException ignored) {
					}
				}
				return null;
			};
		}
	}

	/** The glowing lines' tint on a fallen Blue villager in the Orange Horde. */
	private static final int ORANGE_LINES = 0xFFFF9A2E;

	/** A blue glint sliding over the whole villager like an enchantment's: the ring wearer's aura (RingAuraLayer) in Blue. */
	private static class Glint extends RenderLayer<State, BlueVillagerModel> {
		Glint(RenderLayerParent<State, BlueVillagerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible) return;
			poseStack.pushPose();
			// Grow it around the body's middle (the model's feet are 1.5 blocks below its origin).
			poseStack.translate(0, 0.75f * (1 - GROW), 0);
			poseStack.scale(GROW, GROW, GROW);
			collector.order(2).submitModel(getParentModel(), state, poseStack, RingAuraLayer.type(state.ageInTicks), FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY, RingAuraLayer.tint(state.corps, state.ageInTicks, 1f), null, 0);
			poseStack.popPose();
		}
	}
}
