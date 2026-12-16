package com.sparky.lanternring.doom;

import com.sparky.lanternring.WhatsNew;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🎭 DOOMGAME (goal 2, J 16 Dec: "complex bosses that require you and whoever youre playing with"): Doom himself, in
 * the suit, as a boss with three phases, each with its own moves, every move told before it lands (a pose the
 * clients draw, a sound, light at his hands, 0.5-1.5 s), a boss bar for everyone in the arena, health that grows
 * with every extra player there, a threat table (who hurt him most is who he goes for), and a shared reward: every
 * player who hurt him gets the mask.
 * <ol>
 * <li>Sovereign (full to two thirds): walks at you. A gauntlet beam that sweeps a ravine across where you stand; a
 * sphere; a backhand up close.</li>
 * <li>Sorcerer (to one third): rises and hovers. Twin beams raking the ground; volleys of three spheres; the rune
 * storm (bolts every few ticks).</li>
 * <li>Monarch (the last third): down again and fast. The nova slam (he rises, the glow gathers, he drops); twin beams
 * that chase; the gauntlet sweep, faster.</li>
 * </ol>
 * Between phases he is untouchable for two seconds and throws a nova. Every number is a DoomTuning setting.
 */
public class DoomBoss extends Monster {
	public enum Move {
		NONE, SWEEP, SPHERE, BACKHAND, TWIN_RAKE, VOLLEY, STORM, NOVA_SLAM, TWIN_CHASE;
	}

	private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(DoomBoss.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(DoomBoss.class, EntityDataSerializers.INT);
	/** Positive while the move is being told (ticks left), zero while it acts. */
	private static final EntityDataAccessor<Integer> TELL = SynchedEntityData.defineId(DoomBoss.class, EntityDataSerializers.INT);

	private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.lanternring.doom_boss"),
			BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);
	private final Map<UUID, Float> threat = new HashMap<>();
	private int rest = 40, acting, changing, players = 1;
	private float sweep;
	private @Nullable Vec3 sweepFrom, sweepTo;

	public DoomBoss(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 500;
		bar.setDarkenScreen(true);
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 700).add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.ATTACK_DAMAGE, 12).add(Attributes.FOLLOW_RANGE, 96).add(Attributes.ARMOR, 14)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.STEP_HEIGHT, 1.5);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PHASE, 1);
		builder.define(MOVE, 0);
		builder.define(TELL, 0);
	}

	public int phase() {
		return entityData.get(PHASE);
	}

	public Move move() {
		return Move.values()[Mth.clamp(entityData.get(MOVE), 0, Move.values().length - 1)];
	}

	public int tell() {
		return entityData.get(TELL);
	}

	/** Sets his health from the settings and the players in the arena (a new boss, or one more player joins). */
	public void scale(int n) {
		players = Math.max(1, n);
		double want = DoomTuning.BOSS_HEALTH.get() * (1 + DoomTuning.BOSS_PER_PLAYER.get() * (players - 1));
		AttributeInstance a = getAttribute(Attributes.MAX_HEALTH);
		if (a == null || Math.abs(effectiveMaxHealth() - want) < 1) return;
		float ratio = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1;
		// the game caps health at 1024: above that he keeps 1024 and takes damage divided by how far over he is
		double base = Math.min(want, HEALTH_CAP);
		toughness = (float) (want / base);
		a.setBaseValue(base);
		setHealth((float) (base * ratio));
	}

	static final double HEALTH_CAP = 1000;
	private float toughness = 1;

	/** His health counted in damage he can take (health times how much each hit is divided). */
	public float effectiveMaxHealth() {
		return getMaxHealth() * toughness;
	}

	public int players() {
		return players;
	}

	// ---- the brain -----------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (tickCount % 20 == 1) arena(level);
		bar.setProgress(getHealth() / getMaxHealth());
		int want = getHealth() > getMaxHealth() * 2 / 3 ? 1 : getHealth() > getMaxHealth() / 3 ? 2 : 3;
		if (want != phase()) newPhase(level, want);
		if (changing > 0) {
			changing--;
			if (changing == 0) setPermanentlyInvulnerable(false);
			return;
		}
		LivingEntity target = pickTarget(level);
		setTarget(target);
		hover(level, target);
		int tell = entityData.get(TELL);
		if (tell > 0) {
			entityData.set(TELL, tell - 1);
			look(target);
			if (tell - 1 == 0) act(level, target);
			return;
		}
		if (acting > 0) {
			acting--;
			running(level, target);
			if (acting == 0) {
				DoomPowers.stop(this);
				entityData.set(MOVE, 0);
				rest = phase() == 3 ? 18 : phase() == 2 ? 26 : 34;
			}
			return;
		}
		if (target == null) return;
		chase(target);
		if (--rest > 0) return;
		choose(level, target);
	}

	/** Who he goes for: the most threat (damage dealt to him, fading), else the nearest player in the arena. */
	private @Nullable LivingEntity pickTarget(ServerLevel level) {
		double r = DoomTuning.BOSS_ARENA.get();
		Player best = null;
		float most = -1;
		for (Player p : level.players()) {
			if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.distanceToSqr(this) > r * r) continue;
			float t = threat.getOrDefault(p.getUUID(), 0f) + (float) (40 / (1 + Math.sqrt(p.distanceToSqr(this))));
			if (t > most) {
				most = t;
				best = p;
			}
		}
		if (tickCount % 20 == 0) threat.replaceAll((k, v) -> v * 0.9f);
		return best;
	}

	private void arena(ServerLevel level) {
		double r = DoomTuning.BOSS_ARENA.get();
		int n = 0;
		for (ServerPlayer p : level.players()) {
			boolean in = p.isAlive() && p.distanceToSqr(this) < r * r;
			if (in) {
				bar.addPlayer(p);
				if (!p.isSpectator()) n++;
			} else bar.removePlayer(p);
		}
		if (n > players) scale(n);
	}

	private void newPhase(ServerLevel level, int phase) {
		entityData.set(PHASE, phase);
		entityData.set(TELL, 0);
		entityData.set(MOVE, 0);
		DoomPowers.stop(this);
		acting = 0;
		rest = 30;
		changing = 40;
		setPermanentlyInvulnerable(true);
		bar.setColor(phase == 2 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.RED);
		setNoGravity(phase == 2);
		DoomPowers.nova(level, this, position(), 7, 6, DoomTuning.BOSS_CUTS.on());
		DoomNet.around(level, position(), new DoomNet.Fx(DoomNet.Fx.PHASE, getId(), position(), position(), phase));
		Component line = Component.translatable("doom.lanternring.boss.phase" + phase);
		for (ServerPlayer p : level.players()) if (p.distanceToSqr(this) < DoomTuning.BOSS_ARENA.get() * DoomTuning.BOSS_ARENA.get()) p.sendOverlayMessage(line);
		DoomPowers.play(level, position(), SoundEvents.WITHER_SPAWN, 1.5f, 1.3f);
	}

	private void hover(ServerLevel level, @Nullable LivingEntity target) {
		if (phase() != 2) return;
		double ground = groundBelow(level);
		Vec3 v = getDeltaMovement();
		double up = (ground + 6.5 - getY()) * 0.08;
		Vec3 side = Vec3.ZERO;
		if (target != null) {
			Vec3 to = target.position().subtract(position());
			double d = Math.sqrt(to.x * to.x + to.z * to.z);
			// Keep 12-18 blocks away, circling.
			double want = d < 12 ? -0.06 : d > 18 ? 0.06 : 0;
			if (d > 0.01) side = new Vec3(to.x / d * want - to.z / d * 0.03, 0, to.z / d * want + to.x / d * 0.03);
		}
		setDeltaMovement(v.x * 0.8 + side.x, Mth.clamp(up, -0.3, 0.3), v.z * 0.8 + side.z);
	}

	private double groundBelow(ServerLevel level) {
		var hit = DoomPowers.ray(level, this, position(), new Vec3(0, -1, 0), 24);
		return hit.getLocation().y;
	}

	private void chase(LivingEntity target) {
		look(target);
		if (phase() == 2) return;
		double d = distanceTo(target);
		if (d > 6) getNavigation().moveTo(target, phase() == 3 ? 1.3 : 1.0);
		else getNavigation().stop();
	}

	private void look(@Nullable LivingEntity target) {
		if (target != null) getLookControl().setLookAt(target, 30, 30);
	}

	/** Picks the next move for his phase, and starts telling it. */
	private void choose(ServerLevel level, LivingEntity target) {
		double d = distanceTo(target);
		Move m;
		int roll = random.nextInt(3);
		switch (phase()) {
			case 1 -> m = d < 4 ? Move.BACKHAND : roll == 0 ? Move.SPHERE : Move.SWEEP;
			case 2 -> m = roll == 0 ? Move.VOLLEY : roll == 1 ? Move.STORM : Move.TWIN_RAKE;
			default -> m = d < 7 || roll == 0 ? Move.NOVA_SLAM : roll == 1 ? Move.TWIN_CHASE : Move.SWEEP;
		}
		int tell = (int) Math.round(DoomTuning.BOSS_TELL.get() * 20 * (m == Move.BACKHAND ? 0.5 : m == Move.NOVA_SLAM ? 1.35 : 1));
		entityData.set(MOVE, m.ordinal());
		entityData.set(TELL, Math.max(10, tell));
		getNavigation().stop();
		// The tell's sound and light: a rising charge, his hands lit (the clients draw the pose and the glow).
		DoomPowers.play(level, position(), m == Move.NOVA_SLAM ? SoundEvents.WARDEN_SONIC_CHARGE : SoundEvents.EVOKER_PREPARE_ATTACK, 2f, m == Move.BACKHAND ? 1.4f : 0.8f);
		DoomNet.around(level, position(), new DoomNet.Fx(DoomNet.Fx.TELL, getId(), position(), target.position(), m.ordinal()));
		if (m == Move.NOVA_SLAM) setDeltaMovement(getDeltaMovement().add(0, 1.0, 0));
	}

	private void act(ServerLevel level, @Nullable LivingEntity target) {
		if (target == null) {
			entityData.set(MOVE, 0);
			return;
		}
		boolean cuts = DoomTuning.BOSS_CUTS.on();
		Vec3 t = target.position();
		switch (move()) {
			case SWEEP, TWIN_RAKE -> {
				// Across where you stand: from one side of you to the other, 7 blocks either way.
				Vec3 across = t.subtract(position()).cross(new Vec3(0, 1, 0));
				across = across.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : across.normalize();
				sweepFrom = t.add(across.scale(-7));
				sweepTo = t.add(across.scale(7));
				sweep = 0;
				acting = phase() == 3 ? 40 : 60;
				DoomPowers.begin(this, move() == Move.SWEEP ? DoomPowers.Power.GAUNTLET : DoomPowers.Power.TWIN, cuts,
						() -> sweepFrom.lerp(sweepTo, Mth.clamp(sweep, 0f, 1f)));
			}
			case TWIN_CHASE -> {
				acting = 50;
				final LivingEntity chased = target;
				DoomPowers.begin(this, DoomPowers.Power.TWIN, cuts, () -> chased.position().add(chased.getDeltaMovement().scale(4)));
			}
			case SPHERE, VOLLEY -> {
				acting = move() == Move.VOLLEY ? 54 : 22;
				final LivingEntity aimed = target;
				DoomPowers.begin(this, DoomPowers.Power.SPHERE, cuts, () -> aimed.position().add(0, aimed.getBbHeight() * 0.5, 0));
			}
			case STORM -> {
				acting = 70;
				final LivingEntity aimed = target;
				// The runes and their lightning, with a slow nova gathering under it (never let go: the storm is the move).
				DoomPowers.begin(this, DoomPowers.Power.NOVA, false, () -> aimed.position());
			}
			case NOVA_SLAM -> {
				acting = 12;
				setDeltaMovement(getDeltaMovement().x, -1.6, getDeltaMovement().z);
			}
			case BACKHAND -> {
				acting = 6;
				if (distanceTo(target) < 4.5) {
					target.hurtServer(level, level.damageSources().mobAttack(this), (float) (14 * DoomTuning.BOSS_DAMAGE.get()));
					Vec3 push = t.subtract(position()).normalize().scale(1.6);
					target.push(push.x, 0.6, push.z);
					target.needsSync = true;
				}
				DoomPowers.play(level, t, SoundEvents.ANVIL_LAND, 1f, 0.6f);
			}
			default -> {
			}
		}
	}

	private void running(ServerLevel level, @Nullable LivingEntity target) {
		switch (move()) {
			case SWEEP, TWIN_RAKE -> sweep += 1f / (phase() == 3 ? 40 : 60);
			case VOLLEY -> {
				// Three spheres: let go at 18, 36 and 54 ticks, charging again between.
				if (acting % 18 == 0) {
					DoomPowers.release(this);
					if (acting > 0 && target != null) {
						final LivingEntity aimed = target;
						DoomPowers.begin(this, DoomPowers.Power.SPHERE, DoomTuning.BOSS_CUTS.on(),
								() -> aimed.position().add(0, aimed.getBbHeight() * 0.5, 0));
					}
				}
			}
			case SPHERE -> {
				if (acting == 1) DoomPowers.release(this);
			}
			case NOVA_SLAM -> {
				if (onGround() || acting == 1) {
					acting = 0;
					DoomPowers.nova(level, this, position(), DoomTuning.NOVA_RADIUS.get() * 1.2, DoomTuning.NOVA_DAMAGE.get() * DoomTuning.BOSS_DAMAGE.get(), DoomTuning.BOSS_CUTS.on());
					entityData.set(MOVE, 0);
					rest = 20;
				}
			}
			default -> {
			}
		}
	}

	// ---- hurt, death, reward -------------------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof Player p) threat.merge(p.getUUID(), amount, Float::sum);
		if (source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) return false;
		return super.hurtServer(level, source, amount / toughness);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			DoomPowers.stop(this);
			// The shared reward: everyone who fought gets the mask (one each), and the win counts for all of them.
			for (ServerPlayer p : level.players()) {
				if (!threat.containsKey(p.getUUID())) continue;
				ItemStack mask = new ItemStack(Doom.MASK);
				if (!p.getInventory().contains(mask)) {
					if (!p.getInventory().add(mask)) p.spawnAtLocation(p.level(), mask);
				}
				p.giveExperiencePoints(300);
				WhatsNew.done(p, "doom.boss");
				p.sendOverlayMessage(Component.translatable("doom.lanternring.boss.won"));
			}
		}
		bar.removeAllPlayers();
	}

	@Override
	public void remove(RemovalReason reason) {
		bar.removeAllPlayers();
		DoomPowers.stop(this);
		super.remove(reason);
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		bar.removePlayer(player);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	/** For the test: force a phase's health. */
	public void hurtTo(float share) {
		setHealth(getMaxHealth() * share);
	}

	public ServerBossEvent bar() {
		return bar;
	}
}
