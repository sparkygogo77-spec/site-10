package com.sparky.lanternring.siege;

import com.sparky.lanternring.block.CarvedBlock;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.BlockKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: one siege of one city, all of it on the server.
 *
 * <p>Dusk: the sky turns red over the city and a horn sounds far out ({@link Phase#OMEN}); the bell rings, the gates' bars come
 * down, the townsfolk who can fight take up arms (bows and, from a middling town up, guns on the walls) and the rest bar
 * their doors. Night: the horde rises out of the ground beyond the walls in waves ({@link Phase#WAVE}), more of them for more
 * players. Walkers claw holes in the wall and its doors, carry ladders up it, push a ram to a gate; Dread Runners crouch and burst
 * through the wall; the last wave has the brute, who shows each move before it lands. Between waves a short lull. Townsfolk who
 * would die fall wounded; a player crouching beside one gets him up.
 *
 * <p>Held: a horn from the walls, every player who fought gets the city's thanks (emeralds, a golden apple, experience), its
 * stalls are filled and cheap, and it remembers them. Lost (most of its people down, or the brute at the well): it burns, its
 * stalls stand bare, and its people rebuild it over the next nights. Every number is {@link SiegeSettings}.
 */
public final class Siege {
	public enum Phase { OMEN, WAVE, LULL, WON, LOST, ENDED }

	/** What a horde member is there to do. */
	public static final int GATE = 0, LADDER = 1, BREAKER = 2, RAM = 3, HUNT = 4, RUNNER = 5, BRUTE = 6;

	public static final List<Siege> ACTIVE = new ArrayList<>();

	public final ServerLevel level;
	public final SiegeSite site;
	public final SiegeSettings s;
	public final RandomSource rng;
	Phase phase = Phase.OMEN;
	int ticks, wave, toSpawn, spawned;
	final List<Mob> horde = new ArrayList<>();
	@Nullable SiegeBrute brute;
	boolean bruteSent;
	/** Who stood at the city while it was besieged, and who fought for it (hurt the horde, got someone up, built a barricade). */
	final Set<UUID> present = new LinkedHashSet<>(), fought = new LinkedHashSet<>();
	final Set<UUID> shownTo = new HashSet<>();
	final ServerBossEvent bar, bruteBar;
	/** Where this wave comes from: the gate it goes for and a stretch of wall. */
	SiegeSite.@Nullable Gate front;
	Direction side = Direction.NORTH;
	/** Blows taken by blocks a cut cannot take (doors, bars, glass). */
	final Map<BlockPos, Integer> blows = new HashMap<>();
	/** The bars dropped in each gate, top to bottom, and how far down they have come. */
	final List<BlockPos> bars = new ArrayList<>();
	int barsDown = -1, barsUp = -1;
	/** Folk lying wounded: entity id to ticks they have left, and revive progress. */
	final Map<Integer, int[]> downed = new HashMap<>();
	int startFolk, heartHeld, players = 1;
	float shake;
	private final List<BlockPos> fires = new ArrayList<>();

	private Siege(ServerLevel level, SiegeSite site, SiegeSettings s) {
		this.level = level;
		this.site = site;
		this.s = s;
		rng = RandomSource.create(site.key() ^ level.getGameTime());
		bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("The siege of " + site.name()), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
		bar.setCreateWorldFog(true);
		bruteBar = new ServerBossEvent(UUID.randomUUID(), Component.literal("The Brute"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
		bruteBar.setVisible(false);
	}

	// ---- starting and finding -----------------------------------------------------------------------------------------

	/** Starts a siege at a site (the red sky first), or says why not. {@code force}: a command's, which ignores the dusk rules. */
	public static @Nullable Siege start(ServerLevel level, SiegeSite site, boolean force) {
		return start(level, site, force, SiegeSettings.NOW.copy());
	}

	/** The same with its own numbers (a test's, which runs beside others). */
	public static @Nullable Siege start(ServerLevel level, SiegeSite site, boolean force, SiegeSettings s) {
		// (s is already a copy)
		if (!s.enabled || at(level, site.key()) != null) return null;
		Siege g = new Siege(level, site, s);
		g.startFolk = site.folk().get().size();
		ACTIVE.add(g);
		SiegeData.get(level).sieged(site.key(), level.getOverworldClockTime() / 24000);
		g.side = g.pickSide();
		Vec3 far = Vec3.atCenterOf(site.center()).add(Vec3.atLowerCornerOf(g.side.getUnitVec3i()).scale(site.half() + s.spawn_out + 20));
		level.playSound(null, far.x, far.y + 10, far.z, SiegeSounds.HORN, SoundSource.HOSTILE, 12f, 0.85f);
		g.call(force ? "The sky's gone red... a horde! To the walls!" : "Red sky at dusk. They're coming tonight.");
		return g;
	}

	public static @Nullable Siege at(ServerLevel level, long key) {
		for (Siege g : ACTIVE) if (g.level == level && g.site.key() == key && g.phase != Phase.ENDED) return g;
		return null;
	}

	/** The siege whose reach takes in this place, or null. */
	public static @Nullable Siege near(ServerLevel level, Vec3 p) {
		for (Siege g : ACTIVE) if (g.level == level && g.phase != Phase.ENDED && g.site.outside(p.x, p.z) <= g.s.reach) return g;
		return null;
	}

	public Phase phase() {
		return phase;
	}

	public int wave() {
		return wave;
	}

	public List<Mob> horde() {
		return horde;
	}

	public @Nullable SiegeBrute brute() {
		return brute;
	}

	public ServerBossEvent bar() {
		return bar;
	}

	public Set<UUID> fought() {
		return fought;
	}

	public Set<UUID> present() {
		return present;
	}

	public boolean over() {
		return phase == Phase.WON || phase == Phase.LOST || phase == Phase.ENDED;
	}

	/** Players at the city now. */
	public List<ServerPlayer> players() {
		List<ServerPlayer> l = new ArrayList<>();
		for (ServerPlayer p : level.players()) if (!p.isSpectator() && site.outside(p.getX(), p.getZ()) <= s.reach) l.add(p);
		return l;
	}

	public void fought(ServerPlayer p) {
		fought.add(p.getUUID());
	}

	// ---- one tick ---------------------------------------------------------------------------------------------------------

	public static void tickAll(net.minecraft.server.MinecraftServer server) {
		for (Siege g : new ArrayList<>(ACTIVE)) {
			if (!g.level.getServer().isSameThread()) continue;
			g.tick();
			if (g.phase == Phase.ENDED) {
				g.close();
				ACTIVE.remove(g);
			}
		}
	}

	void tick() {
		ticks++;
		horde.removeIf(m -> m.isRemoved() || !m.isAlive());
		if (brute != null && (brute.isRemoved() || !brute.isAlive())) {
			if (brute.isDeadOrDying()) call("The brute is down!");
			brute = null;
			bruteBar.setVisible(false);
		}
		List<ServerPlayer> here = players();
		for (ServerPlayer p : here) present.add(p.getUUID());
		if (!here.isEmpty()) players = here.size();
		gates();
		downedTick();
		switch (phase) {
			case OMEN -> {
				if (ticks == s.ticks(s.omen_s * 0.5)) closeGates();
				if (ticks >= s.ticks(s.omen_s)) nextWave();
			}
			case WAVE -> waveTick();
			case LULL -> {
				if (ticks == 1) call("They're falling back... ready yourselves.");
				if (ticks >= s.ticks(s.lull_s)) nextWave();
			}
			case WON -> {
				if (ticks == 1) won();
				if (ticks > 200) phase = Phase.ENDED;
			}
			case LOST -> {
				if (ticks == 1) lost();
				burnTick();
				if (ticks > 900) phase = Phase.ENDED;
			}
			case ENDED -> {
			}
		}
		if (shake > 0) shake = Math.max(0, shake - 0.08f);
		if (ticks % 10 == 0 || shake > 0.3f) sync(here);
		// Nobody left to hold it or take it: it goes quiet (no loss, no thanks).
		if (!over() && phase != Phase.OMEN && here.isEmpty() && ticks % 20 == 0 && level.players().stream().noneMatch(p -> site.outside(p.getX(), p.getZ()) <= s.reach + 160)) {
			call("");
			for (Mob m : new ArrayList<>(horde)) m.discard();
			liftGates(true);
			phase = Phase.ENDED;
		}
	}

	private Direction pickSide() {
		if (!site.gates().isEmpty()) {
			front = site.gates().get(rng.nextInt(site.gates().size()));
			return front.out();
		}
		return Direction.Plane.HORIZONTAL.getRandomDirection(rng);
	}

	private void nextWave() {
		wave++;
		phase = Phase.WAVE;
		ticks = 0;
		players = Math.max(1, players().size());
		toSpawn = s.waveSize(wave, players);
		spawned = 0;
		bruteSent = false;
		if (wave > 1) side = pickSide();
		if (barsDown < 0 && s.close_gates) closeGates();
		Vec3 far = spawnCentre();
		level.playSound(null, far.x, far.y + 8, far.z, SiegeSounds.HORN, SoundSource.HOSTILE, 12f, wave == s.waves ? 0.7f : 0.85f + wave * 0.03f);
		ring();
		call(wave == s.waves ? "The last of them, and something huge with them! " + side.getName() + " side!" : "Wave " + wave + " — from the " + side.getName() + "!");
	}

	private void waveTick() {
		int alive = horde.size();
		if (toSpawn > 0 && alive < s.alive_max && ticks % 3 == 0 && ticks > 10) {
			spawnOne();
			toSpawn--;
		}
		if (wave == s.waves && !bruteSent && spawned >= Math.max(1, s.waveSize(wave, players) / 2)) {
			bruteSent = true;
			spawnBrute();
		}
		if (wave >= s.ram_from_wave && ticks == 40 && front != null) for (int i = 0; i < s.rams; i++) spawnRam();
		if (ticks % 80 == 20) {
			Vec3 far = spawnCentre();
			level.playSound(null, far.x, far.y + 4, far.z, SiegeSounds.DRUMS, SoundSource.HOSTILE, 6f, 0.95f + rng.nextFloat() * 0.1f);
		}
		long down = site.folk().get().stream().filter(f -> downed.containsKey(f.getId())).count();
		int standing = site.folk().get().size() - (int) down;
		bar.setName(Component.literal("The siege of " + site.name() + " · Wave " + wave + " of " + s.waves));
		int total = Math.max(1, s.waveSize(wave, players));
		bar.setProgress(Mth.clamp((toSpawn + horde.size()) / (float) total, 0, 1));
		if (brute != null) {
			bruteBar.setVisible(true);
			bruteBar.setProgress(Mth.clamp(brute.getHealth() / brute.getMaxHealth(), 0, 1));
		}
		// Lost: most of its people down or dead, or the brute standing at the well.
		if (startFolk >= 4 && standing < startFolk * (1 - s.fall_share)) {
			phase = Phase.LOST;
			ticks = 0;
			return;
		}
		if (brute != null && brute.distanceToSqr(Vec3.atCenterOf(site.heart())) < 5 * 5) {
			if (++heartHeld == 1) call("The brute's at the well! Drive it off!");
			if (heartHeld >= s.ticks(s.heart_hold_s)) {
				phase = Phase.LOST;
				ticks = 0;
				return;
			}
		} else heartHeld = Math.max(0, heartHeld - 2);
		if (toSpawn == 0 && horde.isEmpty() && ticks > 20 && (wave < s.waves || bruteSent)) {
			ticks = 0;
			phase = wave >= s.waves ? Phase.WON : Phase.LULL;
		}
	}

	// ---- the horde ----------------------------------------------------------------------------------------------------

	Vec3 spawnCentre() {
		BlockPos c = site.center();
		Direction d = side;
		BlockPos at = front != null && front.out() == d ? front.ground().relative(d, s.spawn_out) : c.relative(d, site.half() + s.spawn_out);
		return Vec3.atBottomCenterOf(ground(at));
	}

	/** The first place to stand at this column, from above. Loaded chunks only: else the nearest loaded spot toward the city. */
	BlockPos ground(BlockPos at) {
		BlockPos p = at;
		for (int i = 0; i < 12 && !level.hasChunkAt(p); i++) p = BlockPos.containing(Vec3.atCenterOf(p).lerp(Vec3.atCenterOf(site.center()), 0.15));
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
	}

	private BlockPos spawnSpot(int spread) {
		Vec3 c = spawnCentre();
		Direction along = side.getClockWise();
		double off = (rng.nextDouble() * 2 - 1) * spread, out = rng.nextDouble() * 8;
		return ground(BlockPos.containing(c.add(Vec3.atLowerCornerOf(along.getUnitVec3i()).scale(off)).add(Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(out))));
	}

	private void spawnOne() {
		spawned++;
		double r = rng.nextDouble();
		BlockPos at = spawnSpot(Math.max(6, site.half() / 2));
		if (r < s.runner_share) {
			SiegeRunner m = SiegeNights.RUNNER.create(level, EntitySpawnReason.EVENT);
			if (m == null) return;
			place(m, at, RUNNER);
			return;
		}
		int role = r < s.runner_share + s.ladder_share ? LADDER : r < s.runner_share + s.ladder_share + s.breaker_share ? BREAKER : GATE;
		if (front == null && role == GATE) role = BREAKER;
		SiegeWalker w = SiegeNights.WALKER.create(level, EntitySpawnReason.EVENT);
		if (w == null) return;
		place(w, at, role);
	}

	private void place(Mob m, BlockPos at, int role) {
		m.snapTo(Vec3.atBottomCenterOf(at), side.getOpposite().toYRot(), 0);
		((SiegeMob) m).join(this, role);
		level.addFreshEntity(m);
		horde.add(m);
	}

	private void spawnBrute() {
		SiegeBrute b = SiegeNights.BRUTE.create(level, EntitySpawnReason.EVENT);
		if (b == null) return;
		place(b, spawnSpot(4), BRUTE);
		brute = b;
		bruteBar.setVisible(true);
		level.playSound(null, b.getX(), b.getY(), b.getZ(), SiegeSounds.ROAR, SoundSource.HOSTILE, 10f, 0.8f);
	}

	private void spawnRam() {
		if (front == null || front.out() != side) return;
		SiegeRam ram = SiegeNights.RAM.create(level, EntitySpawnReason.EVENT);
		if (ram == null) return;
		BlockPos at = ground(front.ground().relative(side, s.spawn_out - 6));
		ram.snapTo(Vec3.atBottomCenterOf(at), side.getOpposite().toYRot(), 0);
		ram.join(this, RAM);
		level.addFreshEntity(ram);
		horde.add(ram);
		for (int i = 0; i < 4; i++) {
			SiegeWalker w = SiegeNights.WALKER.create(level, EntitySpawnReason.EVENT);
			if (w == null) continue;
			place(w, at.relative(side.getClockWise(), i % 2 == 0 ? 2 : -2).relative(side, i / 2 * 2 - 1), RAM);
			w.ram = ram;
			w.slot = i;
			toSpawn = Math.max(0, toSpawn - 1);
		}
	}

	/** Whom a horde member at this place goes for: the nearest player there or standing townsman; null for none near. */
	public @Nullable LivingEntity prey(Mob from, double range) {
		LivingEntity best = null;
		double d = range * range;
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.getAbilities().instabuild || !p.isAlive()) continue;
			double q = p.distanceToSqr(from);
			if (q < d) {
				d = q;
				best = p;
			}
		}
		for (LivingEntity f : site.folk().get()) {
			if (!f.isAlive() || downed.containsKey(f.getId())) continue;
			// Townsfolk count for a little less than players: the horde goes for the ones who fight it.
			double q = f.distanceToSqr(from) * 1.4;
			if (q < d) {
				d = q;
				best = f;
			}
		}
		return best;
	}

	// ---- blows on the city ----------------------------------------------------------------------------------------------

	/**
	 * One blow on a block from {@code by}, from the side {@code from}. Stone, timber and earth lose a cut of the size the blow can
	 * take (real holes, BLOCKHOLES' grid); doors, bars, glass and blocks a cut cannot take crack a stage a blow and go at
	 * {@code door_blows}. Returns true when the block is gone.
	 */
	public boolean blow(BlockPos pos, double bite, Entity by, Vec3 from) {
		return blow(pos, bite, by, from, true);
	}

	/** The same; {@code loud} false keeps a many-block blow from playing a sound for every block. */
	public boolean blow(BlockPos pos, double bite, Entity by, Vec3 from, boolean loud) {
		BlockState st = level.getBlockState(pos);
		if (st.isAir() || !st.getFluidState().isEmpty()) return true;
		float hard = st.getDestroySpeed(level, pos);
		if (hard < 0) return false;
		BlockState real = CarvedBlock.real(level, pos, st);
		BlockKind kind = BlockKind.of(real);
		Vec3 c = Vec3.atCenterOf(pos);
		Vec3 dir = c.subtract(from).normalize();
		// The face it is hit on, and a little way in.
		Vec3 in = c.subtract(dir.scale(0.45 - rng.nextDouble() * 0.1)).add((rng.nextDouble() - 0.5) * 0.5, (rng.nextDouble() - 0.5) * 0.6, (rng.nextDouble() - 0.5) * 0.5);
		if (loud) sound(pos, st, kind);
		if (BlockChips.carvable(level, pos, st, real)) {
			// Harder stone gives way slower: a smaller bite.
			double b = bite * Mth.clamp(2.2 / (1 + hard), 0.35, 1.4);
			BlockChips.cut(level, null, in, in.add(dir.scale(0.4 + b)), b, b > 0.4 ? 4 : 2);
			return level.getBlockState(pos).isAir();
		}
		int need = st.getBlock() instanceof IronBarsBlock || kind == BlockKind.METAL ? s.door_blows * 2 : s.door_blows;
		int n = blows.merge(pos.immutable(), (int) Math.max(1, Math.round(bite / 0.24)), Integer::sum);
		level.destroyBlockProgress(by.getId(), pos, Math.min(9, n * 10 / need));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), in.x, in.y, in.z, 8, 0.15, 0.15, 0.15, 0.1);
		if (n < need) return false;
		blows.remove(pos);
		level.destroyBlockProgress(by.getId(), pos, -1);
		boolean door = st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
		level.destroyBlock(pos, false, by);
		if (door) {
			// The other half goes with it.
			BlockPos other = level.getBlockState(pos.above()).getBlock() instanceof net.minecraft.world.level.block.DoorBlock ? pos.above() : pos.below();
			if (level.getBlockState(other).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) level.destroyBlock(other, false, by);
			level.levelEvent(1021, pos, 0);
		}
		bars.remove(pos);
		return true;
	}

	private void sound(BlockPos pos, BlockState st, BlockKind kind) {
		var ev = switch (kind) {
			case WOOD -> SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR;
			case METAL -> SoundEvents.ZOMBIE_ATTACK_IRON_DOOR;
			default -> st.getSoundType().getHitSound();
		};
		level.playSound(null, pos, ev, SoundSource.HOSTILE, kind == BlockKind.WOOD || kind == BlockKind.METAL ? 0.7f : 1.4f, 0.8f + rng.nextFloat() * 0.3f);
	}

	// ---- the gates' bars --------------------------------------------------------------------------------------------------

	private void closeGates() {
		if (barsDown >= 0 || !s.close_gates) return;
		bars.clear();
		for (SiegeSite.Gate g : site.gates()) {
			List<BlockPos> open = g.opening();
			// Top row first: the bars come down from the room over the gate.
			for (int y = g.height() - 1; y >= 0; y--) for (BlockPos p : open) if (p.getY() == g.ground().getY() + y && level.getBlockState(p).isAir()) bars.add(p.immutable());
		}
		barsDown = 0;
		if (!site.gates().isEmpty()) call("Drop the bars! Shut the gates!");
	}

	private void gates() {
		if (barsDown >= 0 && barsDown < bars.size() && ticks % 2 == 0) {
			// A row at a time, all gates at once.
			int row = bars.get(barsDown).getY();
			while (barsDown < bars.size() && bars.get(barsDown).getY() == row) {
				BlockPos p = bars.get(barsDown++);
				if (!level.getBlockState(p).isAir()) continue;
				level.setBlock(p, Blocks.IRON_BARS.defaultBlockState(), 3);
				if (barsDown % 5 == 0) level.playSound(null, p, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.2f, 0.6f);
			}
			if (barsDown >= bars.size()) for (SiegeSite.Gate g : site.gates()) level.playSound(null, g.ground(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.8f, 0.5f);
		}
		if (barsUp >= 0 && ticks % 3 == 0) {
			for (int i = 0; i < 5 && barsUp >= 0; i++, barsUp--) {
				if (barsUp >= bars.size()) continue;
				BlockPos p = bars.get(barsUp);
				if (level.getBlockState(p).is(Blocks.IRON_BARS)) level.removeBlock(p, false);
				if (i == 0) level.playSound(null, p, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
			}
			if (barsUp < 0) bars.clear();
		}
	}

	/** The bars go back up (bottom row first); {@code now}: all at once. */
	private void liftGates(boolean now) {
		if (now) {
			for (BlockPos p : bars) if (level.getBlockState(p).is(Blocks.IRON_BARS)) level.removeBlock(p, false);
			bars.clear();
			return;
		}
		barsDown = bars.size();
		barsUp = bars.size() - 1;
	}

	// ---- the wounded ------------------------------------------------------------------------------------------------------

	public boolean isFolk(LivingEntity e) {
		if (e instanceof com.sparky.lanternring.cities.Townsman t) return t.cityKey() == site.key();
		return site.town() == null && site.folk().get().contains(e);
	}

	public boolean isDowned(LivingEntity e) {
		return downed.containsKey(e.getId());
	}

	/** Instead of dying: down, bleeding, for downed_s. */
	boolean fall(LivingEntity e) {
		if (over() || bleeding || downed.containsKey(e.getId())) return false;
		e.setHealth(1);
		downed.put(e.getId(), new int[] {s.ticks(s.downed_s), 0});
		e.setPose(Pose.SLEEPING);
		if (e instanceof Mob m) m.getNavigation().stop();
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1f, 0.6f);
		if (e instanceof com.sparky.lanternring.cities.Townsman t) call("Man down! Someone get " + (t.role().equals("folk") ? "him" : "the " + (t.trade().isEmpty() ? t.role() : t.trade()) + " man") + " up!");
		else call("Man down!");
		return true;
	}

	private void downedTick() {
		if (downed.isEmpty()) return;
		List<LivingEntity> gone = new ArrayList<>();
		for (var it = downed.entrySet().iterator(); it.hasNext(); ) {
			var en = it.next();
			Entity x = level.getEntity(en.getKey());
			if (!(x instanceof LivingEntity e) || !e.isAlive()) {
				it.remove();
				continue;
			}
			int[] v = en.getValue();
			e.setPose(Pose.SLEEPING);
			e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
			if (e instanceof Mob m) m.getNavigation().stop();
			if (ticks % 12 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), e.getX(), e.getY() + 0.25, e.getZ(), 3, 0.2, 0.05, 0.2, 0.02);
			// A player crouching beside him gets him up.
			ServerPlayer helper = null;
			for (ServerPlayer p : level.players()) if (p.isShiftKeyDown() && p.isAlive() && !p.isSpectator() && p.distanceTo(e) <= s.revive_range) helper = p;
			if (helper != null) {
				v[1]++;
				int need = s.ticks(s.revive_s);
				int bars10 = v[1] * 10 / need;
				helper.sendOverlayMessage(Component.literal("Getting him up  " + "▮".repeat(bars10) + "▯".repeat(10 - bars10)));
				if (v[1] >= need) {
					up(e);
					fought(helper);
					com.sparky.lanternring.WhatsNew.done(helper, "siege.revived");
					helper.sendOverlayMessage(Component.literal("He's up."));
					it.remove();
				}
				continue;
			}
			v[1] = Math.max(0, v[1] - 2);
			if (!over() && --v[0] <= 0) {
				it.remove();
				e.setPose(Pose.STANDING);
				gone.add(e);
			}
		}
		// Bled out: they die for good (killing them inside the loop downed them again, into the map being walked).
		bleeding = true;
		try {
			for (LivingEntity e : gone) e.kill(level);
		} finally {
			bleeding = false;
		}
	}

	/** Set while the bled-out die, so {@link #fall} lets them. */
	private boolean bleeding;

	private void up(LivingEntity e) {
		e.setPose(Pose.STANDING);
		e.setHealth(Math.max(2, e.getMaxHealth() * 0.4f));
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1f, 1f);
		level.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + 1.6, e.getZ(), 3, 0.3, 0.2, 0.3, 0);
		if (e instanceof com.sparky.lanternring.cities.Townsman t) com.sparky.lanternring.cities.SiegeHook.think(t, "Thank you. I'm all right. Back to it.");
	}

	// ---- the end ----------------------------------------------------------------------------------------------------------

	/** Ends it now, won or lost (a command's, or a test's). */
	public void end(boolean won) {
		if (over()) return;
		phase = won ? Phase.WON : Phase.LOST;
		ticks = 0;
	}

	private void won() {
		call("The city holds! They're beaten!");
		for (Mob m : new ArrayList<>(horde)) crumble(m);
		ring();
		level.playSound(null, site.heart(), SiegeSounds.WON, SoundSource.AMBIENT, 10f, 1f);
		liftGates(false);
		for (var en : new ArrayList<>(downed.keySet())) if (level.getEntity(en) instanceof LivingEntity e) up(e);
		downed.clear();
		if (site.town() instanceof com.sparky.lanternring.cities.CityLife.Town t) {
			com.sparky.lanternring.cities.SiegeHook.restock(t);
			com.sparky.lanternring.cities.SiegeHook.helpers(t).addAll(fought);
		}
		int emeralds = s.reward_emeralds * Math.max(1, wave);
		for (UUID id : fought) {
			if (!(level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p)) continue;
			give(p, new ItemStack(Items.EMERALD, emeralds));
			com.sparky.lanternring.WhatsNew.done(p, "siege.held");
			give(p, new ItemStack(Items.GOLDEN_APPLE, 1));
			p.giveExperiencePoints(s.reward_xp);
			p.sendSystemMessage(Component.literal(site.name() + " stands. Its people won't forget you: " + emeralds + " emeralds, and its stalls are full."));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.9f);
		}
		bar.setName(Component.literal(site.name() + " holds"));
		bar.setColor(BossEvent.BossBarColor.GREEN);
		bar.setProgress(1);
		bruteBar.setVisible(false);
	}

	private static void give(ServerPlayer p, ItemStack st) {
		if (!p.getInventory().add(st)) p.drop(st, false, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	private void lost() {
		call("The city's falling! It's burning!");
		level.playSound(null, site.heart(), SiegeSounds.LOST, SoundSource.AMBIENT, 10f, 1f);
		for (var en : new ArrayList<>(downed.keySet())) if (level.getEntity(en) instanceof LivingEntity e) {
			e.setPose(Pose.STANDING);
			e.kill(level);
		}
		downed.clear();
		fires.clear();
		if (site.town() instanceof com.sparky.lanternring.cities.CityLife.Town t) {
			fires.addAll(com.sparky.lanternring.cities.SiegeHook.tinder(t, s.burn_fires, rng));
			com.sparky.lanternring.cities.SiegeHook.strip(t);
		} else {
			// A fort with no plan: whatever burns round its heart.
			for (int i = 0; i < s.burn_fires * 6 && fires.size() < s.burn_fires; i++) {
				BlockPos p = site.heart().offset(rng.nextInt(site.half() * 2 + 1) - site.half(), rng.nextInt(6) - 1, rng.nextInt(site.half() * 2 + 1) - site.half());
				if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).ignitedByLava()) fires.add(p);
			}
		}
		SiegeData.get(level).fell(site.key(), level.getOverworldClockTime() / 24000, s.rebuild_days);
		bar.setName(Component.literal(site.name() + " has fallen"));
		bar.setColor(BossEvent.BossBarColor.RED);
		bar.setProgress(0);
		for (Mob m : horde) if (m instanceof SiegeWalker w) w.rampage = true;
	}

	/** Fires go up a few at a time, roof by roof. */
	private void burnTick() {
		if (fires.isEmpty() || ticks % 4 != 0) return;
		for (int i = 0; i < 3 && !fires.isEmpty(); i++) {
			BlockPos p = fires.remove(fires.size() - 1);
			if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.FIRE.defaultBlockState(), 3);
			if (i == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 8, 0.4, 0.6, 0.4, 0.02);
		}
		if (ticks >= 600) for (Mob m : new ArrayList<>(horde)) crumble(m);
	}

	/** A horde member falls to dust when its night is over. */
	private void crumble(Mob m) {
		level.sendParticles(ParticleTypes.LARGE_SMOKE, m.getX(), m.getY() + m.getBbHeight() * 0.5, m.getZ(), 14, m.getBbWidth() * 0.4, m.getBbHeight() * 0.3, m.getBbWidth() * 0.4, 0.02);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SOIL.defaultBlockState()), m.getX(), m.getY() + 0.5, m.getZ(), 20, 0.3, 0.5, 0.3, 0.1);
		m.discard();
		horde.remove(m);
	}

	// ---- telling everyone -------------------------------------------------------------------------------------------------

	/** Said out loud at the city: the town's own call when it is a town, else an overlay line for everyone there. */
	public void call(String what) {
		if (what.isEmpty()) return;
		if (site.town() instanceof com.sparky.lanternring.cities.CityLife.Town t) t.call(what);
		else for (ServerPlayer p : players()) p.sendOverlayMessage(Component.literal(what));
	}

	private void ring() {
		BlockPos h = site.heart();
		level.playSound(null, h, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4f, 0.8f);
		level.playSound(null, h.above(6), SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 3f, 0.8f);
	}

	/** How red the sky is for everyone at the city. */
	public float red() {
		return switch (phase) {
			case OMEN -> {
				float t = Mth.clamp(ticks / (float) s.ticks(s.omen_s * 0.6), 0, 1);
				yield t * t * (3 - 2 * t);
			}
			case WAVE -> brute != null ? 1f : 0.85f;
			case LULL -> 0.7f;
			case WON -> Mth.clamp(1 - ticks / 200f, 0, 1) * 0.7f;
			case LOST -> 1f;
			case ENDED -> 0f;
		};
	}

	/** Twice a second, and on a blow: the sky, the bars and who sees them. */
	private void sync(List<ServerPlayer> here) {
		SiegePayload pay = new SiegePayload(phase.ordinal(), red(), wave, s.waves, site.name(), 0);
		Set<UUID> now = new HashSet<>();
		for (ServerPlayer p : here) {
			now.add(p.getUUID());
			if (p.connection != null && ServerPlayNetworking.canSend(p, SiegePayload.TYPE)) ServerPlayNetworking.send(p, pay);
			bar.addPlayer(p);
			bruteBar.addPlayer(p);
		}
		for (UUID id : shownTo) {
			if (now.contains(id)) continue;
			if (level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p) {
				if (p.connection != null && ServerPlayNetworking.canSend(p, SiegePayload.TYPE)) ServerPlayNetworking.send(p, SiegePayload.NONE);
				bar.removePlayer(p);
				bruteBar.removePlayer(p);
			}
		}
		shownTo.clear();
		shownTo.addAll(now);
	}

	private void close() {
		for (UUID id : shownTo) if (level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p && p.connection != null && ServerPlayNetworking.canSend(p, SiegePayload.TYPE)) ServerPlayNetworking.send(p, SiegePayload.NONE);
		shownTo.clear();
		bar.removeAllPlayers();
		bruteBar.removeAllPlayers();
		for (BlockPos p : blows.keySet()) level.destroyBlockProgress(p.hashCode(), p, -1);
		if (barsUp < 0 && phase == Phase.ENDED && !bars.isEmpty() && level.getBlockState(bars.get(0)).is(Blocks.IRON_BARS)) {
			// A lost city keeps what is left of its bars; a held one has them up already.
		}
	}

	/** A heavy blow near a player: the screen shakes for those near. */
	public void shake(Vec3 at, float how) {
		for (ServerPlayer p : players()) {
			double d = p.position().distanceTo(at);
			if (d >= 18 || p.connection == null || !ServerPlayNetworking.canSend(p, SiegePayload.TYPE)) continue;
			ServerPlayNetworking.send(p, new SiegePayload(phase.ordinal(), red(), wave, s.waves, site.name(), how * (float) (1 - d / 18)));
		}
	}

	/** Everything a test or the status line wants to know, in one line. */
	public String status() {
		return site.name() + ": " + phase + " wave " + wave + "/" + s.waves + ", horde " + horde.size() + " (+" + toSpawn + " to come), brute " + (brute == null ? "none" : Math.round(brute.getHealth()) + " hp")
				+ ", folk " + site.folk().get().size() + "/" + startFolk + " (" + downed.size() + " down), players " + players + ", fought " + fought.size();
	}

	/** The box the siege covers, for finding its horde. */
	public AABB box() {
		int r = site.half() + s.spawn_out + 30;
		BlockPos c = site.center();
		return new AABB(c.getX() - r, c.getY() - 40, c.getZ() - r, c.getX() + r, c.getY() + 60, c.getZ() + r);
	}
}
