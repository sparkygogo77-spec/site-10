package com.sparky.lanternring.moon;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.moon.MoonSave.Trip;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Runs every trip on the server: who sets off, how far along they are, the change of world in the dark, the spot they
 * land on and the way home. The player's own game flies the body along {@link #line}; this only counts and checks.
 */
public final class MoonTrips {
	/** Players this near when they climb out fly together. */
	private static final double TOGETHER = 96;
	private static final int SEND_EVERY = 20;
	/** The pace keys each traveller holds (MoonNet.PacePayload), kept only while he flies. */
	private static final java.util.Map<UUID, Integer> PACE = new java.util.concurrent.ConcurrentHashMap<>();

	/** Sprint (bit 1) and sneak (bit 2) as his own game last told it, or the body's own flags for a player without one. */
	private static double pace(ServerPlayer p, double at) {
		Integer k = PACE.get(p.getUUID());
		if (k == null) return MoonPath.pace(at, p.isSprinting(), p.isShiftKeyDown());
		return MoonPath.pace(at, (k & 1) != 0, (k & 2) != 0);
	}

	private MoonTrips() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MoonTrips::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer p = handler.player;
			send(p, MoonNet.SettingsPayload.now(false));
			Trip t = MoonSave.get(server).trips.get(p.getUUID());
			if (t != null) {
				t.ready = false;
				sendTrip(p, t);
			} else if (MoonWorld.is(p.level())) {
				sendMap(p, home(server, p));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> EarthMap.clear());
		// Nothing hurts a traveller; /kill still works.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer p) || !travelling(p) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
		ServerPlayNetworking.registerGlobalReceiver(MoonNet.PacePayload.TYPE, (payload, context) -> PACE.put(context.player().getUUID(), payload.keys()));
		ServerPlayNetworking.registerGlobalReceiver(MoonNet.SettingsPayload.TYPE, (payload, context) -> {
			if (!mayChange(context.player())) return;
			payload.apply();
			changed(context.server());
		});
	}

	static boolean mayChange(ServerPlayer p) {
		return p.level().getServer().isSingleplayerOwner(p.nameAndId()) || p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	/** World settings changed: save them and tell everyone. */
	static void changed(MinecraftServer server) {
		MoonSettings.save();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, MoonNet.SettingsPayload.now(false));
	}

	static void send(ServerPlayer p, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(p, payload.type())) ServerPlayNetworking.send(p, payload);
	}

	public static boolean travelling(ServerPlayer p) {
		return trip(p) != null;
	}

	/** This player's trip, or null. */
	public static Trip trip(ServerPlayer p) {
		return MoonSave.get(p.level().getServer()).trips.get(p.getUUID());
	}

	/** Where the body is at {@code p}: straight up from where he left, or down onto his spot on the other side. */
	public static Vec3 line(boolean far, double p, int ticks, double x, double y, double z, BlockPos spot, double voidX, double voidZ) {
		if (!far) return new Vec3(x, y + MoonPath.rise(p, ticks), z);
		double k = MoonPath.smooth(MoonPath.DESCENT, 0.975, p);
		return new Vec3(voidX + (spot.getX() + 0.5 - voidX) * k, spot.getY() + MoonPath.drop(p, ticks), voidZ + (spot.getZ() + 0.5 - voidZ) * k);
	}

	private static Vec3 line(boolean far, Trip t) {
		return line(far, t.p, t.ticks, t.x, t.y, t.z, t.spot, t.voidX, t.voidZ);
	}

	private static void tick(MinecraftServer server) {
		MoonImpact.tick(server);
		MoonSave save = MoonSave.get(server);
		for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
			Trip t = save.trips.get(p.getUUID());
			if (t != null) fly(server, save, p, t);
			else if (leaving(p)) start(p);
		}
	}

	/** Past the build height and still going up, however he got there. */
	private static boolean leaving(ServerPlayer p) {
		Level level = p.level();
		if (level.dimension() != Level.OVERWORLD && !MoonWorld.is(level)) return false;
		if (p.isSpectator() || !p.isAlive() || p.getY() < level.getMaxY() + MoonSettings.START.get()) return false;
		return p.getAbilities().flying || p.getRootVehicle().getKnownMovement().y > 0.02 || p.getKnownMovement().y > 0.02;
	}

	/** Sets off from where the player is (also /moon fly, from anywhere in the open). */
	public static void start(ServerPlayer p) {
		MinecraftServer server = p.level().getServer();
		if (server.getLevel(MoonWorld.MOON) == null) return;
		MoonSave save = MoonSave.get(server);
		boolean out = !MoonWorld.is(p.level());
		p.stopRiding();
		if (p.isFallFlying()) p.stopFallFlying();

		Trip lead = null;
		UUID leader = null;
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			Trip o = save.trips.get(other.getUUID());
			if (o == null || o.out != out || o.p > 0.22 || other.level() != p.level() || Math.hypot(o.x - p.getX(), o.z - p.getZ()) > TOGETHER) continue;
			leader = o.leader != null && save.trips.containsKey(o.leader) ? o.leader : other.getUUID();
			lead = save.trips.get(leader);
			break;
		}

		int midX, midZ;
		BlockPos spot;
		if (out) {
			save.homes.put(p.getUUID(), p.blockPosition());
			midX = (int) MoonSettings.GROUND_X.get();
			midZ = (int) MoonSettings.GROUND_Z.get();
			int[] s = MoonPath.spot(save.spotOf(p.getUUID()), (int) MoonSettings.GROUND.get());
			int x = midX + s[0], z = midZ + s[1];
			spot = new BlockPos(x, (int) Math.round(MoonTerrain.at(x, z).height) + 1, z);
		} else {
			spot = home(server, p);
			midX = spot.getX();
			midZ = spot.getZ();
		}
		// Beside the landing ground's middle, so the beacon's beam does not run through him all the way down.
		if (out) midX += 30;
		double vx = midX + 0.5, vz = midZ + 0.5;
		if (lead != null && out) {
			vx += Math.max(-20, Math.min(20, p.getX() - lead.x));
			vz += Math.max(-20, Math.min(20, p.getZ() - lead.z));
		}
		for (int i = 1; i < 60 && taken(save, p, vx, vz); i++) {
			vx = midX + 0.5 + Math.cos(i * 2.4) * (3 + i * 0.5);
			vz = midZ + 0.5 + Math.sin(i * 2.4) * (3 + i * 0.5);
		}
		double ground = Math.max(60, p.getY() - ground(p.level(), p.getBlockX(), p.getBlockZ()).getY());
		Trip t = new Trip(out, lead != null ? lead.ticks : com.sparky.lanternring.moon.life.MoonGear.tripTicks(p, MoonSettings.tripTicks()), 0, p.getX(), p.getY(), p.getZ(), ground, p.getYRot(), spot, vx, vz);
		t.leader = leader;
		save.trips.put(p.getUUID(), t);
		save.setDirty();
		hold(p, true);
		sendTrip(p, t);
		LanternRing.LOGGER.info("{} sets off {} from {}", p.getPlainTextName(), out ? "for the moon" : "home", p.blockPosition());
	}

	/** Another traveller already flies this column of the void. */
	private static boolean taken(MoonSave save, ServerPlayer p, double x, double z) {
		for (var e : save.trips.entrySet()) {
			if (!e.getKey().equals(p.getUUID()) && Math.hypot(e.getValue().voidX - x, e.getValue().voidZ - z) < 3) return true;
		}
		return false;
	}

	/** Where the way home ends: where he last left the earth, or the world's spawn. */
	private static BlockPos home(MinecraftServer server, ServerPlayer p) {
		BlockPos left = MoonSave.get(server).homes.get(p.getUUID());
		return left != null ? left.atY(70) : server.overworld().getRespawnData().pos();
	}

	private static void sendTrip(ServerPlayer p, Trip t) {
		send(p, MoonNet.TripPayload.of(t, true));
		sendMap(p, t.out ? BlockPos.containing(t.x, 0, t.z) : t.spot);
	}

	private static void sendMap(ServerPlayer p, BlockPos round) {
		MinecraftServer server = p.level().getServer();
		UUID id = p.getUUID();
		EarthMap.round(server.overworld(), round.getX(), round.getZ()).thenAccept(rings -> server.execute(() -> {
			ServerPlayer now = server.getPlayerList().getPlayer(id);
			if (now != null) for (MoonNet.MapPayload ring : rings) send(now, ring);
		}));
	}

	private static void fly(MinecraftServer server, MoonSave save, ServerPlayer p, Trip t) {
		ServerLevel moon = server.getLevel(MoonWorld.MOON), from = t.out ? server.overworld() : moon, to = t.out ? moon : server.overworld();
		boolean far = p.level() == to;
		if (!p.isAlive() || p.isSpectator() || !far && p.level() != from || to == null || far && t.p < MoonPath.SWAP - 0.05) {
			end(save, p, t);
			return;
		}
		hold(p, true);
		p.resetFallDistance();

		// The far ground loads from the first second, and is asked for again every few seconds while he flies.
		BlockPos mid = t.out ? BlockPos.containing(MoonSettings.GROUND_X.get(), 0, MoonSettings.GROUND_Z.get()) : t.spot;
		if (t.waited++ % 60 == 0) {
			int radius = t.out ? Math.min(10, (int) MoonSettings.GROUND.get() / 2 + 2) : 4;
			to.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(mid), radius);
			to.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(t.spot), 3);
		}
		if (!t.ready && t.p > 0.3 && t.waited % 10 == 0 && loaded(to, t.spot) && loaded(to, mid)) {
			if (t.out) MoonMarker.raise(to, save, mid);
			t.spot = t.out ? landing(to, save, p, t) : homeGround(to, p, t.spot);
			t.ready = true;
			save.setDirty();
			send(p, MoonNet.TripPayload.of(t, true));
		}

		double pace = pace(p, t.p);
		Trip lead = t.leader == null ? null : save.trips.get(t.leader);
		// Friends flying together keep together: whoever leads sets the pace for all of them.
		ServerPlayer leader = lead == null ? null : server.getPlayerList().getPlayer(t.leader);
		if (leader != null) pace = Math.max(pace, pace(leader, lead.p));
		double step = pace / t.ticks;
		if (lead != null && lead.p > t.p + step) step = Math.min(step * 1.6, lead.p - t.p + step);
		double next = t.p + step;
		if (!far) next = Math.min(next, MoonPath.SWAP);
		if (!t.ready) next = Math.min(next, MoonPath.HOLD);
		t.p = next;

		if (!far && t.p >= MoonPath.SWAP) {
			cross(p, t, to);
			far = p.level() == to;
		}
		Vec3 line = line(far, t);
		if (Math.hypot(p.getX() - line.x, p.getZ() - line.z) > 80) p.teleportTo(line.x, line.y, line.z);
		if (t.waited % SEND_EVERY == 0) {
			save.setDirty();
			send(p, MoonNet.TripPayload.of(t, true));
		}
		if (t.p >= 1) {
			end(save, p, t);
			touchDown(p, t);
		}
	}

	/** The change of world: same place beside the others, same speed, same view. The player's game shows no screen for it. */
	private static void cross(ServerPlayer p, Trip t, ServerLevel to) {
		Vec3 off = p.position().subtract(line(false, t));
		if (off.length() > 40) off = Vec3.ZERO;
		p.teleport(new TeleportTransition(to, line(true, t).add(off), p.getDeltaMovement(), p.getYRot(), p.getXRot(), TeleportTransition.DO_NOTHING));
		hold(p, true);
		send(p, MoonNet.TripPayload.of(t, true));
	}

	private static boolean loaded(ServerLevel level, BlockPos spot) {
		ChunkPos c = ChunkPos.containing(spot);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) if (level.getChunkSource().getChunkNow(c.x() + x, c.z() + z) == null) return false;
		}
		return true;
	}

	/** His own spot, or the next free one: solid under him, air round him, nobody there and nobody on the way there. */
	private static BlockPos landing(ServerLevel moon, MoonSave save, ServerPlayer p, Trip t) {
		int chunks = (int) MoonSettings.GROUND.get(), n = MoonPath.spots(chunks), own = save.spotOf(p.getUUID());
		Set<BlockPos> going = new HashSet<>();
		for (Trip o : save.trips.values()) if (o != t && o.out) going.add(o.spot.atY(0));
		for (int i = 0; i < n; i++) {
			int[] s = MoonPath.spot(own + i, chunks);
			if (com.sparky.lanternring.moon.life.MoonBase.covers(s[0], s[1])) continue;
			int x = (int) MoonSettings.GROUND_X.get() + s[0], z = (int) MoonSettings.GROUND_Z.get() + s[1];
			if (moon.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || going.contains(new BlockPos(x, 0, z))) continue;
			BlockPos feet = top(moon, x, z);
			if (feet == null) continue;
			boolean crowded = false;
			for (ServerPlayer o : moon.players()) if (o != p && !save.trips.containsKey(o.getUUID()) && Math.hypot(o.getX() - x, o.getZ() - z) < 3) crowded = true;
			if (!crowded) return feet;
		}
		// Every spot is built over: the top of whatever stands on his own.
		return ground(moon, t.spot.getX(), t.spot.getZ());
	}

	/**
	 * Feet height on the highest thing in a column that stops him. Not the game's "motion blocking" height: that only knows
	 * blocks on its own tag, so a tower of anybody's modded blocks would not count.
	 */
	public static BlockPos ground(Level level, int x, int z) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
		while (at.getY() > level.getMinY()) {
			BlockState s = level.getBlockState(at);
			if (!s.getFluidState().isEmpty() || !s.getCollisionShape(level, at).isEmpty()) break;
			at.move(Direction.DOWN);
		}
		return at.above().immutable();
	}

	/** The same, or null if he should not stand there. */
	private static BlockPos top(ServerLevel level, int x, int z) {
		BlockPos feet = ground(level, x, z);
		BlockState under = level.getBlockState(feet.below());
		if (!under.getFluidState().isEmpty() || !under.isFaceSturdy(level, feet.below(), Direction.UP)) return null;
		if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) return null;
		if (under.is(Blocks.MAGMA_BLOCK) || under.is(BlockTags.LEAVES)) return null;
		return feet;
	}

	/** Dry ground nearest to where he left; over open water he stops in the air above it if he can fly, else at spawn. */
	private static BlockPos homeGround(ServerLevel world, ServerPlayer p, BlockPos left) {
		for (int r = 0; r <= 30; r += 2) {
			int round = Math.max(1, r * 2);
			for (int a = 0; a < round; a++) {
				double ang = a * 2 * Math.PI / round;
				BlockPos feet = top(world, left.getX() + (int) Math.round(Math.cos(ang) * r), left.getZ() + (int) Math.round(Math.sin(ang) * r));
				if (feet != null) return feet;
			}
		}
		if (canFly(p)) return ground(world, left.getX(), left.getZ()).above(8);
		BlockPos spawn = world.getRespawnData().pos();
		world.getChunk(spawn);
		return ground(world, spawn.getX(), spawn.getZ());
	}

	private static boolean canFly(ServerPlayer p) {
		var ring = RingFlight.findRing(p);
		return p.isCreative() || !ring.isEmpty() && PowerRingItem.getCharge(ring) > 0 && PowerRingItem.isFlightOn(ring);
	}

	/** Keeps the body in the air for the trip, whatever gave him flight, and hands flight back as it was. */
	private static void hold(ServerPlayer p, boolean on) {
		Abilities a = p.getAbilities();
		boolean may = on || canFly(p);
		if (a.mayfly == may && a.flying == on) return;
		a.mayfly = may;
		a.flying = on;
		p.onUpdateAbilities();
	}

	/** Ends a trip under way where the body is now (the two-player test run moves both on to other scenes). */
	public static void cancel(ServerPlayer p) {
		Trip t = trip(p);
		if (t != null) end(MoonSave.get(p.level().getServer()), p, t);
	}

	private static void end(MoonSave save, ServerPlayer p, Trip t) {
		save.trips.remove(p.getUUID());
		PACE.remove(p.getUUID());
		save.setDirty();
		if (!p.isSpectator()) {
			hold(p, false);
			// Home over open water: he is left hovering, not falling in.
			if (t.p >= 1 && !t.out && canFly(p) && p.level().getBlockState(t.spot.below()).isAir()) {
				p.getAbilities().flying = true;
				p.onUpdateAbilities();
			}
		}
		send(p, MoonNet.TripPayload.of(t, false));
	}

	private static void touchDown(ServerPlayer p, Trip t) {
		ServerLevel level = p.level();
		Vec3 feet = Vec3.atBottomCenterOf(t.spot);
		// His own game has put him there already; this only catches a lost packet or a block placed at the last moment.
		if (p.position().distanceTo(feet) > 1.5 || !level.noCollision(p, p.getBoundingBox().deflate(0.01))) {
			BlockPos free = t.spot;
			while (free.getY() < level.getMaxY() && !level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(free)))) free = free.above();
			feet = Vec3.atBottomCenterOf(free);
			p.teleportTo(feet.x, feet.y, feet.z);
		}
		p.resetFallDistance();
		BlockState under = level.getBlockState(t.spot.below());
		if (!under.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), feet.x, feet.y + 0.1, feet.z, 40, 0.7, 0.05, 0.7, 0.08);
			level.playSound(null, t.spot, SoundEvents.SAND_FALL, SoundSource.PLAYERS, 0.9f, 0.6f);
		}
		if (MoonSettings.HARD.on()) MoonImpact.hit(p, level, feet, t.out);
		if (t.out) {
			MoonMarker.track(level, t.spot);
			com.sparky.lanternring.moon.life.MoonBase.landed(p, t.spot);
			WhatsNew.done(p, "moon.landed");
		}
		LanternRing.LOGGER.info("{} landed {} at {}", p.getPlainTextName(), t.out ? "on the moon" : "home", t.spot);
	}

	static Component where() {
		return Component.literal("Landing ground: " + (int) MoonSettings.GROUND_X.get() + " " + (int) MoonSettings.GROUND_Z.get() + " on the moon, "
				+ (int) MoonSettings.GROUND.get() + " chunks wide. Fly up past the build height to go; do the same there to come home. /moon settings changes it.");
	}
}
