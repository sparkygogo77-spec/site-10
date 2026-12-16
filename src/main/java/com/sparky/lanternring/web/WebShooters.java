package com.sparky.lanternring.web;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebLinePayload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The server's side of the web-shooters (Pass 440, 441). The swing itself is the player's own movement,
 * so it runs on the client (WebShooterClient); the server keeps who has a line out, takes away fall
 * damage while you swing and until you next touch down (J, 28 Nov: "take no fall damage"), passes the
 * lines on to the players watching so they see them, pulls a double-clicked mob to you in an arc, and
 * lands the ground slam (J, 6 Dec: "anchor to the ground while im in the air and slam into the ground and
 * cause damage").
 */
public final class WebShooters {
	/** How far a line may be from the shooter's eyes, with room for lag. */
	private static final double MAX_REACH = WebRope.RANGE + 8;
	/** A pulled mob lands this far in front of you, blocks. */
	public static final double PULL_LAND = 2;
	/** The slam: the most it hurts (at the landing, before the mob's scale), its reach, and the extra per block fallen. */
	public static final double SLAM_DAMAGE = 6, SLAM_PER_BLOCK = 0.2, SLAM_MOST = 12, SLAM_REACH = 4;
	/** A slam not landed in this many ticks is forgotten. */
	private static final int SLAM_TIMEOUT = 100;

	private static final class Lines {
		final boolean[] out = new boolean[2];
		/** WEB5: each hand's web state (ordinal, -1 none yet) and wrist turn, degrees, as its client last sent them. */
		final int[] state = {-1, -1};
		final double[] roll = {90, 90};
		/** Set while a line is out; kept until you touch down. */
		boolean safe;
		/** A slam under way: the height it started from, ticks left, and whether it may break blocks. */
		double slamFrom;
		int slamLeft;
		boolean slamBreaks;
	}

	private static final Map<UUID, Lines> LINES = new HashMap<>();
	/** How many slams have landed and the last one's hits (tests). */
	public static int slams, lastSlamHits;

	private WebShooters() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(WebLinePayload.TYPE, WebLinePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WebLinePayload.TYPE, WebLinePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(WebLinePayload.TYPE, (payload, context) -> {
			com.sparky.lanternring.MoveGrace.give(context.player());
			handle(context.player(), payload);
		});
		ServerTickEvents.END_SERVER_TICK.register(WebShooters::tick);
		WebCrater.register();
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LINES.remove(handler.player.getUUID()));
	}

	/** Whether {@code player} has line {@code hand} out (tests). */
	public static boolean out(ServerPlayer player, int hand) {
		Lines l = LINES.get(player.getUUID());
		return l != null && l.out[hand];
	}

	/** Whether {@code player} has a slam under way (tests). */
	public static boolean slamming(ServerPlayer player) {
		Lines l = LINES.get(player.getUUID());
		return l != null && l.slamLeft > 0;
	}

	/** {@code player}'s hand {@code hand}: its web state's ordinal (-1 none sent) and wrist turn, degrees (tests). */
	public static int state(ServerPlayer player, int hand) {
		Lines l = LINES.get(player.getUUID());
		return l == null ? -1 : l.state[hand];
	}

	public static double roll(ServerPlayer player, int hand) {
		Lines l = LINES.get(player.getUUID());
		return l == null ? 90 : l.roll[hand];
	}

	/** A message from {@code player}'s client (public for tests). */
	public static void handle(ServerPlayer player, WebLinePayload p) {
		int hand = p.hand();
		if (hand != 0 && hand != 1) return;
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Lines l = LINES.computeIfAbsent(player.getUUID(), u -> new Lines());
		switch (p.action()) {
			case WebLinePayload.DROP -> l.out[hand] = false;
			case WebLinePayload.STATE -> {
				// WEB5: others see this hand's wrist turn. Only a known state and a turn the arm can make are passed on.
				if (p.state() < 0 || p.state() >= WebState.values().length || !Double.isFinite(p.x()) || p.x() < -30 || p.x() > 210) return;
				l.state[hand] = p.state();
				l.roll[hand] = p.x();
				for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
					if (viewer != player && ServerPlayNetworking.canSend(viewer, WebLinePayload.TYPE))
						ServerPlayNetworking.send(viewer, new WebLinePayload(player.getId(), hand, WebLinePayload.STATE, p.x(), 0, 0, p.state()));
				}
				return;
			}
			case WebLinePayload.STICK -> {
				if (!WebShooterItem.canShoot(player, hand) || at.distanceTo(player.getEyePosition()) > MAX_REACH) return;
				l.out[hand] = true;
				l.safe = true;
				player.resetFallDistance();
				player.level().playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.5f, 1.6f);
				WhatsNew.done(player, "web_shooter");
			}
			case WebLinePayload.PULL -> {
				if (!WebShooterItem.canShoot(player, hand)) return;
				Entity e = player.level().getEntity(p.entity());
				if (!(e instanceof LivingEntity mob) || e instanceof Player || !mob.isAlive()) return;
				if (mob.distanceTo(player) > MAX_REACH) return;
				pull(player, mob);
				WhatsNew.done(player, "web_zip");
				// WEB4 (WEB3's carry-over): everyone watching sees the line to the pulled mob: its id in x, how long in y.
				int ticks = pullTicks(mob.distanceTo(player));
				for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
					if (viewer != player && ServerPlayNetworking.canSend(viewer, WebLinePayload.TYPE))
						ServerPlayNetworking.send(viewer, new WebLinePayload(player.getId(), hand, WebLinePayload.PULL, mob.getId(), ticks, 0));
				}
				return;
			}
			case WebLinePayload.SLAM -> {
				if (!WebShooterItem.canShoot(player, hand) || at.distanceTo(player.getEyePosition()) > MAX_REACH) return;
				l.safe = true;
				l.slamFrom = player.getY();
				l.slamLeft = SLAM_TIMEOUT;
				l.slamBreaks = p.entity() == 1;
				player.resetFallDistance();
				return;
			}
			default -> {
				return;
			}
		}
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			if (viewer != player) ServerPlayNetworking.send(viewer, new WebLinePayload(player.getId(), hand, p.action(), p.x(), p.y(), p.z()));
		}
	}

	/** How many ticks a mob {@code dist} away flies when pulled. */
	public static int pullTicks(double dist) {
		return (int) Math.max(10, Math.min(30, Math.round(dist)));
	}

	/**
	 * Throws {@code mob} at a point {@link #PULL_LAND} in front of {@code player}, in an arc (J, 6 Dec: "mob
	 * brought to you in an arc like a far pull"). The speed is worked out for the game's own air on a mob:
	 * it loses 0.08 down and keeps 0.98 of its up-down speed and 0.91 of its sideways speed a tick.
	 */
	public static void pull(ServerPlayer player, LivingEntity mob) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1e-6 ? Vec3.ZERO : flat.normalize();
		Vec3 land = player.position().add(flat.scale(PULL_LAND));
		Vec3 d = land.subtract(mob.position());
		int n = pullTicks(Math.sqrt(d.x * d.x + d.z * d.z));
		mob.setDeltaMovement(launch(d, n));
		mob.needsSync = true;
		mob.resetFallDistance();
		player.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8f, 1.4f);
	}

	/** The speed that carries a mob by {@code d} in {@code n} ticks of the game's air. */
	public static Vec3 launch(Vec3 d, int n) {
		// Measured in game: the first tick's drag comes before its move, so every move is one drag down.
		double fh = 0.91, side = (1 - fh) / (fh * (1 - Math.pow(fh, n)));
		double c = 0.08 * 0.98 / 0.02;
		double up = (d.y + c * n) * 0.02 / (0.98 * (1 - Math.pow(0.98, n))) - c;
		return new Vec3(d.x * side, up, d.z * side);
	}

	/** The slam's mob types (REACTMAP reactions.json, its "slam" rows, BELIEVED first guesses): {damage scale, bounce}. */
	static double[] slamReaction(LivingEntity e) {
		// SLIDESLAM's hook: the reactions data file (data/*/reactions/*.json) decides; the table below is the stand-in.
		if (com.sparky.lanternring.slide.Reactions.files > 0) return com.sparky.lanternring.slide.Reactions.slamRow(e);
		EntityType<?> t = e.getType();
		float hp = e.getMaxHealth();
		double vol = e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
		if (hp >= 150) return new double[] {0.4, 1};
		if (vol >= 5 || hp >= 100) return new double[] {0.6, 1};
		if (t.toString().contains("slime") || t.toString().contains("magma_cube")) return new double[] {0.6, 0.6};
		MobCategory cat = t.getCategory();
		if (cat == MobCategory.WATER_CREATURE || cat == MobCategory.WATER_AMBIENT || cat == MobCategory.UNDERGROUND_WATER_CREATURE) return new double[] {0.6, 0.4};
		// humanoid, quadruped, arthropod, flyer: all 0.8 and 0.3 in the table.
		return new double[] {0.8, 0.3};
	}

	/**
	 * The ground slam lands: everything within {@link #SLAM_REACH} is hurt (most at the middle, more the further
	 * you fell) and thrown out from it. Blocks only break when the Ring Lab says so (Web slam: K2).
	 */
	public static int slam(ServerPlayer player, double fell, boolean breaks) {
		ServerLevel level = player.level();
		Vec3 feet = player.position();
		double most = Math.min(SLAM_MOST, SLAM_DAMAGE + Math.max(0, fell) * SLAM_PER_BLOCK);
		int hits = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SLAM_REACH, 2, SLAM_REACH), e -> e != player && e.isAlive())) {
			double dist = e.position().distanceTo(feet);
			if (dist > SLAM_REACH) continue;
			double[] r = slamReaction(e);
			double near = 1 - dist / (SLAM_REACH + 1);
			e.hurtServer(level, level.damageSources().playerAttack(player), (float) (most * near * r[0]));
			Vec3 away = e.position().subtract(feet);
			away = new Vec3(away.x, 0, away.z);
			if (away.lengthSqr() < 1e-4) away = new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z);
			away = away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize();
			// Thrown out from the landing: harder near it and for bouncier mobs, less for those that resist knockback.
			double push = (0.5 + 1.2 * near * (0.5 + r[1])) * (1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			e.setDeltaMovement(e.getDeltaMovement().add(away.x * push, 0.25 + 0.2 * near, away.z * push));
			e.needsSync = true;
			com.sparky.lanternring.slide.SlideSlam.daze(player, e, "slam");
			hits++;
		}
		BlockPos under = BlockPos.containing(feet.x, feet.y - 0.2, feet.z);
		BlockState ground = level.getBlockState(under);
		if (breaks) {
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
				BlockPos b = under.offset(dx, 0, dz);
				BlockState s = level.getBlockState(b);
				float hard = s.getDestroySpeed(level, b);
				if (!s.isAir() && hard >= 0 && hard < 2) level.destroyBlock(b, true, player);
			}
		}
		if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), feet.x, feet.y + 0.1, feet.z, 50, 1.6, 0.1, 1.6, 0.3);
		// WEB5: the crater, cracks in a ring sized by the fall fading over 3 s, and chunks thrown out of it.
		WebCrater.Crater crater = WebCrater.start(player, feet, fell);
		if (crater != null) {
			WebLinePayload fx = new WebLinePayload(net.minecraft.world.level.block.Block.getId(crater.ground), 0, WebLinePayload.CRATER, feet.x, crater.top, feet.z,
					(int) Math.round(crater.radius * 10));
			for (ServerPlayer viewer : PlayerLookup.tracking(player)) if (viewer != player && ServerPlayNetworking.canSend(viewer, WebLinePayload.TYPE)) ServerPlayNetworking.send(viewer, fx);
			if (ServerPlayNetworking.canSend(player, WebLinePayload.TYPE)) ServerPlayNetworking.send(player, fx);
		}
		level.sendParticles(ParticleTypes.CLOUD, feet.x, feet.y + 0.2, feet.z, 16, 1.2, 0.05, 1.2, 0.08);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.4f, 0.9f);
		player.resetFallDistance();
		slams++;
		lastSlamHits = hits;
		WhatsNew.done(player, "web_slam");
		return hits;
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Lines>> it = LINES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lines> e = it.next();
			Lines l = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			boolean any = l.out[0] || l.out[1];
			// A line can't be out without the shooter in hand (dropped, swapped).
			for (int h = 0; h < 2; h++) if (l.out[h] && !WebShooterItem.canShoot(player, h)) l.out[h] = false;
			if (l.slamLeft > 0) {
				l.slamLeft--;
				if (player.onGround() && l.slamLeft < SLAM_TIMEOUT - 3) {
					l.slamLeft = 0;
					slam(player, l.slamFrom - player.getY(), l.slamBreaks);
				}
			}
			if (!l.safe) continue;
			player.resetFallDistance();
			if (!any && player.onGround()) l.safe = false;
		}
	}
}
