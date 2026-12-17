package com.sparky.lanternring.melee;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.Skinning;
import com.sparky.lanternring.body.SwordCatch;
import com.sparky.lanternring.wound.Creatures;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🗡 SWORDARMS (goal 1: "gunplay that rivals the best ... works with whoever he plays with"): swords and knives you feel.
 * <ul>
 * <li>Every sword swing that lands is told to everyone as the pattern BODIES threw the body with (right to left, left to right,
 * overhead), so the first-person arm and the pose others see make the same move ({@link MeleeState}); the hit sounds like what
 * it went into (flesh, bone, armour, wood, stone, slime, shell).</li>
 * <li>Skinning ({@link Skinning}) kneels you beside the body, the knife arm working in strokes with their own sound.</li>
 * <li>The quick knife: its own key while a gun is in hand; a fast stab, much stronger from behind; the aim is never moved.</li>
 * <li>Guard: hold use with a sword. Raised just before a blow lands, it parries: no damage, and the attacker (mob or player)
 * reels and cannot strike for a moment. Raised earlier, it takes some of the blow off.</li>
 * <li>Every number is a {@link MeleeSettings} setting, kept by the server.</li>
 * </ul>
 */
public final class Melee {
	private static final Identifier SPEED = LanternRing.id("melee_swing_speed"), REACH = LanternRing.id("melee_reach"), GUARDING = LanternRing.id("melee_guard");
	/** How long a landed swing's move lasts at swing speed 1 (ticks), and the knife's. */
	public static final int SWING_TICKS = 7, KNIFE_TICKS = 8, PARRY_TICKS = 6;

	public static final Item KNIFE = item("combat_knife", Item::new, new Item.Properties().stacksTo(1));

	/** Players whose quick knife is cooling down: until (server tick). Attackers reeling from a parry: until. */
	private static final Map<UUID, Integer> KNIFE_READY = new HashMap<>(), REELING = new HashMap<>();
	private static boolean reducing;

	public record GuardInput(boolean up) implements CustomPacketPayload {
		public static final Type<GuardInput> TYPE = new Type<>(LanternRing.id("melee_guard"));
		public static final StreamCodec<RegistryFriendlyByteBuf, GuardInput> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, GuardInput::up, GuardInput::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record KnifeInput(int seq) implements CustomPacketPayload {
		public static final Type<KnifeInput> TYPE = new Type<>(LanternRing.id("melee_knife"));
		public static final StreamCodec<RegistryFriendlyByteBuf, KnifeInput> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, KnifeInput::seq, KnifeInput::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private Melee() {
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	/** After BODIES (its sword swing must have been counted before ours reads it). */
	public static void register() {
		MeleeState.init();
		MeleeSounds.register();
		MeleeSettings.register();
		PayloadTypeRegistry.serverboundPlay().register(GuardInput.TYPE, GuardInput.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(KnifeInput.TYPE, KnifeInput.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GuardInput.TYPE, (m, ctx) -> guard(ctx.player(), m.up()));
		ServerPlayNetworking.registerGlobalReceiver(KnifeInput.TYPE, (m, ctx) -> knife(ctx.player()));
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			KNIFE_READY.clear();
			REELING.clear();
			MeleeSettings.load();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> MeleeSettings.send(handler.getPlayer()));
		ServerTickEvents.END_SERVER_TICK.register(Melee::tick);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer p) || !(entity instanceof LivingEntity e) || !e.isAlive() || !p.getMainHandItem().is(ItemTags.SWORDS)) return net.minecraft.world.InteractionResult.PASS;
			// A blow from someone reeling off a parry does not land.
			if (reeling(p)) return net.minecraft.world.InteractionResult.FAIL;
			landed(p, e);
			return net.minecraft.world.InteractionResult.PASS;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Melee::allowDamage);
		CommandRegistrationCallback.EVENT.register((d, r, env) -> d.register(Commands.literal("melee").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> {
					StringBuilder b = new StringBuilder("Swords and knives:");
					for (int i = 0; i < MeleeSettings.KEYS.length; i++)
						b.append("\n ").append(MeleeSettings.KEYS[i]).append(" = ").append(trim(MeleeSettings.SERVER.get(i))).append("  (").append(trim(MeleeSettings.LEAST[i])).append("-").append(trim(MeleeSettings.MOST[i])).append(": ").append(MeleeSettings.SAYS[i]).append(")");
					c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
					return 1;
				})
				.then(Commands.literal("reset").executes(c -> {
					MeleeSettings.SERVER.reset();
					MeleeSettings.change(c.getSource().getServer(), MeleeSettings.KEYS[0], MeleeSettings.START[0]);
					c.getSource().sendSuccess(() -> Component.literal("Swords and knives back to their start numbers"), true);
					return 1;
				}))
				.then(Commands.argument("name", StringArgumentType.word())
						.suggests((c, sb) -> {
							for (String k : MeleeSettings.KEYS) sb.suggest(k);
							return sb.buildFuture();
						})
						.then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
							String name = StringArgumentType.getString(c, "name");
							double v = DoubleArgumentType.getDouble(c, "value");
							if (!MeleeSettings.change(c.getSource().getServer(), name, v)) {
								c.getSource().sendFailure(Component.literal("No setting " + name + " (try /melee)"));
								return 0;
							}
							c.getSource().sendSuccess(() -> Component.literal(name + " = " + trim(MeleeSettings.SERVER.get(MeleeSettings.index(name)))), true);
							return 1;
						})))));
	}

	private static String trim(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	private static double set(int i) {
		return MeleeSettings.SERVER.get(i);
	}

	private static long now(Entity e) {
		return e.level().getGameTime();
	}

	public static MeleeState state(ServerPlayer p) {
		return MeleeState.of(p);
	}

	private static void put(ServerPlayer p, MeleeState s) {
		if (!s.equals(p.getAttached(MeleeState.TYPE))) p.setAttached(MeleeState.TYPE, s);
	}

	/** Ticks a swing's move lasts at the swing speed set. */
	public static int swingTicks() {
		return Math.max(3, (int) Math.round(SWING_TICKS / set(MeleeSettings.SWING_SPEED)));
	}

	/* ---------------- swings ---------------- */

	/** A sword blow landed on {@code e}: BODIES has already thrown it its way; everyone is told the pattern, and it sounds. */
	public static void landed(ServerPlayer p, LivingEntity e) {
		// SwordCatch counted this swing already: the one that landed is the one before its next.
		int next = SwordCatch.next(p).ordinal(), pattern = Math.floorMod(next - 1, 3);
		long t = now(p);
		put(p, state(p).withNext(next).withMove(MeleeState.SWING_RL + pattern, t, swingTicks()));
		com.sparky.lanternring.WhatsNew.done(p, "melee.swing");
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.6, 0);
		SoundEvent hit = MeleeSounds.hit(e);
		p.level().playSound(null, at.x, at.y, at.z, hit, SoundSource.PLAYERS, 1f, 0.9f + e.getRandom().nextFloat() * 0.2f);
		p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), pattern == 2 ? MeleeSounds.SWING_HEAVY : MeleeSounds.SWING_WHOOSH, SoundSource.PLAYERS, 0.8f, 0.95f + e.getRandom().nextFloat() * 0.1f);
		if (p.level() instanceof ServerLevel level && Creatures.of(e).bleeds() && hit == MeleeSounds.HIT_FLESH)
			level.sendParticles(new DustParticleOptions(0x8A1512, 1.3f), at.x, at.y, at.z, 6, 0.15, 0.12, 0.15, 0);
	}

	/* ---------------- guard and parry ---------------- */

	public static boolean guarding(Entity e) {
		return e instanceof ServerPlayer p && state(p).hold() == MeleeState.GUARD;
	}

	/** Raises or lowers the guard. Only with a sword in hand, not stuck in a body, not skinning. */
	public static void guard(ServerPlayer p, boolean up) {
		MeleeState s = state(p);
		boolean can = up && p.getMainHandItem().is(ItemTags.SWORDS) && !SwordCatch.stuck(p) && !Skinning.busy(p) && !reeling(p);
		if (can && s.hold() != MeleeState.GUARD) {
			put(p, s.withHold(MeleeState.GUARD, now(p)));
			slow(p, GUARDING, -0.35);
			p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), MeleeSounds.GUARD_UP, SoundSource.PLAYERS, 0.6f, 1f);
		} else if (!can && s.hold() == MeleeState.GUARD) {
			put(p, s.withHold(MeleeState.FREE, now(p)));
			slow(p, GUARDING, 0);
		}
	}

	private static void slow(ServerPlayer p, Identifier id, double by) {
		AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		if (by != 0) a.addOrUpdateTransientModifier(new AttributeModifier(id, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else a.removeModifier(id);
	}

	/** Is this hit a blow from in front, struck by hand (not a round, an arrow or a fall)? */
	static boolean frontBlow(ServerPlayer p, DamageSource source) {
		Entity by = source.getEntity();
		if (!(by instanceof LivingEntity) || source.getDirectEntity() != by) return false;
		Vec3 to = by.position().subtract(p.position()).multiply(1, 0, 1), look = p.getLookAngle().multiply(1, 0, 1);
		return to.lengthSqr() < 1e-6 || look.lengthSqr() < 1e-6 || to.normalize().dot(look.normalize()) > 0.2;
	}

	private static boolean allowDamage(LivingEntity target, DamageSource source, float amount) {
		if (reducing) return true;
		// A reeling attacker's blows do not land (a mob's bite as much as a player's swing).
		if (source.getEntity() instanceof LivingEntity by && source.getDirectEntity() == by && reeling(by)) return false;
		if (!(target instanceof ServerPlayer p) || !guarding(p) || !frontBlow(p, source)) return true;
		LivingEntity by = (LivingEntity) source.getEntity();
		MeleeState s = state(p);
		long t = now(p);
		ServerLevel level = (ServerLevel) p.level();
		Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(0.7));
		if (t - s.holdAt() <= set(MeleeSettings.GUARD_WINDOW)) {
			// Parried: nothing lands, the blade rings, and the attacker reels back off it.
			put(p, s.withMove(MeleeState.PARRY, t, PARRY_TICKS));
			level.playSound(null, at.x, at.y, at.z, MeleeSounds.PARRY, SoundSource.PLAYERS, 1.1f, 0.95f + p.getRandom().nextFloat() * 0.1f);
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 14, 0.15, 0.15, 0.15, 0.4);
			stagger(by, p);
			com.sparky.lanternring.WhatsNew.done(p, "melee.parry");
			return false;
		}
		// Too early to parry: the guard still takes some of it.
		float left = (float) (amount * (1 - set(MeleeSettings.GUARD_BLOCK)));
		put(p, s.withMove(MeleeState.BLOCKED, t, 4));
		level.playSound(null, at.x, at.y, at.z, MeleeSounds.GUARD_BLOCK, SoundSource.PLAYERS, 0.9f, 0.9f + p.getRandom().nextFloat() * 0.2f);
		if (left > 0.01f) {
			reducing = true;
			try {
				p.hurtServer(level, source, left);
			} finally {
				reducing = false;
			}
		}
		return false;
	}

	public static boolean reeling(Entity e) {
		Integer until = REELING.get(e.getUUID());
		return until != null && e.level().getServer() != null && e.level().getServer().getTickCount() < until;
	}

	/** Throws {@code who} back off the parry, slows it, and keeps its blows from landing for a while. */
	public static void stagger(LivingEntity who, ServerPlayer by) {
		int ticks = (int) set(MeleeSettings.STAGGER);
		if (ticks <= 0) return;
		REELING.put(who.getUUID(), by.level().getServer().getTickCount() + ticks);
		Vec3 away = who.position().subtract(by.position()).multiply(1, 0, 1);
		if (away.lengthSqr() < 1e-6) away = by.getLookAngle().multiply(1, 0, 1);
		away = away.normalize();
		who.push(away.x * 0.6, 0.18, away.z * 0.6);
		who.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 3, false, false));
		who.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, false));
		who.needsSync = true;
		if (who instanceof Mob m) m.getNavigation().stop();
		if (who instanceof ServerPlayer o) {
			o.resetAttackStrengthTicker();
			put(o, state(o).withHold(MeleeState.FREE, now(o)).withMove(MeleeState.STAGGER, now(o), Math.min(ticks, 24)));
			slow(o, GUARDING, 0);
		}
		who.level().playSound(null, who.getX(), who.getEyeY(), who.getZ(), MeleeSounds.STAGGER, SoundSource.HOSTILE, 0.9f, 0.9f + who.getRandom().nextFloat() * 0.2f);
	}

	/* ---------------- quick knife ---------------- */

	/** The quick knife (its own key, a gun in hand): a fast stab; from behind it does {@code knife_back} times as much. */
	public static boolean knife(ServerPlayer p) {
		if (set(MeleeSettings.QUICK_KNIFE) < 0.5 || !p.isAlive() || p.isSpectator()) return false;
		if (com.sparky.lanternring.zombies.Guns.of(p.getMainHandItem()) == null || Skinning.busy(p) || reeling(p)) return false;
		int tick = p.level().getServer().getTickCount();
		Integer ready = KNIFE_READY.get(p.getUUID());
		if (ready != null && tick < ready) return false;
		KNIFE_READY.put(p.getUUID(), tick + (int) set(MeleeSettings.KNIFE_COOLDOWN));
		ServerLevel level = (ServerLevel) p.level();
		double reach = set(MeleeSettings.KNIFE_REACH);
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(reach));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, to, p.getBoundingBox().expandTowards(p.getLookAngle().scale(reach)).inflate(0.6),
				e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && e != p && !Corpses.is(l), reach * reach);
		long t = now(p);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity e)) {
			put(p, state(p).withMove(MeleeState.KNIFE, t, KNIFE_TICKS));
			level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), MeleeSounds.KNIFE_OUT, SoundSource.PLAYERS, 0.8f, 1.1f);
			return false;
		}
		boolean back = behind(p, e);
		float dmg = (float) (set(MeleeSettings.KNIFE_DAMAGE) * (back ? set(MeleeSettings.KNIFE_BACK) : 1));
		put(p, state(p).withMove(back ? MeleeState.KNIFE_BACK : MeleeState.KNIFE, t, KNIFE_TICKS));
		Vec3 at = hit.getLocation();
		level.playSound(null, at.x, at.y, at.z, back ? MeleeSounds.KNIFE_BACKSTAB : MeleeSounds.KNIFE_STAB, SoundSource.PLAYERS, 1f, 0.95f + p.getRandom().nextFloat() * 0.1f);
		level.playSound(null, at.x, at.y, at.z, MeleeSounds.hit(e), SoundSource.PLAYERS, 0.7f, 1.15f);
		if (Creatures.of(e).bleeds()) level.sendParticles(new DustParticleOptions(0x8A1512, 1.2f), at.x, at.y, at.z, back ? 14 : 7, 0.1, 0.1, 0.1, 0);
		e.hurtServer(level, p.damageSources().playerAttack(p), dmg);
		com.sparky.lanternring.WhatsNew.done(p, "melee.knife");
		return true;
	}

	/** Is {@code by} behind {@code e} (inside 60° either side of straight behind it)? */
	public static boolean behind(Entity by, LivingEntity e) {
		Vec3 facing = Vec3.directionFromRotation(0, e.getYHeadRot()).multiply(1, 0, 1), to = e.position().subtract(by.position()).multiply(1, 0, 1);
		if (facing.lengthSqr() < 1e-6 || to.lengthSqr() < 1e-6) return false;
		return facing.normalize().dot(to.normalize()) > 0.5;
	}

	/* ---------------- every tick ---------------- */

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		for (Iterator<Map.Entry<UUID, Integer>> it = REELING.entrySet().iterator(); it.hasNext(); ) if (it.next().getValue() <= tick) it.remove();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			boolean sword = p.getMainHandItem().is(ItemTags.SWORDS);
			modifier(p, Attributes.ATTACK_SPEED, SPEED, sword ? set(MeleeSettings.SWING_SPEED) - 1 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			modifier(p, Attributes.ENTITY_INTERACTION_RANGE, REACH, sword ? set(MeleeSettings.REACH) - 3 : 0, AttributeModifier.Operation.ADD_VALUE);
			MeleeState s = state(p);
			if (s.hold() == MeleeState.GUARD && (!sword || SwordCatch.stuck(p) || Skinning.busy(p))) guard(p, false);
			if (reeling(p)) p.resetAttackStrengthTicker();
			// Skinning: kneel beside the body for as long as it lasts, the knife arm working in strokes.
			boolean skinning = Skinning.busy(p);
			if (skinning && s.hold() != MeleeState.KNEEL) {
				put(p, state(p).withHold(MeleeState.KNEEL, now(p)));
				com.sparky.lanternring.WhatsNew.done(p, "melee.kneel");
			}
			else if (!skinning && s.hold() == MeleeState.KNEEL) put(p, state(p).withHold(MeleeState.FREE, now(p)));
			if (skinning && Math.floorMod(now(p) - state(p).holdAt(), STROKE) == STROKE / 2)
				p.level().playSound(null, p.getX(), p.getY() + 0.4, p.getZ(), MeleeSounds.SKIN_CUT, SoundSource.PLAYERS, 0.7f, 0.9f + p.getRandom().nextFloat() * 0.2f);
		}
	}

	/** Ticks a skinning stroke takes (the same beat as {@link Skinning}'s strokes). */
	public static final int STROKE = 7;

	private static void modifier(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> which, Identifier id, double by, AttributeModifier.Operation op) {
		AttributeInstance a = p.getAttribute(which);
		if (a == null) return;
		AttributeModifier had = a.getModifier(id);
		if (Math.abs(by) < 1e-6) {
			if (had != null) a.removeModifier(id);
			return;
		}
		if (had == null || had.amount() != by) a.addOrUpdateTransientModifier(new AttributeModifier(id, by, op));
	}

	/** The knife the quick knife draws (and one to hold). */
	public static ItemStack knifeStack() {
		return new ItemStack(KNIFE);
	}

	static float clamp(float v) {
		return Mth.clamp(v, 0, 1);
	}
}
