package com.sparky.lanternring.body;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Wounds;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES (J 15 Dec, note 67: "i want animations to strip leather off animals that takes time and locks you into an
 * animation so someone has to look out for you for the time being and slowly you retrieve the leather until you finish +1
 * then +2 then +2 again maybe per horse depending on size"). Use a blade (sword, axe or shears) on an animal's body: you kneel
 * to it and cut, stroke after stroke, and cannot move or jump until it is done; each stage hands over its strips (a horse or a
 * cow +1, +2, +2; a pig or a sheep +1, +2; a fox +1). Getting hit stops you; use the body again to go on where you left off.
 */
public final class Skinning {
	/** Ticks one stage takes for a body of 80 kg; heavier ones take longer. */
	public static final int STAGE = 50;
	private static final Identifier HELD = LanternRing.id("skinning");

	private static final class Job {
		ServerPlayer player;
		LivingEntity body;
		int stage, ticks, length;
		float health;
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();

	private Skinning() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> JOBS.clear());
		ServerTickEvents.END_SERVER_TICK.register(Skinning::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(entity instanceof LivingEntity body) || !Corpses.is(body)) return InteractionResult.PASS;
			if (level.isClientSide()) return blade(player.getMainHandItem()) && hides(body) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			return player instanceof ServerPlayer p && start(p, body) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	public static boolean blade(ItemStack s) {
		return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(Items.SHEARS);
	}

	/** Strips its hide gives, one number a stage (empty: none). */
	public static int[] strips(LivingEntity body) {
		return MobTraits.of(body).leather();
	}

	public static boolean hides(LivingEntity body) {
		return strips(body).length > 0;
	}

	public static boolean busy(ServerPlayer p) {
		return JOBS.containsKey(p.getUUID());
	}

	/** Kneel to it and start cutting. False when it has no hide, or none left, or no blade is in hand. */
	public static boolean start(ServerPlayer p, LivingEntity body) {
		CorpseState s = CorpseState.of(body);
		int[] strips = strips(body);
		if (s == null || strips.length == 0) return false;
		if (!blade(p.getMainHandItem())) {
			p.sendOverlayMessage(Component.literal("Hold a blade to skin it (sword, axe or shears)"));
			return false;
		}
		if (s.skinned() >= strips.length) {
			p.sendOverlayMessage(Component.literal("Nothing left on it"));
			return false;
		}
		if (busy(p)) return true;
		Job j = new Job();
		j.player = p;
		j.body = body;
		j.stage = s.skinned();
		j.length = (int) (STAGE * Math.max(0.8, Math.min(2.2, Math.sqrt(MobTraits.weight(body) / 120))));
		j.health = p.getHealth();
		JOBS.put(p.getUUID(), j);
		hold(p, true);
		p.level().playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1f, 0.7f);
		return true;
	}

	/** Locked in place while it lasts: no walking, no jumping. */
	private static void hold(ServerPlayer p, boolean on) {
		for (var which : java.util.List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
			AttributeInstance a = p.getAttribute(which);
			if (a == null) continue;
			if (on) a.addOrUpdateTransientModifier(new AttributeModifier(HELD, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			else a.removeModifier(HELD);
		}
	}

	private static void stop(Job j, String why) {
		JOBS.remove(j.player.getUUID());
		hold(j.player, false);
		if (why != null) j.player.sendOverlayMessage(Component.literal(why));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Job> it = JOBS.values().iterator(); it.hasNext(); ) {
			Job j = it.next();
			ServerPlayer p = j.player;
			if (!p.isAlive() || p.isRemoved() || !Corpses.is(j.body) || p.level() != j.body.level() || p.distanceToSqr(j.body) > 5 * 5 || !blade(p.getMainHandItem())) {
				it.remove();
				hold(p, false);
				continue;
			}
			if (p.getHealth() < j.health - 0.01f) {
				// Nobody was watching his back.
				it.remove();
				hold(p, false);
				p.sendOverlayMessage(Component.literal("Hit! Skinning stopped (" + j.stage + "/" + strips(j.body).length + " done)"));
				continue;
			}
			j.health = p.getHealth();
			j.ticks++;
			ServerLevel level = (ServerLevel) p.level();
			Vec3 at = j.body.position().add(0, j.body.getBbHeight() * 0.6, 0);
			if (j.ticks % 7 == 0) {
				// A stroke of the blade: the arm goes, the hide tears a little more.
				p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.LEATHER), at.x, at.y, at.z, 3, 0.25, 0.1, 0.25, 0.04);
				level.sendParticles(new DustParticleOptions(0x8A1512, 1.2f), at.x, at.y, at.z, 4, 0.25, 0.1, 0.25, 0);
				level.playSound(null, at.x, at.y, at.z, j.ticks % 14 == 0 ? SoundEvents.SHEEP_SHEAR : SoundEvents.SLIME_BLOCK_STEP, SoundSource.PLAYERS, 0.7f, 0.7f + level.getRandom().nextFloat() * 0.2f);
			}
			int[] strips = strips(j.body);
			int bar = Math.min(10, j.ticks * 10 / j.length);
			if (j.ticks % 5 == 0) p.sendOverlayMessage(Component.literal("Skinning " + "▮".repeat(bar) + "▯".repeat(10 - bar) + "  stage " + (j.stage + 1) + "/" + strips.length));
			if (j.ticks < j.length) continue;
			// A stage done: its strips come off.
			int n = strips[j.stage];
			ItemStack leather = new ItemStack(Items.LEATHER, n);
			p.getInventory().placeItemBackInInventory(leather, net.minecraft.util.Prediction.SERVER_ONLY);
			j.stage++;
			j.ticks = 0;
			CorpseState s = CorpseState.of(j.body);
			if (s != null) j.body.setAttached(CorpseState.TYPE, s.withSkinned(j.stage));
			raw(j.body, j.stage);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 0.8f);
			p.sendOverlayMessage(Component.literal("+" + n + " leather (" + j.stage + "/" + strips.length + ")"));
			if (j.stage >= strips.length) {
				it.remove();
				hold(p, false);
			}
		}
	}

	/** Where the hide came off it is raw: big red patches down its flank, more each stage. */
	private static void raw(LivingEntity body, int stage) {
		Wounds w = Wounds.of(body).copy();
		float h = body.getType().getDimensions().height(), wd = body.getType().getDimensions().width();
		for (int i = 0; i < 2; i++) {
			int id = 900000 + body.getId() * 16 + stage * 2 + i;
			float y = h * (0.35f + 0.25f * ((stage + i) % 3) / 2f), z = wd * (i == 0 ? -0.2f : 0.2f);
			// On the side it lies on top of, looking into it.
			w.hole(new Wounds.Hole(id, -1, wd * 0.5f, y, z, -1, 0, 0, Wounds.BLOOD, Math.max(0.12f, wd * 0.28f)));
		}
		Wounds.put(body, w);
	}
}
