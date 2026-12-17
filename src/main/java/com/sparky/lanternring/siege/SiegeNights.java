package com.sparky.lanternring.siege;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.cities.CityLife;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.CityPlan;
import com.sparky.lanternring.cities.SiegeHook;
import com.sparky.lanternring.cities.Townsman;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: siege nights in the world. Registers the horde, listens to every running city through cities/SiegeHook (the
 * dusk roll, the bell, gunners, the wounded), turns townsfolk who would die into wounded ones, lets players throw up quick
 * barricades (crouch and use planks on a block), counts who fought, rebuilds fallen cities a little each dawn, and gives
 * the commands:
 *
 * <ul>
 * <li>{@code /siege start [waves]}: the nearest city within 200 blocks, now (the red sky first).</li>
 * <li>{@code /siege stop}, {@code /siege end won|lost}, {@code /siege wave} (the next wave now), {@code /siege status}.</li>
 * <li>{@code /siege settings}, {@code /siege set <name> <value>} (saved at once), {@code /siege reload}, {@code /siege on|off}.</li>
 * <li>{@code /siege rebuild}: a fallen city near you is put back now.</li>
 * </ul>
 */
public final class SiegeNights {
	public static final EntityType<SiegeWalker> WALKER = entity("siege_walker", EntityType.Builder.<SiegeWalker>of(SiegeWalker::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).noLootTable().clientTrackingRange(10));
	public static final EntityType<SiegeRunner> RUNNER = entity("siege_runner", EntityType.Builder.<SiegeRunner>of(SiegeRunner::new, MobCategory.MONSTER).sized(0.95f, 2.9f).eyeHeight(2.5f).noLootTable().clientTrackingRange(10));
	public static final EntityType<SiegeBrute> BRUTE = entity("siege_brute", EntityType.Builder.<SiegeBrute>of(SiegeBrute::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).noLootTable().clientTrackingRange(12));
	public static final EntityType<SiegeRam> RAM = entity("siege_ram", EntityType.Builder.<SiegeRam>of(SiegeRam::new, MobCategory.MISC).sized(2.6f, 2.2f).eyeHeight(1f).noLootTable().clientTrackingRange(10));

	/** Which towns were rolled for this dusk (key to day), and the queued barricade blocks. */
	private static final Map<Long, Long> ROLLED = new HashMap<>();
	private static final List<Object[]> BUILDING = new ArrayList<>();
	private static long rebuiltDay = -1;

	private SiegeNights() {
	}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	public static void init() {
		SiegeSounds.register();
		FabricDefaultAttributeRegistry.register(WALKER, SiegeWalker.createAttributes());
		FabricDefaultAttributeRegistry.register(RUNNER, SiegeRunner.createAttributes());
		FabricDefaultAttributeRegistry.register(BRUTE, SiegeBrute.createAttributes());
		FabricDefaultAttributeRegistry.register(RAM, SiegeRam.createAttributes());
		PayloadTypeRegistry.clientboundPlay().register(SiegePayload.TYPE, SiegePayload.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(s -> SiegeSettings.load());
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			for (Siege g : new ArrayList<>(Siege.ACTIVE)) for (var m : new ArrayList<>(g.horde())) m.discard();
			Siege.ACTIVE.clear();
			ROLLED.clear();
			BUILDING.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(SiegeNights::tick);
		SiegeHook.listener = new CityListener();
		// A townsman (or a test fort's villager) who would die during a siege falls wounded instead.
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity.level() instanceof ServerLevel level) for (Siege g : Siege.ACTIVE) if (g.level == level && !g.over() && g.isFolk(entity) && !g.isDowned(entity)) return !g.fall(entity);
			return true;
		});
		// Who fought: hurt one of the horde.
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof SiegeMob m && m.siege() != null && source.getEntity() instanceof ServerPlayer p) m.siege().fought(p);
		});
		// AFTER_DAMAGE skips the blow that kills: count that one too.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof SiegeMob m && m.siege() != null && source.getEntity() instanceof ServerPlayer p) m.siege().fought(p);
		});
		UseBlockCallback.EVENT.register(SiegeNights::barricade);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("siege")
				.executes(c -> status(c.getSource()))
				.then(Commands.literal("status").executes(c -> status(c.getSource())))
				.then(Commands.literal("start").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> start(c.getSource(), 0))
						.then(Commands.argument("waves", IntegerArgumentType.integer(1, 20)).executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "waves")))))
				.then(Commands.literal("stop").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> stop(c.getSource())))
				.then(Commands.literal("wave").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> wave(c.getSource())))
				.then(Commands.literal("end").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.literal("won").executes(c -> end(c.getSource(), true)))
						.then(Commands.literal("lost").executes(c -> end(c.getSource(), false))))
				.then(Commands.literal("settings").executes(c -> settings(c.getSource())))
				.then(Commands.literal("reload").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					SiegeSettings.load();
					c.getSource().sendSuccess(() -> Component.literal("Siege settings read from " + SiegeSettings.file()), false);
					return 1;
				}))
				.then(Commands.literal("on").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> set(c.getSource(), "enabled", "true")))
				.then(Commands.literal("off").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> set(c.getSource(), "enabled", "false")))
				.then(Commands.literal("rebuild").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> rebuild(c.getSource())))
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> {
							for (String n : SiegeSettings.names()) if (n.startsWith(b.getRemainingLowerCase())) b.suggest(n);
							return b.buildFuture();
						}).then(Commands.argument("value", StringArgumentType.word())
								.executes(c -> set(c.getSource(), StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "value"))))))));
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		Siege.tickAll(server);
		if (!BUILDING.isEmpty() && server.getTickCount() % 2 == 0) {
			Object[] b = BUILDING.remove(0);
			ServerLevel level = (ServerLevel) b[0];
			BlockPos p = (BlockPos) b[1];
			if (level.getBlockState(p).canBeReplaced()) {
				level.setBlock(p, (BlockState) b[2], 3);
				level.playSound(null, p, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
				level.playSound(null, p, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 0.2f, 1.8f);
				level.sendParticles(ParticleTypes.CRIT, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.05);
			}
		}
	}

	/** Every running city, every tick: its siege's say, the dusk roll, and the rebuilding of a fallen one. */
	private static final class CityListener implements SiegeHook.Listener {
		@Override
		public void tick(Town town) {
			ServerLevel level = town.level;
			Siege g = Siege.at(level, town.city.key());
			if (g != null) {
				// The bell goes on ringing while the siege lasts, outside the walls too.
				if (!g.over()) town.alarm = true;
				return;
			}
			SiegeSettings s = SiegeSettings.NOW;
			long time = level.getOverworldClockTime() % 24000, day = level.getOverworldClockTime() / 24000;
			SiegeData data = SiegeData.get(level);
			if (time < 200 && rebuiltDay != day * 31 + town.city.key() % 31 && data.fallen(town.city.key())) {
				rebuiltDay = day * 31 + town.city.key() % 31;
				dawn(town, data, day);
			}
			if (!s.enabled || time < 11800 || time > 12100 || day < s.first_day) return;
			if (ROLLED.getOrDefault(town.city.key(), -1L) == day) return;
			ROLLED.put(town.city.key(), day);
			if (day - data.lastSiege(town.city.key()) < 3 || data.fallen(town.city.key())) return;
			double roll = net.minecraft.util.RandomSource.create(level.getSeed() ^ day * 341873128712L ^ town.city.key()).nextDouble();
			if (roll < s.night_chance) Siege.start(level, site(town), false);
		}

		@Override
		public boolean foe(Town town, LivingEntity e) {
			return e instanceof SiegeMob m && m.siege() != null && m.siege().site.key() == town.city.key() && !(e instanceof SiegeRam);
		}

		@Override
		public int part(Townsman t, Town town) {
			Siege g = Siege.at(town.level, town.city.key());
			if (g == null) return SiegeHook.NONE;
			if (g.isDowned(t)) return SiegeHook.DOWN;
			if (g.over() || town.rank == 0 || t.isBaby() || t.role().equals("wizard")) return SiegeHook.NONE;
			int id = Math.floorMod(t.getUUID().hashCode() >> 3, 100);
			return id < g.s.gunner_share * 100 ? SiegeHook.GUN : SiegeHook.NONE;
		}

		@Override
		public int fire(Townsman t, Town town, LivingEntity foe) {
			Siege g = Siege.at(town.level, town.city.key());
			SiegeSettings s = g == null ? SiegeSettings.NOW : g.s;
			shoot(town.level, t, foe, town.rank >= 3 ? "an94" : Guns.M1911, s.gun_damage_x, t.skill());
			return s.ticks(s.gun_every_s) - t.skill() * 3 + t.getRandom().nextInt(8);
		}

		@Override
		public ItemStack gun(Town town) {
			return Guns.stack(town.rank >= 3 ? "an94" : Guns.M1911);
		}
	}

	/** A defender's round: from his eyes at the target's chest, off by a little (less for a better shot), with its crack. */
	public static void shoot(ServerLevel level, LivingEntity from, LivingEntity at, String gunId, double damageX, int skill) {
		GunSpec gun = Guns.byId(gunId);
		if (gun == null) return;
		Vec3 eye = from.getEyePosition(), aim = at.position().add(0, at.getBbHeight() * 0.6, 0);
		Vec3 dir = Ballistics.stray(level.getRandom(), aim.subtract(eye).normalize(), Math.max(0.4, 2.6 - skill * 0.6));
		Vec3 muzzle = eye.add(dir.scale(0.7)).add(0, -0.2, 0);
		Ballistics.fire(level, null, gun, false, damageX, muzzle, dir);
		SoundEvent crack = BuiltInRegistries.SOUND_EVENT.getValue(LanternRing.id("gun_crack_" + gun.sound));
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, crack != null ? crack : SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, crack != null ? 2.5f : 0.4f, 1f);
		level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 2, 0.03, 0.03, 0.03, 0.01);
		level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.01);
	}

	/** The siege's picture of a city: its wall, gates and well, its people, and itself. */
	public static SiegeSite site(Town town) {
		List<SiegeSite.Gate> gates = new ArrayList<>();
		for (int[] g : SiegeHook.gates(town)) gates.add(new SiegeSite.Gate(new BlockPos(g[0], g[1], g[2]), Direction.from3DDataValue(g[3]), 5, 4));
		BlockPos heart = SiegeHook.heart(town);
		BlockPos centre = new BlockPos(town.city.x(), town.city.y(), town.city.z());
		String name = cityName(town.city.seed());
		return new SiegeSite(town.city.key(), name, centre, CityPlan.R, SiegeHook.wallTop(town), true, gates, heart == null ? centre.above() : heart, town::folk, town);
	}

	/** Every city has its own name, from its seed. */
	public static String cityName(long seed) {
		String[] a = {"Ash", "Bram", "Cold", "Dun", "Ever", "Fen", "Grey", "Hollow", "Iron", "Kings", "Lark", "Marrow", "North", "Oak", "Raven", "Stone", "Thorn", "Wex"};
		String[] b = {"ford", "hold", "wick", "mere", "gate", "haven", "stead", "watch", "barrow", "field", "moor", "bridge"};
		long r = seed ^ seed >>> 29;
		return a[(int) Math.floorMod(r, a.length)] + b[(int) Math.floorMod(r >>> 7, b.length)];
	}

	/** A fallen city at dawn: its people put back a share of what burned; when it is whole its stalls fill again. */
	private static void dawn(Town town, SiegeData data, long day) {
		long[] ruin = data.ruin(town.city.key());
		long nights = Math.max(1, ruin[1]);
		long since = day - ruin[0];
		SiegeHook.strip(town);
		int done = SiegeHook.rebuild(town, since >= nights ? Integer.MAX_VALUE : 2500);
		if (since >= nights || done == 0) {
			SiegeHook.rebuild(town, Integer.MAX_VALUE);
			data.rebuilt(town.city.key());
			SiegeHook.restock(town);
			town.call("Rebuilt. We go on.");
		} else town.call("Rebuilding. " + (nights - since) + (nights - since == 1 ? " more night." : " more nights."));
	}

	// ---- quick barricades -------------------------------------------------------------------------------------------------

	/** Crouch and use planks on a block, at a siege: a barricade goes up in front of it, a block at a time, across the way. */
	public static InteractionResult barricade(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
		if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer p) || !p.isShiftKeyDown()) return InteractionResult.PASS;
		ItemStack held = p.getItemInHand(hand);
		if (!held.is(ItemTags.PLANKS) || !(held.getItem() instanceof BlockItem bi)) return InteractionResult.PASS;
		Siege g = Siege.near(sl, p.position());
		if (g == null || g.over() || !g.s.barricades) return InteractionResult.PASS;
		List<BlockPos> cells = barricadeCells(sl, hit.getBlockPos().relative(hit.getDirection()), p.getDirection(), g.s.barricade_blocks);
		if (cells.isEmpty()) return InteractionResult.PASS;
		BlockState plank = bi.getBlock().defaultBlockState();
		int n = 0;
		for (BlockPos c : cells) {
			if (!p.getAbilities().instabuild && held.getCount() <= n) break;
			BUILDING.add(new Object[] {sl, c, plank});
			n++;
		}
		if (!p.getAbilities().instabuild) held.shrink(n);
		g.fought(p);
		com.sparky.lanternring.WhatsNew.done(p, "siege.barricade");
		p.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return InteractionResult.SUCCESS;
	}

	/** Up to {@code most} empty cells across the way the player faces: three wide, from the ground up, nearest first. */
	static List<BlockPos> barricadeCells(ServerLevel level, BlockPos at, Direction facing, int most) {
		List<BlockPos> l = new ArrayList<>();
		Direction across = facing.getClockWise();
		BlockPos base = at;
		for (int i = 0; i < 3 && level.getBlockState(base.below()).canBeReplaced(); i++) base = base.below();
		for (int y = 0; y < 3 && l.size() < most; y++) for (int a : new int[] {0, -1, 1}) {
			BlockPos c = base.relative(across, a).above(y);
			if (l.size() < most && level.getBlockState(c).canBeReplaced() && level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(c), e -> e instanceof LivingEntity).isEmpty()) l.add(c.immutable());
		}
		return l;
	}

	// ---- commands ---------------------------------------------------------------------------------------------------------

	/** The running city nearest a place, within 200 blocks. */
	static @Nullable Town townNear(ServerLevel level, Vec3 at) {
		Town best = null;
		double d = 200 * 200;
		for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
			var ch = level.getChunkSource();
			var c = com.sparky.lanternring.cities.CitySites.in(level.getSeed(), Math.floorDiv((int) at.x, 1280) + a, Math.floorDiv((int) at.z, 1280) + b, ch.getGenerator(), ch.randomState(), level);
			if (c == null) continue;
			Town t = CityLife.town(level, c.key());
			if (t == null) continue;
			double q = Math.pow(c.x() - at.x, 2) + Math.pow(c.z() - at.z, 2);
			if (q < d) {
				d = q;
				best = t;
			}
		}
		return best;
	}

	private static @Nullable Siege here(CommandSourceStack src) {
		return Siege.near(src.getLevel(), src.getPosition());
	}

	private static int start(CommandSourceStack src, int waves) {
		if (!SiegeSettings.NOW.enabled) {
			src.sendFailure(Component.literal("Siege nights are off (/siege on)."));
			return 0;
		}
		ServerLevel level = src.getLevel();
		Town t = townNear(level, src.getPosition());
		if (t == null) {
			src.sendFailure(Component.literal("No city within 200 blocks that has its people (go nearer)."));
			return 0;
		}
		SiegeSettings was = SiegeSettings.NOW;
		if (waves > 0) {
			SiegeSettings s = was.copy();
			s.waves = waves;
			SiegeSettings.NOW = s;
		}
		Siege g;
		try {
			g = Siege.start(level, site(t), true);
		} finally {
			SiegeSettings.NOW = was;
		}
		if (g == null) {
			src.sendFailure(Component.literal("That city is besieged already."));
			return 0;
		}
		src.sendSuccess(() -> Component.literal("Siege of " + g.site.name() + ": " + g.s.waves + " waves after " + Math.round(g.s.omen_s) + " s of red sky."), true);
		return 1;
	}

	private static int stop(CommandSourceStack src) {
		Siege g = here(src);
		if (g == null) return none(src);
		for (var m : new ArrayList<>(g.horde())) m.discard();
		g.end(true);
		g.phase = Siege.Phase.ENDED;
		src.sendSuccess(() -> Component.literal("Siege stopped."), true);
		return 1;
	}

	private static int wave(CommandSourceStack src) {
		Siege g = here(src);
		if (g == null) return none(src);
		for (var m : new ArrayList<>(g.horde())) m.discard();
		g.toSpawn = 0;
		g.ticks = 99999;
		src.sendSuccess(() -> Component.literal("On to the next wave."), true);
		return 1;
	}

	private static int end(CommandSourceStack src, boolean won) {
		Siege g = here(src);
		if (g == null) return none(src);
		g.end(won);
		src.sendSuccess(() -> Component.literal(won ? "The city holds." : "The city falls."), true);
		return 1;
	}

	private static int status(CommandSourceStack src) {
		Siege g = here(src);
		SiegeSettings s = SiegeSettings.NOW;
		src.sendSuccess(() -> Component.literal(g != null ? g.status() : "No siege here. Siege nights are " + (s.enabled ? "on" : "off") + ": " + Math.round(s.night_chance * 100) + "% a night from day " + s.first_day + "."), false);
		return 1;
	}

	private static int none(CommandSourceStack src) {
		src.sendFailure(Component.literal("No siege near you."));
		return 0;
	}

	private static int settings(CommandSourceStack src) {
		StringBuilder b = new StringBuilder("Siege settings (" + SiegeSettings.file() + "):");
		SiegeSettings.NOW.all().forEach((k, v) -> b.append("\n  ").append(k).append(" = ").append(v));
		src.sendSuccess(() -> Component.literal(b.toString()), false);
		return 1;
	}

	private static int set(CommandSourceStack src, String name, String value) {
		SiegeSettings s = SiegeSettings.NOW.copy();
		String bad = s.set(name, value);
		if (bad != null) {
			src.sendFailure(Component.literal(bad));
			return 0;
		}
		s.save();
		SiegeSettings.NOW = s;
		src.sendSuccess(() -> Component.literal("Siege " + name + " = " + s.all().get(name) + " (saved)"), true);
		return 1;
	}

	private static int rebuild(CommandSourceStack src) {
		Town t = townNear(src.getLevel(), src.getPosition());
		if (t == null) return none(src);
		int n = SiegeHook.rebuild(t, Integer.MAX_VALUE);
		SiegeData.get(src.getLevel()).rebuilt(t.city.key());
		SiegeHook.restock(t);
		src.sendSuccess(() -> Component.literal(n + " blocks put back."), true);
		return 1;
	}
}
