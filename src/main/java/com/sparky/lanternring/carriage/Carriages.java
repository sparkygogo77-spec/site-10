package com.sparky.lanternring.carriage;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingTuning;
import com.sparky.lanternring.corps.CorpsVillager;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** BLUEVILLAGE: the carriage, its horse, the two items that place it, and how carriages come to villages by themselves. */
public final class Carriages {
	public static final EntityType<HopeCarriage> CARRIAGE = register("hope_carriage",
			EntityType.Builder.<HopeCarriage>of(HopeCarriage::new, MobCategory.MISC).sized(2.3f, 3.4f).eyeHeight(2f).clientTrackingRange(12)
					.updateInterval(2).noLootTable());
	public static final EntityType<CarriageHorse> HORSE = register("carriage_horse",
			EntityType.Builder.<CarriageHorse>of(CarriageHorse::new, MobCategory.CREATURE).sized(1.4f, 1.95f).eyeHeight(1.8f)
					.passengerAttachments(1.9f).clientTrackingRange(12).updateInterval(2).noLootTable());

	/** Yours to drive: a carriage and its horse. */
	public static final Item CARRIAGE_ITEM = item("hope_carriage", false);
	/** One with a coachman, who sets off on his round. */
	public static final Item COACHMAN_ITEM = item("hope_carriage_coachman", true);

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item item(String name, boolean coachman) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new CarriageItem(new Item.Properties().stacksTo(1).setId(key), coachman));
	}

	private static final class CarriageItem extends Item {
		private final boolean coachman;

		CarriageItem(Properties props, boolean coachman) {
			super(props);
			this.coachman = coachman;
		}

		@Override
		public InteractionResult useOn(UseOnContext ctx) {
			if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
			// It looks the way you look, its horse ahead of it.
			if (place(level, ctx.getClickLocation(), ctx.getRotation(), coachman) == null) return InteractionResult.FAIL;
			ctx.getItemInHand().consume(1, ctx.getPlayer());
			return InteractionResult.SUCCESS;
		}
	}

	@Nullable
	public static HopeCarriage place(ServerLevel level, Vec3 at, float yaw, boolean coachman) {
		HopeCarriage c = CARRIAGE.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
		if (c == null) return null;
		c.snapTo(at.x, at.y, at.z, yaw, 0);
		if (!coachman) c.withoutCoachman();
		level.addFreshEntity(c);
		return c;
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(HORSE, CarriageHorse.createAttributes());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> out.accept(COACHMAN_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(CARRIAGE_ITEM));
		ServerTickEvents.END_SERVER_TICK.register(Carriages::arrivals);
	}

	/**
	 * Like the wandering trader: by day, now and then a carriage drives up to a village a player is near. A Blue
	 * Lantern village gets one four times as often.
	 */
	private static void arrivals(MinecraftServer server) {
		if (server.getTickCount() % 600 != 300) return;
		ServerLevel level = server.overworld();
		if (level.isDarkOutside()) return;
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !level.getEntitiesOfClass(HopeCarriage.class, p.getBoundingBox().inflate(128)).isEmpty()) continue;
			BlockPos town = null;
			int chance = RingTuning.CARRIAGE_CALL.ticks() / 600;
			for (CorpsVillager v : level.getEntitiesOfClass(CorpsVillager.class, p.getBoundingBox().inflate(64), v -> v.corps() == Corps.BLUE && v.leads())) {
				town = v.homePos();
				chance /= 4;
				break;
			}
			if (town == null) town = level.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), p.blockPosition(), 64, PoiManager.Occupancy.ANY).orElse(null);
			if (town != null && level.getRandom().nextInt(Math.max(1, chance)) == 0) send(level, town);
		}
	}

	/** Sets a carriage down on the edge of a village, on a road if there is one, driving in. Null if there's no room. */
	@Nullable
	public static HopeCarriage send(ServerLevel level, BlockPos town) {
		Vec3 best = null;
		double bestScore = 0;
		RandomSource random = level.getRandom();
		for (int i = 0; i < 40; i++) {
			double a = random.nextDouble() * Math.PI * 2, r = 30 + random.nextInt(22);
			int x = town.getX() + (int) (Math.cos(a) * r), z = town.getZ() + (int) (Math.sin(a) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) continue;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - town.getY()) > 12 || !flat(level, x, y, z)) continue;
			double score = 1 + (RoadPlan.isRoad(level.getBlockState(new BlockPos(x, y - 1, z))) ? 3 : 0) + random.nextDouble();
			if (score > bestScore) {
				bestScore = score;
				best = new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		if (best == null) return null;
		HopeCarriage c = place(level, best, CarriageMaths.yawOf(Vec3.atBottomCenterOf(town).subtract(best)), true);
		if (c != null) c.route().sendTo(town);
		return c;
	}

	/** Room for horse and carriage whichever way it points: level, dry and open for five blocks round. */
	private static boolean flat(ServerLevel level, int x, int y, int z) {
		for (int dx = -5; dx <= 5; dx++) {
			for (int dz = -5; dz <= 5; dz++) {
				if (!level.hasChunk(x + dx >> 4, z + dz >> 4)) return false;
				int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz);
				if (Math.abs(h - y) > 1 || !level.getFluidState(new BlockPos(x + dx, h - 1, z + dz)).isEmpty()) return false;
			}
		}
		return true;
	}

	private Carriages() {
	}
}
