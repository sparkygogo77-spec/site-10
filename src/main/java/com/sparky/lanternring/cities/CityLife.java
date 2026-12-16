package com.sparky.lanternring.cities;

import com.mojang.serialization.Codec;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.carriage.Carriages;
import com.sparky.lanternring.cities.CitySites.City;
import com.sparky.lanternring.cities.Plot.Spot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The cities while somebody is near: who lives there, what is on the stalls and what it costs, the lamps, and the wizard's doings. */
public final class CityLife {
	public static final EntityType<Townsman> TOWNSMAN = register();
	/** How near a player comes before a city is peopled and runs. */
	private static final int NEAR = CityPlan.R + 60;
	/** Set by tests: every wizard's and smith's skill. -1: chance. */
	public static volatile int testSkill = -1;

	private static final Map<ResourceKey<Level>, Map<Long, Town>> TOWNS = new HashMap<>();

	private CityLife() {
	}

	private static EntityType<Townsman> register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id("townsman"));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Townsman>of(Townsman::new, MobCategory.MISC).sized(0.6f, 1.95f).eyeHeight(1.62f).clientTrackingRange(8).build(key));
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(TOWNSMAN, Townsman.createAttributes());
		ServerTickEvents.END_SERVER_TICK.register(CityLife::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> TOWNS.clear());
		Wonders.init();
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (server.getTickCount() % 40 == 7) for (ServerPlayer p : level.players()) {
			var chunks = level.getChunkSource();
			City c = CitySites.in(level.getSeed(), Math.floorDiv(p.getBlockX(), CitySites.REGION), Math.floorDiv(p.getBlockZ(), CitySites.REGION), chunks.getGenerator(), chunks.randomState(), level);
			if (c == null || Math.abs(p.getBlockX() - c.x()) > NEAR || Math.abs(p.getBlockZ() - c.z()) > NEAR) continue;
			Town t = TOWNS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).computeIfAbsent(c.key(), k -> new Town(level, c));
			t.seen = server.getTickCount();
		}
		Map<Long, Town> towns = TOWNS.get(level.dimension());
		if (towns == null) return;
		towns.values().removeIf(t -> server.getTickCount() - t.seen > 1200);
		for (Town t : towns.values()) t.tick();
	}

	public static @Nullable Town town(ServerLevel level, long key) {
		Map<Long, Town> m = TOWNS.get(level.dimension());
		return m == null ? null : m.get(key);
	}

	/** What a man of this trade and skill would sell, for tests. */
	public static net.minecraft.world.item.trading.MerchantOffers goods(ServerLevel level, String trade, int skill, long seed) {
		var o = new net.minecraft.world.item.trading.MerchantOffers();
		CityTrades.fill(level, o, trade, skill, RandomSource.create(seed));
		return o;
	}

	/** Whether a running city is under this place. */
	public static boolean over(ServerLevel level, BlockPos p) {
		Map<Long, Town> m = TOWNS.get(level.dimension());
		return m != null && m.values().stream().anyMatch(t -> Math.abs(t.city.x() - p.getX()) < 130 && Math.abs(t.city.z() - p.getZ()) < 130);
	}

	/** Which cities already have their people. */
	public static final class Peopled extends SavedData {
		private static final Codec<Peopled> CODEC = Codec.LONG.listOf().xmap(l -> {
			Peopled p = new Peopled();
			p.cities.addAll(l);
			return p;
		}, p -> List.copyOf(p.cities));
		static final SavedDataType<Peopled> TYPE = new SavedDataType<>(LanternRing.id("cities"), Peopled::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
		final Set<Long> cities = new HashSet<>();
	}

	// ---- one city -----------------------------------------------------------------------------------------------------

	public static final class Town {
		/** A street lamp by day and by night: blue glass, and the same blue with light in it. */
		private static final BlockState DARK = CityStamp.state("minecraft:blue_stained_glass"), LIGHT = CityStamp.state("lanternring:hope_lamp");
		public final ServerLevel level;
		public final City city;
		public final CityStamp.Built built;
		/** How rich and how well defended (0 to 3, see CityPlan). */
		public final int rank;
		/** The bell: something hostile is in or at the city. Everyone who can fight, fights (see Defence). */
		public boolean alarm;
		/** What is hostile here now, and who hurt one of us lately (entity id, until when). */
		private List<net.minecraft.world.entity.LivingEntity> threats = List.of();
		private final Map<Integer, Long> enemies = new HashMap<>();
		/** Players who fought beside the town: they may be taught. Who was taught what. */
		final Set<java.util.UUID> helpers = new HashSet<>();
		final Set<String> taught = new HashSet<>();
		private String call = "";
		private long callAt = -999;
		private int quiet;
		/** Each good on sale here, and how many are on its stall. */
		public final Map<String, Integer> stock = new LinkedHashMap<>();
		private final Set<String> open = new HashSet<>();
		private final List<Spot> spots;
		private final Map<String, List<Spot>> kinds = new HashMap<>();
		private final long[] standing;
		private final List<BlockPos> missing = new ArrayList<>();
		private List<Townsman> folk = List.of();
		private int cursor, seen, resting;
		private long whaleDay = -1, litDay = -1;
		private @Nullable List<BlockPos> hurt;

		Town(ServerLevel level, City c) {
			this.level = level;
			city = c;
			built = CityStamp.get(c);
			rank = c.rank();
			spots = built.plan.plot.spots;
			for (Spot s : spots) {
				kinds.computeIfAbsent(s.kind(), k -> new ArrayList<>()).add(s);
				if (s.kind().startsWith("stall:")) stock.putIfAbsent(s.kind().substring(6), 3 + c.rank() * 2 + Math.floorMod(s.x() * 7 + s.z(), 7));
			}
			// What a great wizard would put back: plain standing stone and timber, not what people move or grow.
			standing = built.plan.plot.blocks.entrySet().stream().filter(e -> Plot.ky(e.getKey()) >= 0 && CityStamp.state(e.getValue()).isSolidRender() && !e.getValue().contains("grass_block")
					&& !e.getValue().contains("farmland")).mapToLong(Map.Entry::getKey).filter(k -> spots.stream().noneMatch(s -> s.kind().startsWith("stock") && Plot.key(s.x(), s.y(), s.z()) == k)).toArray();
		}

		public List<Townsman> folk() {
			return folk;
		}

		public List<Spot> kind(String kind) {
			return kinds.getOrDefault(kind, List.of());
		}

		public List<net.minecraft.world.entity.LivingEntity> threats() {
			return threats;
		}

		/** Somebody hurt one of us: an enemy of the town for a minute, golem, player or anything. */
		void enemy(net.minecraft.world.entity.LivingEntity e) {
			if (e instanceof Townsman) return;
			if (e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) return;
			enemies.put(e.getId(), level.getGameTime() + 1200);
		}

		private boolean hostile(net.minecraft.world.entity.LivingEntity e) {
			if (!e.isAlive() || e instanceof Townsman) return false;
			if (SiegeHook.foe(this, e)) return true;
			if (enemies.containsKey(e.getId())) return !(e instanceof ServerPlayer p) || !p.isCreative() && !p.isSpectator();
			if (e instanceof net.minecraft.world.entity.animal.golem.IronGolem g) return g.getTarget() instanceof Townsman;
			return com.sparky.lanternring.ally.ConstructAlly.isBadMob(e) && (CityPlan.inside(e.getBlockX() - city.x(), e.getBlockZ() - city.z()) || e instanceof net.minecraft.world.entity.Mob m && m.getTarget() instanceof Townsman);
		}

		/** Said out loud by whoever is leading: everyone near the city sees it, for a moment. */
		public void call(String what) {
			long now = level.getGameTime();
			if (what.equals(call) && now - callAt < 200 || now - callAt < 50) return;
			call = what;
			callAt = now;
			for (ServerPlayer p : level.players()) if (Math.abs(p.getX() - city.x()) < NEAR && Math.abs(p.getZ() - city.z()) < NEAR) p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(what));
		}

		public String lastCall() {
			return call;
		}

		/** The thing a fighter should go for: near, and with the fewest already on it. */
		net.minecraft.world.entity.@Nullable LivingEntity foeFor(Townsman t) {
			net.minecraft.world.entity.LivingEntity best = null;
			double score = Double.MAX_VALUE;
			for (var e : threats) {
				if (!e.isAlive()) continue;
				int on = 0;
				for (Townsman o : folk) if (o != t && o.foe == e) on++;
				double q = t.distanceTo(e) + on * (Defence.big(e) ? 2 : 6);
				if (q < score) {
					score = q;
					best = e;
				}
			}
			return best;
		}

		@Nullable Spot post(Townsman t) {
			Set<Spot> taken = new HashSet<>();
			for (Townsman o : folk) if (o != t && o.post != null) taken.add(o.post);
			return Defence.nearestPost(this, t, taken);
		}

		/** The bell, every half second: who is hostile, who helped, and whether it is over. */
		private void guard() {
			long now = level.getGameTime();
			enemies.values().removeIf(until -> until < now);
			AABB box = new AABB(city.x() - CityPlan.R - 12, city.y() - 30, city.z() - CityPlan.R - 12, city.x() + CityPlan.R + 12, city.y() + 70, city.z() + CityPlan.R + 12);
			threats = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box, this::hostile);
			for (var e : threats) if (e.getLastHurtByMob() instanceof ServerPlayer p && e.tickCount - e.getLastHurtByMobTimestamp() < 60) helpers.add(p.getUUID());
			if (!threats.isEmpty()) {
				quiet = 0;
				if (!alarm) {
					alarm = true;
					Spot w = first("well", "well");
					if (w != null) level.playSound(null, pos(w), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3f, 0.8f);
					var e = threats.get(0);
					double dx = e.getX() - city.x(), dz = e.getZ() - city.z();
					String side = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? "east" : "west" : dz > 0 ? "south" : "north";
					call(e instanceof net.minecraft.world.entity.animal.golem.IronGolem ? "The bell! A golem's turned on us, " + side + " side." : "The bell! Trouble on the " + side + " side.");
				}
			} else if (alarm && ++quiet > 8) {
				alarm = false;
				call("It's over. Back to work.");
			}
		}

		/** Look at somebody and you see what he is thinking; while the bell goes you hear the calls instead. */
		private void thoughts() {
			long now = level.getGameTime();
			for (ServerPlayer p : level.players()) {
				if (Math.abs(p.getX() - city.x()) > NEAR || Math.abs(p.getZ() - city.z()) > NEAR) continue;
				if (alarm && now - callAt < 60) continue;
				Vec3 eye = p.getEyePosition(), look = p.getViewVector(1);
				Townsman best = null;
				double bestDot = 0.985;
				for (Townsman t : folk) {
					Vec3 to = t.getEyePosition().subtract(eye);
					double d = to.length();
					if (d > 14 || d < 0.5) continue;
					double dot = to.scale(1 / d).dot(look);
					if (dot > bestDot && p.hasLineOfSight(t)) {
						bestDot = dot;
						best = t;
					}
				}
				if (best != null && !best.thought().isEmpty()) p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(best.thought()));
			}
		}

		public BlockPos pos(Spot s) {
			return new BlockPos(city.x() + s.x(), city.y() + s.y(), city.z() + s.z());
		}

		@Nullable Spot spot(int i) {
			return i >= 0 && i < spots.size() ? spots.get(i) : null;
		}

		@Nullable Spot first(String kind, String or) {
			List<Spot> l = kinds.getOrDefault(kind, kinds.get(or));
			return l == null ? null : l.get(0);
		}

		@Nullable Spot random(String kind, RandomSource r) {
			List<Spot> l = kinds.get(kind);
			return l == null ? first("well", "well") : l.get(r.nextInt(l.size()));
		}

		@Nullable Spot door(int bed) {
			Spot b = spot(bed);
			if (b != null) for (Spot s : kinds.getOrDefault("door", List.of())) if (s.house() == b.house()) return s;
			return b;
		}

		/** The ladder of that house which ends on the floor at height y, or its nearest. */
		@Nullable Spot ladder(int house, int y) {
			Spot best = null;
			for (Spot s : kinds.getOrDefault("ladder", List.of())) if (s.house() == house && (best == null || Math.abs(s.y() - y) < Math.abs(best.y() - y))) best = s;
			return best;
		}

		private void tick() {
			long now = level.getGameTime();
			if (now % 20 == 3) {
				AABB box = new AABB(city.x() - 80, city.y() - 20, city.z() - 80, city.x() + 80, city.y() + 70, city.z() + 80);
				folk = level.getEntitiesOfClass(Townsman.class, box, t -> t.isAlive() && t.cityKey() == city.key());
				Peopled p = level.getDataStorage().computeIfAbsent(Peopled.TYPE);
				if (!p.cities.contains(city.key()) && level.hasChunksAt(city.x() - 62, city.z() - 62, city.x() + 62, city.z() + 62)) {
					p.cities.add(city.key());
					p.setDirty();
					people();
				}
			}
			if (now % 10 == 5) guard();
			if (now % 8 == 1) thoughts();
			long t = level.getOverworldClockTime() % 24000;
			if (t > 200 && t < 11000 && now % 3 == 0) {
				List<Spot> lamps = kinds.getOrDefault("lamp", List.of());
				if (!lamps.isEmpty()) lamp(lamps.get((int) (now / 3 % lamps.size())), false);
			}
			inspect();
			SiegeHook.tick(this);
		}

		/** Everyone gets a bed first; then the shops, stalls and errands are shared out. */
		private void people() {
			RandomSource r = RandomSource.create(city.seed() ^ 77);
			Map<Integer, Integer> beds = new LinkedHashMap<>();
			List<Integer> spare = new ArrayList<>();
			for (int i = 0; i < spots.size(); i++) if (spots.get(i).kind().equals("bed") && beds.putIfAbsent(spots.get(i).house(), i) != null) spare.add(i);
			int n = 0;
			Map<String, Integer> jobs = new HashMap<>();
			for (int i = 0; i < spots.size(); i++) {
				Spot s = spots.get(i);
				if (s.kind().startsWith("job:")) {
					String job = s.kind().substring(4);
					Integer bed = beds.remove(s.house());
					if (bed == null) continue;
					String coat = !job.equals("smith") ? job : List.of("weaponsmith", "toolsmith", "armorer").get(jobs.merge(job, 1, Integer::sum) % 3);
					spawn("shop", job, coat, bed, find(s.house(), "work"), find(s.house(), "counter"), job.equals("smith") ? skill(r, 2) : skill(r, 0));
				} else if (s.kind().equals("wizard")) {
					// A wizard with a cathedral is often a great one; nothing about him says so.
					Integer bed = beds.remove(s.house());
					if (bed != null) spawn("wizard", "wizard", "cleric", bed, find(s.house(), "work"), i, testSkill >= 0 ? testSkill : r.nextInt(5) < 3 ? 3 : skill(r, 1));
				}
			}
			spare.addAll(0, beds.values());
			for (int i = 0; i < spots.size(); i++) if (spots.get(i).kind().startsWith("stall:") && n < spare.size()) {
				String good = spots.get(i).kind().substring(6);
				String coat = Map.of("bread", "farmer", "meat", "butcher", "fish", "fisherman", "cloth", "shepherd", "books", "librarian", "tools", "toolsmith").getOrDefault(good, "leatherworker");
				spawn("stall", good, coat, spare.get(n++), -1, i, skill(r, 0));
			}
			// A richer town is a fuller one.
			List<String> roles = new ArrayList<>(List.of("porter", "porter", "porter", "lamps", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk", "folk"));
			for (int i = 0; i < rank * 4; i++) roles.add(i % 4 == 0 ? "porter" : "folk");
			if (rank == 0) roles.subList(10, roles.size()).clear();
			for (String role : roles) {
				if (n < spare.size()) spawn(role, "", List.of("", "farmer", "mason", "shepherd").get(r.nextInt(4)), spare.get(n++), -1, -1, 0);
			}
			int[] g = CityPlan.gate(city.seed(), city.plan(), 0);
			Vec3 at = new Vec3(city.x() + g[0] + 0.5, city.y() + 1, city.z() + g[1] + 14.5);
			if (level.hasChunkAt(BlockPos.containing(at))) Carriages.place(level, Vec3.atBottomCenterOf(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at))), 180, true);
		}

		private int find(int house, String kind) {
			for (int i = 0; i < spots.size(); i++) if (spots.get(i).house() == house && spots.get(i).kind().equals(kind)) return i;
			return -1;
		}

		/** Most are ordinary, few are good, one in fifty or so is great. tries: the best of that many extra goes. */
		private static int skill(RandomSource r, int tries) {
			if (testSkill >= 0) return testSkill;
			int best = 0;
			for (int i = 0; i <= tries; i++) {
				int q = r.nextInt(100);
				best = Math.max(best, q < 62 ? 0 : q < 88 ? 1 : q < 98 ? 2 : 3);
			}
			return best;
		}

		private void spawn(String role, String trade, String coat, int bed, int work, int counter, int skill) {
			Townsman t = TOWNSMAN.create(level, EntitySpawnReason.STRUCTURE);
			if (t == null) return;
			t.settle(this, role, trade, coat, bed, work, counter, skill);
			Spot at = counter >= 0 ? spot(counter) : door(bed);
			t.snapTo(Vec3.atBottomCenterOf(pos(at)), at.yaw(), 0);
			level.addFreshEntity(t);
		}

		// ---- the market -----------------------------------------------------------------------------------------------

		/** Dear when the stall is nearly bare, cheap when it is full. */
		public int price(String good) {
			int n = stock.getOrDefault(good, 0);
			return n < 3 ? 4 : n < 7 ? 3 : 2;
		}

		public boolean selling(String good) {
			return open.contains(good);
		}

		String shortest() {
			return stock.entrySet().stream().min(Comparator.comparingInt(Map.Entry::getValue)).map(Map.Entry::getKey).orElse("bread");
		}

		ItemStack goods(String good) {
			return new ItemStack(CityTrades.GOODS.getOrDefault(good, Items.BREAD));
		}

		boolean take(String good) {
			if (stock.getOrDefault(good, 0) <= 0) return false;
			stock.merge(good, -1, Integer::sum);
			show(good);
			return true;
		}

		void deliver(String good, int n) {
			stock.merge(good, n, (a, b) -> Math.min(12, a + b));
			show(good);
		}

		void paid(String good, int coins) {
			for (Townsman t : folk) if (t.role().equals("stall") && t.trade().equals(good)) t.pay(coins);
		}

		boolean customerAt(String good) {
			Spot s = first("buyer:" + good, "well");
			return s != null && !level.getEntitiesOfClass(Townsman.class, new AABB(pos(s)).inflate(1), t -> !t.role().equals("stall")).isEmpty();
		}

		void open(String good) {
			if (open.add(good)) show(good);
		}

		void close(String good) {
			if (open.remove(good)) show(good);
		}

		/** The counter shows what there is: up to three heaps by day, bare boards at night. */
		private void show(String good) {
			List<Spot> at = kinds.getOrDefault("stock:" + good, List.of());
			int n = open.contains(good) ? (stock.getOrDefault(good, 0) + 3) / 4 : 0;
			for (int i = 0; i < at.size(); i++) {
				BlockPos p = pos(at.get(i));
				BlockState want = i < n ? built.want(p.getX(), p.getY(), p.getZ()) : Blocks.AIR.defaultBlockState();
				if (want != null && level.getBlockState(p) != want) level.setBlock(p, want, 2);
			}
		}

		// ---- lamps and wonders ----------------------------------------------------------------------------------------

		private boolean lit(Spot s) {
			return !level.getBlockState(pos(s)).is(DARK.getBlock());
		}

		void lamp(Spot s, boolean on) {
			BlockPos p = pos(s);
			BlockState b = level.getBlockState(p), want = on ? LIGHT : DARK;
			if (b != want && (b == LIGHT || b == DARK)) level.setBlock(p, want, 2);
		}

		/** Lights the lamp he is standing by. */
		void light(@Nullable Spot by) {
			Spot s = null;
			if (by != null) for (Spot l : kinds.getOrDefault("lamp", List.of())) if (Math.abs(l.x() - by.x()) + Math.abs(l.z() - by.z()) == 1) s = l;
			if (s == null) return;
			lamp(s, true);
			Vec3 c = Vec3.atCenterOf(pos(s));
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 6, 0.3, 0.3, 0.3, 0.01);
			level.playSound(null, pos(s), SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.5f, 1.2f);
		}

		@Nullable Spot darkLamp(BlockPos from) {
			Spot best = null;
			for (Spot s : kinds.getOrDefault("lamp", List.of())) if (!lit(s) && (best == null || pos(s).distSqr(from) < pos(best).distSqr(from))) best = s;
			// He stands beside the post, not on it.
			if (best != null) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int gy = built.plan.level(best.x() + d[0], best.z() + d[1]);
				BlockPos p = new BlockPos(city.x() + best.x() + d[0], city.y() + gy + 1, city.z() + best.z() + d[1]);
				if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return new Spot("lamp", best.x() + d[0], gy + 1, best.z() + d[1], 0, -1);
			}
			return null;
		}

		private @Nullable Townsman wizard() {
			for (Townsman t : folk) if (t.role().equals("wizard")) return t;
			return null;
		}

		boolean wizardLights() {
			Townsman w = wizard();
			return w != null && w.skill() == 3;
		}

		private long day() {
			return level.getOverworldClockTime() / 24000;
		}

		boolean lampsDone() {
			return litDay == day();
		}

		/** Great: every lamp in the city takes light from his hand, nearest first. Otherwise a few sparks, and he looks at his sleeve. */
		void lampsByHand(Townsman by, boolean great) {
			litDay = day();
			if (great) Wonders.lampWave(this, by, kinds.getOrDefault("lamp", List.of()));
			else Wonders.fizzle(level, by);
		}

		boolean whaleToday() {
			return whaleDay != day() && Math.floorMod(day() * 31 + city.seed(), 3) == 0 && level.players().stream().anyMatch(p -> Math.hypot(p.getX() - city.x(), p.getZ() - city.z()) < 110);
		}

		void whale(Townsman by, boolean great) {
			whaleDay = day();
			Spot w = first("well", "well");
			if (great && w != null) Wonders.whale(this, by, pos(w).south(3));
			else Wonders.fizzle(level, by);
		}

		/** Walks the plan a little each tick and notes what stood there and does not. A dozen gone at once is damage, not a thief. */
		private void inspect() {
			if (resting > 0) resting--;
			if (resting > 0 || !wizardLights() || hurt != null || standing.length == 0) return;
			for (int i = 0; i < 2600; i++) {
				long k = standing[cursor];
				BlockPos p = new BlockPos(city.x() + Plot.kx(k), city.y() + Plot.ky(k), city.z() + Plot.kz(k));
				if (level.hasChunk(p.getX() >> 4, p.getZ() >> 4) && level.getBlockState(p).isAir()) missing.add(p);
				if (++cursor < standing.length) continue;
				cursor = 0;
				if (missing.size() >= 12) hurt = new ArrayList<>(missing);
				missing.clear();
				return;
			}
		}

		/** A place to stand near the damage, or null when all is whole. */
		@Nullable Spot broken() {
			if (hurt == null) return null;
			BlockPos p = hurt.get(hurt.size() / 2);
			Spot best = null;
			double far = Double.MAX_VALUE;
			for (Spot s : spots) {
				if (s.y() != built.plan.level(s.x(), s.z()) + 1 || s.kind().equals("bed") || s.kind().startsWith("stock") || s.kind().startsWith("ladder")) continue;
				double d = Math.abs(Math.sqrt(pos(s).distSqr(p)) - 9);
				if (d < far) {
					far = d;
					best = s;
				}
			}
			return best;
		}

		void mend(Townsman by) {
			if (hurt == null) return;
			// He sees all of it, not only what was noticed first.
			List<BlockPos> all = new ArrayList<>();
			Set<BlockPos> goods = new HashSet<>();
			for (Spot s : spots) if (s.kind().startsWith("stock")) goods.add(pos(s));
			built.plan.plot.blocks.forEach((k, what) -> {
				BlockPos p = new BlockPos(city.x() + Plot.kx(k), city.y() + Plot.ky(k), city.z() + Plot.kz(k));
				if (CityStamp.state(what).canBeReplaced() || goods.contains(p) || !level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return;
				if (level.getBlockState(p).canBeReplaced()) all.add(p);
			});
			Wonders.mend(this, by, all);
			hurt = null;
			missing.clear();
			cursor = 0;
			resting = 400;
		}
	}
}
