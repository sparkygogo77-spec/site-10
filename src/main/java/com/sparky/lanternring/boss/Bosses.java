package com.sparky.lanternring.boss;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.player.Downed;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * ⚔ BOSSCOOP: the boss kit's front door. Each boss's own class calls {@link #drive} once from its AI step (its one hook
 * line); everything else (the fight's clock, the damage and death events, the downed players, holding use to lift or
 * free a teammate, the settings command) is wired here.
 */
public final class Bosses {
	public static final List<BossPlan> PLANS = List.of(new CthulhuPlan(), new WardenPlan(), new DragonPlan());
	private static final Map<LivingEntity, BossFight> FIGHTS = new IdentityHashMap<>();

	private Bosses() {
	}

	public static @Nullable BossPlan planFor(LivingEntity e) {
		for (BossPlan p : PLANS) if (p.applies(e)) return p;
		return null;
	}

	public static @Nullable BossPlan plan(String id) {
		for (BossPlan p : PLANS) if (p.id().equals(id) || p.key().equals(id)) return p;
		return null;
	}

	/**
	 * The boss's hook: true while the kit runs a joined fight against this boss (its own boss logic then stands aside;
	 * before anyone comes, its own logic runs as it always did).
	 */
	public static boolean drive(LivingEntity boss, ServerLevel level) {
		BossFight f = fight(boss);
		if (f == null) {
			BossPlan plan = planFor(boss);
			if (plan == null) return false;
			f = new BossFight(plan, boss);
			synchronized (FIGHTS) {
				FIGHTS.put(boss, f);
			}
		}
		return f.engaged() && !f.over();
	}

	public static @Nullable BossFight fight(LivingEntity boss) {
		synchronized (FIGHTS) {
			return FIGHTS.get(boss);
		}
	}

	/** The running fight whose closed arena this player stands in, or null. */
	public static @Nullable BossFight around(Player p) {
		synchronized (FIGHTS) {
			for (BossFight f : FIGHTS.values())
				if (f.engaged() && !f.over() && f.arena != null && f.boss.level() == p.level() && f.arena.inside(p.position())) return f;
		}
		return null;
	}

	public static List<BossFight> fights() {
		synchronized (FIGHTS) {
			return new ArrayList<>(FIGHTS.values());
		}
	}

	static void forget(BossFight f) {
		// a lost fight stays on the list while its arena sinks; the next drive() finds it over and starts afresh
	}

	private static void tick(ServerLevel level) {
		List<BossFight> all;
		synchronized (FIGHTS) {
			all = new ArrayList<>(FIGHTS.values());
		}
		for (BossFight f : all) {
			if (f.boss.level() != level) continue;
			if (f.boss.isRemoved() && f.boss.getRemovalReason() != Entity.RemovalReason.KILLED && !f.over()) {
				f.drop(level);
			} else {
				f.tick(level);
			}
			boolean done = f.over() && f.arena == null;
			if (done || (f.boss.isRemoved() && f.over() && f.arena == null)) {
				synchronized (FIGHTS) {
					FIGHTS.remove(f.boss);
				}
				// a lost fight against a boss still standing starts afresh next time someone comes
				if (f.boss.isAlive() && !f.boss.isRemoved()) drive(f.boss, level);
			}
		}
		Downed.tick(level);
	}

	public static void init() {
		BossNet.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerLevel level : server.getAllLevels()) tick(level);
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) return Downed.allowDamage(p, source, amount);
			BossFight f = fight(entity);
			if (f == null || !(entity.level() instanceof ServerLevel level)) return true;
			return f.allow(level, source);
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			BossFight f = fight(entity);
			if (f != null && entity.level() instanceof ServerLevel level) f.after(level, source, taken);
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) return Downed.allowDeath(p, source);
			BossFight f = fight(entity);
			if (f == null || !f.engaged() || f.over() || f.mayDie()) return true;
			// a ward phase is still ahead: it holds at the line and the next phase starts
			f.holdAtLine();
			if (entity.level() instanceof ServerLevel level) f.after(level, source, 0.0001f);
			return false;
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!(entity instanceof ServerPlayer target) || !(player instanceof ServerPlayer by) || world.isClientSide()) {
				return InteractionResult.PASS;
			}
			if (Downed.use(by, target)) return InteractionResult.SUCCESS;
			for (BossFight f : fights()) {
				if (target.getUUID().equals(f.grabbed) && by != target && world instanceof ServerLevel level) {
					f.use(level, by);
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
		// a downed player only crawls: no blows, no items, no blocks
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> Downed.is(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, world, hand) -> Downed.is(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> Downed.is(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (BossFight f : fights()) if (f.boss.level() instanceof ServerLevel level) f.drop(level);
			synchronized (FIGHTS) {
				FIGHTS.clear();
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("lanternring")
				.then(Commands.literal("boss").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.literal("spawn").then(Commands.argument("which", StringArgumentType.word())
								.suggests((c, b) -> {
									for (BossPlan p : PLANS) b.suggest(p.key());
									return b.buildFuture();
								})
								.executes(c -> spawn(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "which")))))
						.then(Commands.literal("set").then(Commands.argument("key", StringArgumentType.string())
								.suggests((c, b) -> {
									for (String k : BossSettings.defaults().keySet()) b.suggest(k);
									return b.buildFuture();
								})
								.then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
									String k = StringArgumentType.getString(c, "key");
									double v = DoubleArgumentType.getDouble(c, "value");
									boolean ok = BossSettings.set(k, v);
									c.getSource().sendSuccess(() -> Component.literal(ok ? k + " = " + v : "No boss setting " + k), true);
									return ok ? 1 : 0;
								}))))
						.then(Commands.literal("solo").then(Commands.literal("on").executes(c -> solo(c.getSource(), true)))
								.then(Commands.literal("off").executes(c -> solo(c.getSource(), false))))
						.then(Commands.literal("reset").executes(c -> {
							BossSettings.reset();
							c.getSource().sendSuccess(() -> Component.literal("Boss settings back to their defaults."), true);
							return 1;
						}))
						.then(Commands.literal("settings").executes(c -> {
							StringBuilder s = new StringBuilder();
							for (String k : BossSettings.defaults().keySet()) s.append(k).append('=').append(BossSettings.get(k)).append("  ");
							c.getSource().sendSuccess(() -> Component.literal(s.toString()), false);
							return 1;
						})))));
	}

	private static int solo(net.minecraft.commands.CommandSourceStack src, boolean on) {
		BossSettings.set("solo", on ? 1 : 0);
		src.sendSuccess(() -> Component.translatable(on ? "boss.lanternring.solo.on" : "boss.lanternring.solo.off"), true);
		return 1;
	}

	/** Puts a boss down 12 blocks in front of the player (the Dragon Construct comes wild, with no owner). */
	public static int spawn(ServerPlayer p, String which) {
		BossPlan plan = plan(which);
		if (plan == null || !(p.level() instanceof ServerLevel level)) {
			p.sendSystemMessage(Component.literal("Bosses: cthulhu, warden, dragon"));
			return 0;
		}
		LivingEntity e = make(level, plan);
		if (e == null) return 0;
		var look = p.getLookAngle().multiply(1, 0, 1).normalize();
		double d = 12 + e.getBbWidth();
		e.snapTo(p.getX() + look.x * d, p.getY(), p.getZ() + look.z * d, p.getYRot() + 180, 0);
		level.addFreshEntity(e);
		drive(e, level);
		return 1;
	}

	/** A new boss of this plan (not yet in the world). */
	public static @Nullable LivingEntity make(ServerLevel level, BossPlan plan) {
		EntityType<?> type = switch (plan.key()) {
			case "cthulhu" -> com.sparky.lanternring.mob.Beasts.TYPES.get("cthulhu");
			case "warden" -> com.sparky.lanternring.corps.CorpsMobs.RAGE_WARDEN;
			default -> com.sparky.lanternring.ally.ModEntities.DRAGON;
		};
		Entity e = type.create(level, EntitySpawnReason.COMMAND);
		if (!(e instanceof LivingEntity le)) return null;
		if (plan.key().equals("dragon")) le.addTag(DragonPlan.TAG);
		if (le instanceof Mob m) m.setPersistenceRequired();
		return le;
	}
}
