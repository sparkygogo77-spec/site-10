package com.sparky.lanternring.mob;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.util.RandomSource;

/**
 * MODPOLISH: J's creatures from lanternring/beasts.json, one entity type each (lanternring:&lt;id&gt;), with their
 * attributes, spawn eggs, homes and spawn rules. A row marked "subpar" (his best rating 4 or under, no design he liked)
 * stays in the game (eggs, /summon) but out of natural spawning while the switch in config/lanternring-mobs.json says
 * {"subparSpawns": false}, the default.
 */
public final class Beasts {
	public static final Map<String, BeastKind> KINDS = BeastKind.load();
	public static final Map<String, EntityType<Beast>> TYPES = new LinkedHashMap<>();
	private static final Map<EntityType<?>, BeastKind> BY_TYPE = new IdentityHashMap<>();
	/** The switch: whether subpar creatures (and the mod's other subpar mobs) spawn by themselves. */
	public static boolean subparSpawns;

	static {
		for (BeastKind k : KINDS.values()) {
			ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(k.id));
			EntityType<Beast> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
					EntityType.Builder.<Beast>of(factory(k), category(k)).sized(k.width, k.height).eyeHeight(k.eye)
							.noLootTable().clientTrackingRange(k.boss ? 32 : k.height > 8 ? 16 : 10).build(key));
			TYPES.put(k.id, type);
			BY_TYPE.put(type, k);
		}
	}

	/** SEAPOLISH: the kraken and the megalodon hunt in their own ways; every other row is a plain {@link Beast}. */
	private static EntityType.EntityFactory<Beast> factory(BeastKind k) {
		return switch (k.id) {
			case "kraken" -> Kraken::new;
			case "megalodon" -> Megalodon::new;
			default -> Beast::new;
		};
	}

	public static BeastKind kindOf(EntityType<?> type) {
		BeastKind k = BY_TYPE.get(type);
		if (k == null) throw new IllegalStateException("not a beast: " + type);
		return k;
	}

	private static MobCategory category(BeastKind k) {
		return k.home == BeastKind.Home.WATER ? MobCategory.WATER_CREATURE : k.hostile && k.height < 4 ? MobCategory.MONSTER : MobCategory.CREATURE;
	}

	/** Reads the switch, writing it with its default the first time. */
	static void readSwitch() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("lanternring-mobs.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(file)) {
				JsonObject o = gson.fromJson(Files.readString(file), JsonObject.class);
				subparSpawns = o != null && o.has("subparSpawns") && o.get("subparSpawns").getAsBoolean();
			} else {
				JsonObject o = new JsonObject();
				o.addProperty("_readme", "MODPOLISH: true lets J's subpar mobs (best rating 4 or under: " + String.join(", ", subpar()) + ") spawn by themselves again. They stay in the game either way: eggs and /summon.");
				o.addProperty("subparSpawns", false);
				Files.createDirectories(file.getParent());
				Files.writeString(file, gson.toJson(o));
			}
		} catch (Exception e) {
			LanternRing.LOGGER.warn("lanternring-mobs.json: {}", e.toString());
		}
	}

	/** The ids of every creature marked subpar. */
	public static List<String> subpar() {
		List<String> out = new ArrayList<>();
		for (BeastKind k : KINDS.values()) if (k.subpar) out.add(k.id);
		return out;
	}

	/**
	 * The way to call Cthulhu: stand in deep ocean water and use a Heart of the Sea. The heart is taken, the sea goes
	 * dark and it rises forty blocks off. One at a time.
	 */
	private static void callTheDeep() {
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
			var stack = player.getItemInHand(hand);
			if (!(level instanceof net.minecraft.server.level.ServerLevel server) || !stack.is(net.minecraft.world.item.Items.HEART_OF_THE_SEA)) return net.minecraft.world.InteractionResult.PASS;
			EntityType<Beast> type = TYPES.get("cthulhu");
			if (type == null || !player.isInWater() || !server.getBiome(player.blockPosition()).is(net.minecraft.tags.BiomeTags.IS_DEEP_OCEAN)) return net.minecraft.world.InteractionResult.PASS;
			if (!server.getEntities(type, e -> e.isAlive()).isEmpty()) {
				player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("entity.lanternring.cthulhu.already"));
				return net.minecraft.world.InteractionResult.FAIL;
			}
			Beast c = type.create(server, EntitySpawnReason.TRIGGERED);
			if (c == null) return net.minecraft.world.InteractionResult.PASS;
			var look = player.getLookAngle().multiply(1, 0, 1).normalize();
			double x = player.getX() + look.x * 40, z = player.getZ() + look.z * 40;
			int floor = server.getHeight(Heightmap.Types.OCEAN_FLOOR, (int) Math.floor(x), (int) Math.floor(z));
			c.snapTo(x, floor, z, (float) Math.toDegrees(Math.atan2(-look.x, look.z)) + 180f, 0);
			c.setTarget(player);
			server.addFreshEntity(c);
			if (!player.isCreative()) stack.shrink(1);
			Beast.storm(server, true);
			server.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ELDER_GUARDIAN_CURSE, net.minecraft.sounds.SoundSource.HOSTILE, 4f, 0.4f);
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("entity.lanternring.cthulhu.called"));
			return net.minecraft.world.InteractionResult.SUCCESS;
		});
	}

	public static void init() {
		MobSounds.register();
		SeaSettings.init();
		SeaBlood.init();
		readSwitch();
		callTheDeep();
		for (BeastKind k : KINDS.values()) {
			EntityType<Beast> type = TYPES.get(k.id);
			FabricDefaultAttributeRegistry.register(type, Beast.attributes(k));
			boolean water = k.home == BeastKind.Home.WATER;
			SpawnPlacements.register(type, water ? SpawnPlacementTypes.IN_WATER : SpawnPlacementTypes.ON_GROUND,
					water ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Beasts::checkSpawn);
			if (k.spawnWeight <= 0 || k.biomes.isEmpty() || (k.subpar && !subparSpawns)) continue;
			List<ResourceKey<Biome>> keys = new ArrayList<>();
			for (String b : k.biomes) keys.add(ResourceKey.create(Registries.BIOME, Identifier.parse(b)));
			@SuppressWarnings("unchecked")
			ResourceKey<Biome>[] arr = keys.toArray(new ResourceKey[0]);
			BiomeModifications.addSpawn(BiomeSelectors.includeByKey(arr), category(k), type, k.spawnWeight, k.spawnMin, k.spawnMax);
		}
	}

	/** Rare enough to be an event: land creatures on open ground by day, sea creatures in deep enough water. */
	static boolean checkSpawn(EntityType<Beast> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		BeastKind k = kindOf(type);
		if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) return true;
		if (k.subpar && !subparSpawns) return false;
		if (k.home == BeastKind.Home.WATER) {
			int deep = 0;
			while (deep < 12 && level.getFluidState(pos.below(deep)).is(FluidTags.WATER)) deep++;
			return deep >= Math.min(10, Math.max(3, (int) k.height)) && random.nextInt(k.boss ? 40 : 4) == 0;
		}
		boolean ground = level.getBlockState(pos.below()).isSolid() && !level.getFluidState(pos).is(FluidTags.WATER);
		boolean shore = k.home == BeastKind.Home.BOTH && level.getFluidState(pos).is(FluidTags.WATER);
		return (ground || shore) && random.nextInt(3) == 0;
	}

	private Beasts() {
	}
}
