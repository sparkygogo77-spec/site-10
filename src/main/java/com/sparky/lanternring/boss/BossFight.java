package com.sparky.lanternring.boss;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingSlot;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.player.Downed;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ⚔ BOSSCOOP: one running boss fight, the same for every boss. All of it lives on the server and is sent to every
 * client near (see {@link BossNet}).
 * <ul>
 * <li>A boss bar named for the phase, coloured by it.
 * <li>Phases: each starts with its set change (the arena's pillars change, the sky, the boss's moves); a phase may open
 * behind a ward that only two players can break (two seals held at once, or two full rings near the boss).
 * <li>Wind-up tells before every special move: its pose, its sound and a light on it, 0.5 to 1.5 s.
 * <li>An arena that closes round the fight; a threat table that picks whom it hunts; life and blows scaled by the players
 * in the arena; a shared reward for everyone who fought.
 * <li>Co-op: its weak point opens only while another player holds its aggro; it grabs one player and a teammate must
 * break him free; a player at zero hearts goes down and a teammate lifts him ({@link Downed}).
 * </ul>
 */
public final class BossFight {
	private static final net.minecraft.resources.Identifier HEALTH = LanternRing.id("boss_players_health");
	private static final net.minecraft.resources.Identifier DAMAGE = LanternRing.id("boss_players_damage");

	public final BossPlan plan;
	public final LivingEntity boss;
	public @Nullable Arena arena;
	private final ServerBossEvent bar;
	public final Map<UUID, Double> threat = new LinkedHashMap<>();
	/** Everyone who stood in the arena while it was closed or hurt the boss: they share the reward. */
	public final Set<UUID> fought = new HashSet<>();
	private final List<Entity> minions = new ArrayList<>();
	private final List<BlockPos> lights = new ArrayList<>();

	public int phase = 1;
	public boolean warded;
	private int sealHeld, ringHeld;
	public @Nullable UUID holder;
	private int players = -1;
	private boolean engaged, over;
	private int empty, clock, gap = 60, movesMade;
	private @Nullable String lastMove;
	/** The tell under way: the move, ticks left, and where it will land (for moves aimed at places). */
	public BossPlan.@Nullable Move tell;
	public int tellLeft;
	public final List<Vec3> marks = new ArrayList<>();
	/** The grab: who is held, for how long, and what his teammates have done to free him. */
	public @Nullable UUID grabbed;
	private int grabTicks, breakUses;
	private float breakDamage;
	public @Nullable UUID freed;
	public long freedAt;
	public int stagger;
	private boolean adjusting;

	BossFight(BossPlan plan, LivingEntity boss) {
		this.plan = plan;
		this.boss = boss;
		bar = new ServerBossEvent(UUID.randomUUID(), title(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
		bar.setDarkenScreen(true);
		AttributeInstance h = boss.getAttribute(Attributes.MAX_HEALTH);
		if (h != null && Math.abs(h.getBaseValue() - plan.health()) > 0.5) {
			float frac = boss.getHealth() / boss.getMaxHealth();
			h.setBaseValue(plan.health());
			boss.setHealth(boss.getMaxHealth() * frac);
		}
	}

	public Component title() {
		return Component.translatable("boss.lanternring." + plan.id()).append(" · ")
				.append(Component.translatable("boss.lanternring." + plan.id() + "." + plan.phases().get(phase - 1).key()));
	}

	public BossPlan.Phase now() {
		return plan.phases().get(phase - 1);
	}

	public boolean engaged() {
		return engaged;
	}

	public boolean over() {
		return over;
	}

	public int players() {
		return Math.max(1, players);
	}

	// ---- each tick ----

	void tick(ServerLevel level) {
		clock++;
		if (over) {
			if (arena != null) {
				arena.tick(level, List.of(), plan.colour());
				if (arena.gone()) arena = null;
			}
			return;
		}
		if (!boss.isAlive()) {
			win(level);
			return;
		}
		if (!engaged) {
			double r = plan.radius() * BossSettings.get("engageRadius");
			for (ServerPlayer p : level.players())
				if (playing(p) && p.distanceToSqr(boss) < r * r && plan.engages(boss, p)) {
					engage(level);
					break;
				}
			return;
		}
		List<ServerPlayer> in = fighters(level);
		arena.tick(level, in, plan.colour());
		for (ServerPlayer p : in) fought.add(p.getUUID());
		scale(in.size());
		bar.setProgress(Mth.clamp(boss.getHealth() / boss.getMaxHealth(), 0, 1));
		bar.setName(title());
		if (clock % 10 == 0) for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(boss) < Mth.square(plan.radius() * 2 + 40)) bar.addPlayer(p);
			else bar.removePlayer(p);
		}
		// lost: no one left standing in the arena
		boolean standing = in.stream().anyMatch(p -> !Downed.is(p));
		empty = standing ? 0 : empty + 1;
		if (empty > BossSettings.ticks("leaveAfterSeconds")) {
			lose(level);
			return;
		}
		threat(level, in);
		ward(level, in);
		grab(level, in);
		if (stagger > 0) {
			stagger--;
			if (boss instanceof Mob m) {
				m.getNavigation().stop();
				m.setTarget(null);
			}
			boss.setDeltaMovement(boss.getDeltaMovement().multiply(0.2, 1, 0.2));
			if (clock % 4 == 0) level.sendParticles(ParticleTypes.CRIT, boss.getX(), boss.getY() + boss.getBbHeight() * 0.8, boss.getZ(), 12, boss.getBbWidth() * 0.4, 0.4, boss.getBbWidth() * 0.4, 0.2);
		} else if (boss instanceof Mob m && holder != null) {
			Player h = level.getPlayerByUUID(holder);
			if (h != null && !Downed.is(h)) m.setTarget(h);
		}
		tells(level, in);
		plan.tick(this, level);
		if (clock % 5 == 0) BossNet.send(this, level);
	}

	private void engage(ServerLevel level) {
		engaged = true;
		BlockPos c = boss.blockPosition();
		arena = new Arena(level, new BlockPos(c.getX(), Arena.ground(level, c.getX(), c.getZ(), c.getY()), c.getZ()), plan.radius(), plan.pillar(1), plan.cap(1));
		arena.close();
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3f, 0.6f);
		for (ServerPlayer p : fighters(level)) p.sendOverlayMessage(Component.translatable("boss.lanternring.closes"));
		plan.phase(this, level, 1, false);
	}

	/** Everyone playing inside the arena (downed ones too). */
	public List<ServerPlayer> fighters(ServerLevel level) {
		List<ServerPlayer> out = new ArrayList<>();
		if (arena == null) return out;
		for (ServerPlayer p : level.players()) if (playing(p) && arena.inside(p.position()) && Math.abs(p.getY() - boss.getY()) < plan.radius() + boss.getBbHeight()) out.add(p);
		return out;
	}

	/** Fighters still on their feet. */
	public List<ServerPlayer> standing(ServerLevel level) {
		return fighters(level).stream().filter(p -> !Downed.is(p)).toList();
	}

	static boolean playing(Player p) {
		return p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild;
	}

	// ---- scaling ----

	private void scale(int n) {
		n = Math.max(1, n);
		if (n == players) return;
		players = n;
		float frac = boss.getHealth() / boss.getMaxHealth();
		AttributeInstance h = boss.getAttribute(Attributes.MAX_HEALTH);
		if (h != null) h.addOrUpdateTransientModifier(new AttributeModifier(HEALTH, BossSettings.get("healthPerPlayer") * (n - 1), AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		AttributeInstance d = boss.getAttribute(Attributes.ATTACK_DAMAGE);
		if (d != null) d.addOrUpdateTransientModifier(new AttributeModifier(DAMAGE, BossSettings.get("damagePerPlayer") * (n - 1), AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		boss.setHealth(boss.getMaxHealth() * frac);
	}

	/** A move's damage, from its setting, scaled by the players present and doubled after nothing. */
	public float damage(String key) {
		return (float) (BossSettings.get(plan.key() + "." + key) * (1 + BossSettings.get("damagePerPlayer") * (players() - 1)));
	}

	// ---- threat ----

	private void threat(ServerLevel level, List<ServerPlayer> in) {
		if (clock % 20 == 0) {
			double decay = 1 - BossSettings.get("threatDecay");
			threat.replaceAll((k, v) -> v * decay);
			for (ServerPlayer p : in) if (!Downed.is(p) && p.distanceToSqr(boss) < Mth.square(8 + boss.getBbWidth() / 2)) add(p, BossSettings.get("threatNear"));
		}
		if (clock % 10 != 0) return;
		UUID best = null;
		double top = -1;
		for (ServerPlayer p : in) {
			if (Downed.is(p) || p.getUUID().equals(grabbed)) continue;
			double t = threat.getOrDefault(p.getUUID(), 0.0);
			if (t > top) {
				top = t;
				best = p.getUUID();
			}
		}
		boolean holderOk = holder != null && in.stream().anyMatch(p -> p.getUUID().equals(holder) && !Downed.is(p));
		double held = holderOk ? threat.getOrDefault(holder, 0.0) : -1;
		if (best != null && !best.equals(holder) && (!holderOk || top > held * BossSettings.get("threatSwitch"))) {
			holder = best;
			Player p = level.getPlayerByUUID(best);
			if (p != null) {
				plan.aggro(this, p);
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.6f, 1.6f);
			}
		} else if (best == null) holder = null;
	}

	public void add(Player p, double t) {
		threat.merge(p.getUUID(), t, Double::sum);
		fought.add(p.getUUID());
	}

	/** The weak point is open while someone else holds its aggro (solo: while it winds up). */
	public boolean weakOpen(ServerLevel level) {
		if (BossSettings.solo() && standing(level).size() <= 1) return tell != null || stagger > 0;
		return holder != null && standing(level).size() >= 2;
	}

	// ---- damage to the boss (called by Bosses) ----

	/** False cancels the blow: the ward is up. */
	boolean allow(ServerLevel level, DamageSource source) {
		if (!engaged && source.getEntity() instanceof ServerPlayer p && playing(p)) engage(level);
		if (!warded) return true;
		if (clock % 6 == 0) {
			level.playSound(null, boss.getX(), boss.getY() + boss.getBbHeight() / 2, boss.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.5f, 0.6f);
			level.sendParticles(new DustParticleOptions(plan.colour(), 2.5f), boss.getX(), boss.getY() + boss.getBbHeight() / 2, boss.getZ(), 40, boss.getBbWidth() * 0.6, boss.getBbHeight() * 0.4, boss.getBbWidth() * 0.6, 0);
			if (source.getEntity() instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("boss.lanternring.ward." + now().lock().name().toLowerCase(java.util.Locale.ROOT)));
		}
		return false;
	}

	/** After a blow lands: threat, the weak point, the holder's softer blows, staggers, a break-free, phase changes. */
	void after(ServerLevel level, DamageSource source, float taken) {
		if (adjusting || taken <= 0 || !engaged) return;
		Entity by = source.getEntity();
		float extra = 0;
		if (by instanceof ServerPlayer p) {
			add(p, taken);
			boolean isHolder = p.getUUID().equals(holder);
			if (weakOpen(level) && !isHolder) {
				double mult = BossSettings.solo() && standing(level).size() <= 1 ? BossSettings.get("soloWeakMultiplier") : BossSettings.get("weakMultiplier");
				extra += (float) (taken * (mult - 1));
				weakFx(level, p);
			} else if (isHolder && plan.weakensHolder() && standing(level).size() >= 2) {
				extra -= (float) (taken * (1 - BossSettings.get("holderMultiplier")));
			}
			if (stagger > 0) extra += taken;
			if (grabbed != null && !p.getUUID().equals(grabbed)) breakDamage += taken + Math.max(0, extra);
		}
		adjusting = true;
		try {
			if (extra != 0 && boss.isAlive()) {
				float h = boss.getHealth() - extra;
				if (h <= 0 && by instanceof ServerPlayer p) {
					boss.setHealth(1);
					boss.hurtServer(level, level.damageSources().playerAttack(p), 1e6f);
				} else boss.setHealth(Math.min(boss.getMaxHealth(), Math.max(1, h)));
			}
		} finally {
			adjusting = false;
		}
		phases(level);
	}

	/** Whether the blow would kill it here: a ward phase still to come holds it at the line instead. */
	boolean mayDie() {
		return phase >= plan.phases().size() && !warded;
	}

	void holdAtLine() {
		boss.setHealth((float) Math.max(1, boss.getMaxHealth() * now().until()));
	}

	private void weakFx(ServerLevel level, ServerPlayer p) {
		Vec3 back = weakPoint();
		level.sendParticles(ParticleTypes.CRIT, back.x, back.y, back.z, 30, 0.6, 0.6, 0.6, 0.4);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, back.x, back.y, back.z, 8, 0.4, 0.4, 0.4, 0.2);
		level.playSound(null, back.x, back.y, back.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 2f, 0.7f);
	}

	/** Where the weak point is: its back, a little over half its height. */
	public Vec3 weakPoint() {
		Vec3 look = Vec3.directionFromRotation(0, boss.getYRot());
		return boss.position().subtract(look.scale(boss.getBbWidth() * 0.45)).add(0, boss.getBbHeight() * 0.6, 0);
	}

	// ---- phases and wards ----

	private void phases(ServerLevel level) {
		while (phase < plan.phases().size() && !warded && boss.getHealth() <= boss.getMaxHealth() * now().until() + 0.01) {
			phase++;
			cancelTell(level);
			BossPlan.Lock lock = now().lock();
			warded = lock != BossPlan.Lock.NONE;
			sealHeld = ringHeld = 0;
			if (arena != null) {
				arena.restyle(level, plan.pillar(phase), plan.cap(phase));
				if (lock == BossPlan.Lock.SEALS) arena.placeSeals(level);
			}
			bar.setColor(phase == 1 ? BossEvent.BossBarColor.PURPLE : phase == 2 ? BossEvent.BossBarColor.BLUE : phase == 3 ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.WHITE);
			for (ServerPlayer p : fighters(level)) {
				p.sendOverlayMessage(Component.translatable("boss.lanternring." + plan.id() + "." + now().key() + ".start"));
				BossFight.hear(p, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1f, 0.8f);
			}
			plan.phase(this, level, phase, false);
			gap = 40;
		}
	}

	private void ward(ServerLevel level, List<ServerPlayer> in) {
		if (!warded) return;
		boolean solo = BossSettings.solo() && standing(level).size() <= 1;
		switch (now().lock()) {
			case SEALS -> {
				if (arena == null) break;
				boolean a = arena.pressed(level, 0, in), b = arena.pressed(level, 1, in);
				boolean ok = solo ? a || b : a && b;
				sealHeld = ok ? sealHeld + 1 : Math.max(0, sealHeld - 2);
				if (clock % 8 == 0) for (int i = 0; i < 2; i++) {
					BlockPos s = arena.seal(i);
					if (s == null) continue;
					boolean on = arena.pressed(level, i, in);
					level.sendParticles(new DustParticleOptions(on ? 0x66FF66 : plan.colour(), 2f), s.getX() + 0.5, s.getY() + 1.5, s.getZ() + 0.5, 12, 0.2, 1.2, 0.2, 0);
				}
				if (sealHeld >= BossSettings.get(solo ? "soloSealHoldTicks" : "sealHoldTicks")) breakWard(level);
			}
			case RINGS -> {
				int need = solo ? 1 : (int) BossSettings.get("ringsNeeded");
				List<ServerPlayer> full = fullRings(level);
				ringHeld = full.size() >= need ? ringHeld + 1 : Math.max(0, ringHeld - 2);
				if (clock % 6 == 0) for (ServerPlayer p : full)
					level.sendParticles(new DustParticleOptions(0x55FF77, 1.6f), p.getX(), p.getY() + 1, p.getZ(), 10, 0.4, 0.8, 0.4, 0);
				if (ringHeld >= BossSettings.get("ringChannelTicks")) {
					double cost = BossSettings.get("ringCost");
					for (ServerPlayer p : full) {
						ItemStack ring = RingSlot.ring(p);
						PowerRingItem.setCharge(ring, (int) (PowerRingItem.getCharge(ring) * (1 - cost)));
					}
					breakWard(level);
				}
			}
			default -> warded = false;
		}
	}

	/** Players near the boss whose ring is full. */
	public List<ServerPlayer> fullRings(ServerLevel level) {
		double r = BossSettings.get("ringChannelRadius") + boss.getBbWidth() / 2;
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : standing(level)) {
			if (p.distanceToSqr(boss.getX(), Mth.clamp(p.getY(), boss.getY(), boss.getY() + boss.getBbHeight()), boss.getZ()) > r * r) continue;
			ItemStack ring = RingSlot.ring(p);
			if (!ring.isEmpty() && PowerRingItem.getCharge(ring) >= PowerRingItem.MAX_CHARGE * BossSettings.get("ringFull")) out.add(p);
		}
		return out;
	}

	public int sealsMask(ServerLevel level) {
		if (arena == null || !warded || now().lock() != BossPlan.Lock.SEALS) return 0;
		List<ServerPlayer> in = fighters(level);
		return (arena.pressed(level, 0, in) ? 1 : 0) | (arena.pressed(level, 1, in) ? 2 : 0) | 4;
	}

	public int ringProgress() {
		return (int) Math.min(100, 100.0 * ringHeld / Math.max(1, BossSettings.get("ringChannelTicks")));
	}

	public int sealProgress() {
		return (int) Math.min(100, 100.0 * sealHeld / Math.max(1, BossSettings.get(BossSettings.solo() ? "soloSealHoldTicks" : "sealHoldTicks")));
	}

	public void breakWard(ServerLevel level) {
		warded = false;
		if (arena != null) arena.clearSeals(level);
		level.playSound(null, boss.getX(), boss.getY() + boss.getBbHeight() / 2, boss.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 4f, 0.5f);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, boss.getX(), boss.getY() + boss.getBbHeight() * 0.7, boss.getZ(), 3, boss.getBbWidth() * 0.3, 1, boss.getBbWidth() * 0.3, 0);
		for (ServerPlayer p : fighters(level)) p.sendOverlayMessage(Component.translatable("boss.lanternring.ward.broken"));
		plan.phase(this, level, phase, true);
		stagger = Math.max(stagger, BossSettings.ticks("staggerSeconds"));
		phases(level);
	}

	// ---- tells and moves ----

	private void tells(ServerLevel level, List<ServerPlayer> in) {
		if (tell != null) {
			tellLeft--;
			tellFx(level);
			if (tellLeft <= 0) {
				BossPlan.Move m = tell;
				endTell(level);
				if (boss.isAlive() && stagger == 0) m.strike().hit(this, level);
				marks.clear();
			}
			return;
		}
		if (stagger > 0 || in.isEmpty() || !boss.isAlive()) return;
		if (--gap > 0) return;
		List<BossPlan.Move> can = new ArrayList<>();
		for (BossPlan.Move m : plan.moves()) {
			if (m.fromPhase() > phase || m.id().equals(lastMove)) continue;
			if (m.grabs() && (grabbed != null || holder == null)) continue;
			can.add(m);
		}
		if (can.isEmpty()) return;
		BossPlan.Move m = can.get(boss.getRandom().nextInt(can.size()));
		start(level, m);
	}

	/** Starts a move's tell (tests and the pictures call it directly). */
	public void start(ServerLevel level, BossPlan.Move m) {
		cancelTell(level);
		tell = m;
		tellLeft = m.windup();
		lastMove = m.id();
		movesMade++;
		double base = BossSettings.get("moveGapTicks") * (phase >= 3 ? 0.75 : phase == 2 ? 0.9 : 1.0);
		// every third move leaves an opening (Cthulhu's rule for every boss)
		gap = (int) (base + (movesMade % 3 == 0 ? 30 : 0));
		plan.pose(this, m, true);
		level.playSound(null, boss.getX(), boss.getEyeY(), boss.getZ(), m.sound(), SoundSource.HOSTILE, 4f, m.pitch());
		light(level, true);
		BossNet.tell(this, level);
	}

	private void tellFx(ServerLevel level) {
		BossPlan.Move m = tell;
		float grow = 1 - (float) tellLeft / m.windup();
		double w = boss.getBbWidth() * 0.5;
		level.sendParticles(new DustParticleOptions(m.rgb(), 1.5f + grow * 2.5f), boss.getX(), boss.getEyeY(), boss.getZ(), (int) (6 + 18 * grow), w, boss.getBbHeight() * 0.15, w, 0);
		if (tellLeft % 4 == 0) level.sendParticles(ParticleTypes.END_ROD, boss.getX(), boss.getEyeY(), boss.getZ(), 4, w * 0.5, 0.3, w * 0.5, 0.02);
		for (Vec3 at : marks) {
			level.sendParticles(new DustParticleOptions(m.rgb(), 2.5f), at.x, at.y + 0.2, at.z, 14, 1.6 + 2 * grow, 0.05, 1.6 + 2 * grow, 0);
		}
	}

	private void endTell(ServerLevel level) {
		BossPlan.Move m = tell;
		tell = null;
		tellLeft = 0;
		if (m != null) plan.pose(this, m, false);
		light(level, false);
		BossNet.tell(this, level);
	}

	private void cancelTell(ServerLevel level) {
		if (tell != null) endTell(level);
		marks.clear();
	}

	/** The tell's light: block light round its head while it winds up, gone the moment it strikes. */
	private void light(ServerLevel level, boolean on) {
		for (BlockPos p : lights) if (level.getBlockState(p).is(Blocks.LIGHT)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
		lights.clear();
		if (!on) return;
		int lv = Mth.clamp((int) BossSettings.get("tellLight"), 1, 15);
		Vec3 eye = boss.getEyePosition();
		double w = boss.getBbWidth() * 0.5 + 1.5;
		Vec3[] spots = {eye, eye.add(w, 0, 0), eye.add(-w, 0, 0), eye.add(0, 0, w), eye.add(0, 0, -w), boss.position().add(0, 1, 0)};
		for (Vec3 s : spots) {
			BlockPos p = BlockPos.containing(s);
			if (level.getBlockState(p).isAir()) {
				level.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lv), 3);
				lights.add(p);
			}
		}
	}

	// ---- helpers for the plans' strikes ----

	/** A sound only this player hears, at his own ears. */
	public static void hear(ServerPlayer p, net.minecraft.sounds.SoundEvent s, SoundSource src, float vol, float pitch) {
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(s),
				src, p.getX(), p.getY(), p.getZ(), vol, pitch, p.getRandom().nextLong()));
	}


	public @Nullable ServerPlayer holderPlayer(ServerLevel level) {
		return holder == null ? null : level.getPlayerByUUID(holder) instanceof ServerPlayer p ? p : null;
	}

	/** Hurts and throws every standing fighter within r of a point. */
	public void blast(ServerLevel level, Vec3 at, double r, float dmg, double push, double lift) {
		for (ServerPlayer p : standing(level)) {
			double d = Math.hypot(p.getX() - at.x, p.getZ() - at.z);
			if (d > r || Math.abs(p.getY() - at.y) > r + 3) continue;
			hit(level, p, dmg * (float) (1 - 0.5 * d / r), p.position().subtract(at), push, lift);
		}
	}

	public void hit(ServerLevel level, ServerPlayer p, float dmg, Vec3 away, double push, double lift) {
		p.hurtServer(level, level.damageSources().mobAttack(boss), dmg);
		Vec3 a = away.multiply(1, 0, 1);
		a = a.lengthSqr() < 1e-4 ? Vec3.ZERO : a.normalize();
		p.setDeltaMovement(p.getDeltaMovement().add(a.x * push, lift, a.z * push));
		com.sparky.lanternring.RingPowers.syncVelocity(p);
	}

	public void minion(Entity e) {
		minions.add(e);
		e.addTag("lanternring_boss_minion");
	}

	// ---- the grab ----

	public void grab(ServerLevel level, ServerPlayer p) {
		if (grabbed != null || Downed.is(p)) return;
		grabbed = p.getUUID();
		grabTicks = 0;
		breakUses = 0;
		breakDamage = 0;
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.HOSTILE, 2f, 0.5f);
		p.sendOverlayMessage(Component.translatable("boss.lanternring.grabbed"));
		for (ServerPlayer o : standing(level)) if (o != p) o.sendOverlayMessage(Component.translatable("boss.lanternring.grabbed.other", p.getDisplayName()));
		BossNet.send(this, level);
	}

	/** A teammate's use (right click) on the held player. */
	public void use(ServerLevel level, ServerPlayer by) {
		breakUses++;
		level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.5f, 0.8f + breakUses * 0.1f);
	}

	private void grab(ServerLevel level, List<ServerPlayer> in) {
		if (grabbed == null) return;
		ServerPlayer p = level.getPlayerByUUID(grabbed) instanceof ServerPlayer sp ? sp : null;
		if (p == null || !p.isAlive() || Downed.is(p) || !boss.isAlive()) {
			release(level, p, false);
			return;
		}
		grabTicks++;
		Vec3 at = plan.grabPoint(this);
		p.teleportTo(at.x, at.y, at.z);
		p.setDeltaMovement(Vec3.ZERO);
		com.sparky.lanternring.RingPowers.syncVelocity(p);
		if (grabTicks % 20 == 0) {
			p.hurtServer(level, level.damageSources().mobAttack(boss), damageGrab());
			level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, p.getX(), p.getY() + 1, p.getZ(), 4, 0.3, 0.3, 0.3, 0.1);
		}
		boolean solo = BossSettings.solo() && in.stream().filter(o -> !Downed.is(o) && o != p).count() == 0;
		if (breakDamage >= BossSettings.get("breakFreeDamage") * (1 + 0.25 * (players() - 1)) || breakUses >= BossSettings.get("breakFreeUses")
				|| (solo && grabTicks >= BossSettings.ticks("soloStruggleSeconds"))) {
			release(level, p, true);
		} else if (grabTicks >= BossSettings.ticks("grabSeconds")) {
			release(level, p, false);
			p.hurtServer(level, level.damageSources().mobAttack(boss), damageGrab() * 2);
		}
	}

	private float damageGrab() {
		String k = plan.key() + ".crush";
		double base = BossSettings.defaults().containsKey(k) ? BossSettings.get(k) : BossSettings.get("grabDamage");
		return (float) (base * (1 + BossSettings.get("damagePerPlayer") * (players() - 1)));
	}

	/** Lets go: broken free (the boss staggers, the player is thrown clear) or simply dropped. */
	public void release(ServerLevel level, @Nullable ServerPlayer p, boolean brokeFree) {
		grabbed = null;
		if (p != null) {
			Vec3 away = p.position().subtract(boss.position()).multiply(1, 0, 1);
			away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
			p.setDeltaMovement(away.x * 1.2, 0.6, away.z * 1.2);
			com.sparky.lanternring.RingPowers.syncVelocity(p);
			if (brokeFree) {
				freed = p.getUUID();
				freedAt = level.getGameTime();
				stagger = BossSettings.ticks("staggerSeconds");
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 3f, 0.6f);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX(), p.getY() + 1, p.getZ(), 6, 0.8, 0.5, 0.8, 0);
				for (ServerPlayer o : fighters(level)) o.sendOverlayMessage(Component.translatable("boss.lanternring.free"));
			}
		}
		BossNet.send(this, level);
	}

	// ---- the end ----

	private void win(ServerLevel level) {
		over = true;
		cancelTell(level);
		if (grabbed != null) release(level, level.getPlayerByUUID(grabbed) instanceof ServerPlayer sp ? sp : null, false);
		int xp = (int) (BossSettings.get("rewardXp") * Math.max(1, plan.health() / 600));
		for (UUID id : fought) {
			if (!(level.getPlayerByUUID(id) instanceof ServerPlayer p)) continue;
			if (Downed.is(p)) Downed.lift(p, null);
			for (ItemStack s : plan.reward()) p.getInventory().placeItemBackInInventory(s.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
			p.giveExperiencePoints(xp);
			p.sendOverlayMessage(Component.translatable("boss.lanternring.won", Component.translatable("boss.lanternring." + plan.id())));
			BossFight.hear(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
		}
		finish(level, true);
	}

	private void lose(ServerLevel level) {
		over = true;
		cancelTell(level);
		if (grabbed != null) release(level, level.getPlayerByUUID(grabbed) instanceof ServerPlayer sp ? sp : null, false);
		boss.setHealth(boss.getMaxHealth());
		finish(level, false);
		Bosses.forget(this);
	}

	private void finish(ServerLevel level, boolean won) {
		bar.removeAllPlayers();
		light(level, false);
		if (arena != null) {
			arena.clearSeals(level);
			arena.open();
		}
		for (Entity m : minions) if (m.isAlive()) m.discard();
		minions.clear();
		plan.end(this, level, won);
		BossNet.send(this, level);
	}

	/** The boss left the world (unloaded, discarded): everything it put down goes at once. */
	void drop(ServerLevel level) {
		over = true;
		bar.removeAllPlayers();
		light(level, false);
		if (arena != null) arena.restoreAll(level);
		arena = null;
		for (Entity m : minions) if (m.isAlive()) m.discard();
		minions.clear();
	}

	/** For tests: the phase and the moves the plan has. */
	public Map<String, Object> state(ServerLevel level) {
		Map<String, Object> m = new HashMap<>();
		m.put("phase", phase);
		m.put("warded", warded);
		m.put("players", players);
		m.put("holder", holder);
		m.put("grabbed", grabbed);
		m.put("tell", tell == null ? null : tell.id());
		return m;
	}
}
