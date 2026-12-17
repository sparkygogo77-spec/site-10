package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.ChargePoses;
import com.sparky.lanternring.client.FlightPoses;
import com.sparky.lanternring.client.LanternCarry;
import com.sparky.lanternring.client.RiotShields;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Third person: flight poses for the arms, legs and head, the ring Shield raised on its arm, the lantern carried out in front, and charging from the lantern. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	/** Pass 444: a sliding player is drawn in the slide, not hunched in vanilla's crouch. */
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("HEAD"))
	private void lanternring$slideNoCrouch(AvatarRenderState state, CallbackInfo ci) {
		com.sparky.lanternring.client.SlideSlamPoses.unCrouch(state);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void lanternring$flightPose(AvatarRenderState state, CallbackInfo ci) {
		FlightPoses.pose((PlayerModel) (Object) this, state);
		RiotShields.pose((PlayerModel) (Object) this, state);
		LanternCarry.pose((PlayerModel) (Object) this, state);
		ChargePoses.pose((PlayerModel) (Object) this, state);
		// Leaning on the set-down lantern to charge (J's L3 shoulder lean).
		com.sparky.lanternring.client.LeanPoses.pose((PlayerModel) (Object) this, state);
		// J's charge takes: L1c's lean into the port and K3c's kneel and lift (with knees).
		com.sparky.lanternring.client.TakePoses.pose((PlayerModel) (Object) this, state);
		// J's Blender sprint run, rocket takeoff and ground flight (and where the ring fist is, for the trail).
		com.sparky.lanternring.client.MovePoses.pose((PlayerModel) (Object) this, state);
		// Pass 404: in all flight the ring arm points where you are going, ahead of the body.
		com.sparky.lanternring.client.ArmLeadPoses.pose((PlayerModel) (Object) this, state);
		// The super jump: wind-up, launch, in the air, and the superhero landing.
		com.sparky.lanternring.client.SuperJumpPoses.pose((PlayerModel) (Object) this, state);
		// Building the Fear Nuke locks the ring arm straight up, over everything else.
		com.sparky.lanternring.client.NukeHold.pose((PlayerModel) (Object) this, state);
		// Swinging the Hammer mode's construct hammer: both arms on the handle.
		com.sparky.lanternring.client.HammerHold.pose((PlayerModel) (Object) this, state);
		// J's combat moves: the big flight slam, the flying flurry and the absorb.
		com.sparky.lanternring.client.CombatPoses.pose((PlayerModel) (Object) this, state);
		// Pass 440: web-shooter arms aimed at their own anchors, over everything else.
		// Pass 442: the slide and the feet-first landings (floor, wall, ceiling).
		com.sparky.lanternring.client.SlideSlamPoses.pose((PlayerModel) (Object) this, state);
		com.sparky.lanternring.client.WebShooterPoses.pose((PlayerModel) (Object) this, state);
		// 🩸 A gun held up and aimed where he looks.
		com.sparky.lanternring.client.wound.GunPoses.pose((PlayerModel) (Object) this, state);
		// 🪚 A chainsaw in both hands, an axe stuck where it bit.
		com.sparky.lanternring.client.toolkit.ToolPoses.pose((PlayerModel) (Object) this, state);
		// 🛬 Grab-fly: holding a body out in front, bracing, the slam and the dive.
		com.sparky.lanternring.flight.slam.client.SlamPoses.pose((PlayerModel) (Object) this, state);
		// ⚔ Boss co-op: crawling while down, struggling in a boss's grip, breaking free, lifting a teammate.
		com.sparky.lanternring.client.boss.BossPoses.pose((PlayerModel) (Object) this, state);
		// 🌳 Ripping, holding, throwing and swinging trees.
		com.sparky.lanternring.client.trees.rip.RipPoses.pose((PlayerModel) (Object) this, state);
		// ⚡ The rail rifle shouldered, the harpoon hauled or swung, the meteor dive.
		com.sparky.lanternring.powers.wild.client.WildMotion.pose((PlayerModel) (Object) this, state);
		// 🗡 Sword patterns, guard, parry, reel, the quick knife and kneeling to skin.
		com.sparky.lanternring.client.melee.MeleePoses.pose((PlayerModel) (Object) this, state);
		// 🎭 DOOMGAME: casting Doom's powers (gauntlet, twin, sphere, nova), over everything else.
		com.sparky.lanternring.client.doom.DoomPoses.pose((PlayerModel) (Object) this, state, state.id);
	}
}
