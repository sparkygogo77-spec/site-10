package com.sparky.lanternring.sea;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.mob.MobEggs;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Everything that lives in the deep seas, and the relic at the bottom. Where they appear is in tools/deepseas_worldgen.py. */
public final class SeaMobs {
	public static final Map<SeaKind, EntityType<SeaCreature>> TYPES = new EnumMap<>(SeaKind.class);
	/** The star that lies at the very bottom: carry it and the deep no longer weighs on you; lay it on the altar and the sleeper hears. */
	public static final Item DEEP_STAR = item("deep_star", new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());

	private SeaMobs() {
	}

	private static Item item(String name, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(props.setId(key)));
	}

	public static EntityType<SeaCreature> type(SeaKind k) {
		return TYPES.get(k);
	}

	public static void init() {
		SeaSounds.init();
		PayloadTypeRegistry.clientboundPlay().register(SeaFxPayload.TYPE, SeaFxPayload.CODEC);
		for (SeaKind k : SeaKind.values()) {
			ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(k.id));
			EntityType<SeaCreature> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SeaCreature>of((t, level) -> new SeaCreature(t, level, k), k.category)
					.sized(k.width, k.height).eyeHeight(k.height * 0.6f).clientTrackingRange(k.health > 80 ? 10 : 6).updateInterval(2).build(key));
			TYPES.put(k, type);
			FabricDefaultAttributeRegistry.register(type, SeaCreature.attributes(k));
			SpawnPlacements.register(type, SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (t, level, reason, pos, r) -> spawns(k, level, reason, pos, r));
			MobEggs.egg(k.id, type);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(DEEP_STAR));
		DeepWater.init();
		SleeperAltar.init();
	}

	/** Deep enough, with room for the whole animal, floor dwellers on the floor, and giants far apart. */
	private static boolean spawns(SeaKind k, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource r) {
		if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) return true;
		int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ());
		if (pos.getY() < floor || pos.getY() > k.high || !k.crawls && pos.getY() < k.low) return false;
		if (k.crawls && pos.getY() > floor + 3) return false;
		boolean giant = k.health > 80;
		if (giant && r.nextInt(k == SeaKind.REEF_CRAB ? 2 : 4) != 0) return false;
		int w = (int) Math.ceil(k.width / 2), h = (int) Math.ceil(k.height);
		for (int x = -w; x <= w; x += Math.max(1, w)) {
			for (int z = -w; z <= w; z += Math.max(1, w)) {
				for (int y = giant && k.crawls ? 3 : 0; y <= h; y += Math.max(1, h / 2)) if (!SeaCreature.wet(level.getLevel(), pos.getX() + x, pos.getY() + y, pos.getZ() + z)) return false;
			}
		}
		if (!giant) return true;
		double apart = k == SeaKind.REEF_CRAB ? 48 : 110;
		return level.getEntitiesOfClass(SeaCreature.class, new AABB(pos).inflate(apart, 90, apart), s -> s.kind == k).isEmpty();
	}

	/** The ground jumps under everyone near. */
	public static void quake(ServerLevel level, Vec3 at, float strength, float range) {
		send(level, new SeaFxPayload(SeaFxPayload.QUAKE, at, strength, range));
	}

	static void send(ServerLevel level, SeaFxPayload fx) {
		for (ServerPlayer p : level.players()) if (p.position().closerThan(fx.at(), fx.range() * 1.5) && ServerPlayNetworking.canSend(p, SeaFxPayload.TYPE)) ServerPlayNetworking.send(p, fx);
	}
}
