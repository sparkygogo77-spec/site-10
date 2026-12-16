package com.sparky.lanternring.moon.life;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonPlaces.Kind;
import com.sparky.lanternring.moon.life.MoonPlaces.Place;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** 🛰 Everything there is to do on the moon: its creatures, its ores and what they make, its places, the base. */
public final class MoonLife {
	/** Ticks before the boost pack fires again. */
	public static final int BOOST_EVERY = 45;

	private MoonLife() {
	}

	/** The suit's boost pack: jump pressed again in the air. */
	public record BoostPayload() implements CustomPacketPayload {
		public static final Type<BoostPayload> TYPE = new Type<>(LanternRing.id("moon_boost"));
		public static final StreamCodec<RegistryFriendlyByteBuf, BoostPayload> CODEC = StreamCodec.unit(new BoostPayload());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void init() {
		MoonGear.init();
		MoonMobs.init();
		MoonDwellers.register();
		PayloadTypeRegistry.serverboundPlay().register(BoostPayload.TYPE, BoostPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BoostPayload.TYPE, (payload, context) -> boost(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(MoonLife::tick);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 10 == 0) for (ServerPlayer p : server.getPlayerList().getPlayers()) MoonGear.tick(p);
		ServerLevel moon = server.getLevel(MoonWorld.MOON);
		if (moon == null || now % 20 != 0 || moon.players().isEmpty()) return;
		for (ServerPlayer p : List.copyOf(moon.players())) MoonDwellers.tick(server, moon, p);
		MoonBase.tick(server, moon);
	}

	/** May this player's pack fire? (Both sides ask.) */
	public static boolean canBoost(net.minecraft.world.entity.player.Player p) {
		return MoonGear.wears(p, EquipmentSlot.CHEST, MoonGear.CHEST) && !p.onGround() && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.onClimbable()
				&& !p.isPassenger() && !p.getCooldowns().isOnCooldown(p.getItemBySlot(EquipmentSlot.CHEST));
	}

	/** Up and the way he is going. */
	public static Vec3 boosted(net.minecraft.world.entity.player.Player p) {
		Vec3 v = p.getDeltaMovement(), look = p.getViewVector(1);
		double up = Math.sqrt(2 * p.getGravity() * 4.2);
		return new Vec3(v.x + look.x * 0.28, Math.max(v.y * 0.3, 0) + up, v.z + look.z * 0.28);
	}

	private static void boost(ServerPlayer p) {
		if (!canBoost(p)) return;
		p.getCooldowns().addCooldown(p.getItemBySlot(EquipmentSlot.CHEST), BOOST_EVERY);
		p.setDeltaMovement(boosted(p));
		p.resetFallDistance();
		RingPowers.syncVelocity(p);
		ServerLevel level = p.level();
		float yaw = p.yBodyRot * (float) Math.PI / 180;
		for (int s = -1; s <= 1; s += 2) {
			double x = p.getX() + Math.sin(yaw) * 0.35 + Math.cos(yaw) * 0.18 * s, z = p.getZ() - Math.cos(yaw) * 0.35 + Math.sin(yaw) * 0.18 * s;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, p.getY() + 0.7, z, 10, 0.04, 0.2, 0.04, 0.02);
			level.sendParticles(ParticleTypes.CLOUD, x, p.getY() + 0.4, z, 8, 0.08, 0.1, 0.08, 0.04);
		}
		level.playSound(null, p.blockPosition(), SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.8f, 1.3f);
		level.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.5f, 0.7f);
		WhatsNew.done(p, "moon.boost");
	}

	/** /moon places: the nearest of each kind. /moon places go <kind>: there at once (for those who may cheat). */
	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("places").executes(c -> {
			Vec3 at = c.getSource().getPosition();
			if (!MoonWorld.is(c.getSource().getLevel())) at = Vec3.ZERO;
			Vec3 from = at;
			c.getSource().sendSuccess(() -> Component.literal("Nearest of each" + (MoonWorld.is(c.getSource().getLevel()) ? ":" : ", from the landing ground:")), false);
			for (Kind k : Kind.values()) {
				Place p = MoonPlaces.nearest(k, from.x, from.z);
				if (p != null) c.getSource().sendSuccess(() -> Component.literal(k.title + ": " + p.x() + " " + p.y() + " " + p.z() + ", " + StarChart.say(p, from)), false);
			}
			return 1;
		}).then(Commands.literal("go").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> {
			for (Kind k : Kind.values()) b.suggest(k.name().toLowerCase(Locale.ROOT));
			return b.buildFuture();
		}).executes(c -> {
			ServerPlayer p = c.getSource().getPlayerOrException();
			ServerLevel moon = c.getSource().getServer().getLevel(MoonWorld.MOON);
			Place to = null;
			for (Kind k : Kind.values()) if (k.name().equalsIgnoreCase(StringArgumentType.getString(c, "kind"))) to = MoonPlaces.nearest(k, MoonWorld.is(p.level()) ? p.getX() : 0, MoonWorld.is(p.level()) ? p.getZ() : 0);
			if (to == null || moon == null) return 0;
			double back = Math.min(to.r() + 3, 20);
			int x = to.x(), z = (int) (to.z() + (to.kind() == Kind.NEST ? 0 : back));
			int y = to.kind() == Kind.NEST ? to.y() : (int) Math.round(com.sparky.lanternring.moon.MoonTerrain.at(x, z).height) + 2;
			p.teleportTo(moon, x + 0.5, y, z + 0.5, java.util.Set.of(), 180, 0, true);
			return 1;
		})));
	}
}
