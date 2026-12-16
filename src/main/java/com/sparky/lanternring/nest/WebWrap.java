package com.sparky.lanternring.nest;

import com.sparky.lanternring.LanternRing;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Queen's web round a player (J's co-op ask: bosses "that require you and whoever youre playing with"). Wrapped, a player
 * cannot walk, jump, swing or use anything; alone they struggle free slowly (hitting the silk speeds it a little); a friend's
 * blade or hand cuts them out in a couple of strokes. The wrap is an entity that stands on its player, so every client sees
 * the silk, the struggle and the bands falling as it is cut.
 */
public class WebWrap extends Mob {
	private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(WebWrap.class, EntityDataSerializers.INT);
	/** 1 freshly wrapped, 0 free. */
	private static final EntityDataAccessor<Float> HOLD = SynchedEntityData.defineId(WebWrap.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> STRUGGLE = SynchedEntityData.defineId(WebWrap.class, EntityDataSerializers.INT);
	static final Identifier BOUND = LanternRing.id("webbed");
	/** Who is wrapped: player to wrap. */
	private static final Map<UUID, WebWrap> WRAPPED = new ConcurrentHashMap<>();
	private @Nullable UUID owner;
	private int cuts;
	private float hold = 1;

	public WebWrap(EntityType<? extends WebWrap> type, Level level) {
		super(type, level);
		setNoGravity(true);
		setNoAi(true);
		setSilent(true);
		noPhysics = true;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(OWNER, -1);
		builder.define(HOLD, 1f);
		builder.define(STRUGGLE, 0);
	}

	/** The wrapped player's entity id, as every client sees it. */
	public int ownerId() {
		return entityData.get(OWNER);
	}

	/** 1 freshly wrapped down to 0 free. */
	public float hold() {
		return entityData.get(HOLD);
	}

	/** Ticks since the last struggle or cut (the silk shakes). */
	public int shaken() {
		return entityData.get(STRUGGLE);
	}

	public int cuts() {
		return cuts;
	}

	public static boolean webbed(Player p) {
		WebWrap w = WRAPPED.get(p.getUUID());
		return w != null && w.isAlive();
	}

	public static @Nullable WebWrap of(Player p) {
		WebWrap w = WRAPPED.get(p.getUUID());
		return w != null && w.isAlive() ? w : null;
	}

	/** Wraps a player (a fresh hit while wrapped tightens it again). */
	public static WebWrap wrap(ServerLevel level, Player p) {
		WebWrap w = of(p);
		if (w == null) {
			w = new WebWrap(Nest.WRAP, level);
			w.owner = p.getUUID();
			w.entityData.set(OWNER, p.getId());
			w.snapTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
			level.addFreshEntity(w);
			WRAPPED.put(p.getUUID(), w);
		}
		w.hold = 1;
		w.cuts = 0;
		w.entityData.set(HOLD, 1f);
		bind(p, true);
		p.setDeltaMovement(Vec3.ZERO);
		p.needsSync = true;
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOL_PLACE, SoundSource.HOSTILE, 1.4f, 0.6f);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SPIDER_AMBIENT, SoundSource.HOSTILE, 0.8f, 1.6f);
		return w;
	}

	private static void bind(Player p, boolean on) {
		for (net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr : java.util.List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
			AttributeInstance a = p.getAttribute(attr);
			if (a == null) continue;
			if (on) a.addOrUpdateTransientModifier(new AttributeModifier(BOUND, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			else a.removeModifier(BOUND);
		}
	}

	private @Nullable Player player() {
		return owner == null ? null : level().getPlayerByUUID(owner);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			// Stand exactly on the player as this client sees them, so the silk never lags behind.
			Entity p = level().getEntity(ownerId());
			if (p != null) setPos(p.getX(), p.getY(), p.getZ());
			return;
		}
		Player p = player();
		if (p == null || !p.isAlive() || p.isSpectator()) {
			free(false);
			return;
		}
		setPos(p.getX(), p.getY(), p.getZ());
		setYRot(p.getYRot());
		bind(p, true);
		if (p.getDeltaMovement().horizontalDistanceSqr() > 0.0001) {
			p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
			p.needsSync = true;
		}
		// Alone it gives slowly: the whole setting's seconds from a fresh wrap.
		hold -= 1f / NestSettings.WEBBED.ticks();
		entityData.set(HOLD, Math.max(0, hold));
		if (shaken() > 0) entityData.set(STRUGGLE, shaken() - 1);
		if (hold <= 0) free(true);
	}

	/** A stroke at the silk: from a friend it cuts, from the wrapped player it is a struggle. */
	public void cutBy(Player by) {
		if (!(level() instanceof ServerLevel level)) return;
		entityData.set(STRUGGLE, 8);
		if (owner != null && owner.equals(by.getUUID())) {
			hold -= 0.06f;
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.8f, 0.8f);
		} else {
			cuts++;
			hold = Math.min(hold, 1f - (float) cuts / NestSettings.CUT.i());
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.2f, 0.8f + 0.2f * cuts);
			level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 1, getZ(), 18, 0.4, 0.7, 0.4, 0.02);
			if (cuts >= NestSettings.CUT.i()) hold = 0;
		}
		entityData.set(HOLD, Math.max(0, hold));
		if (hold <= 0) free(true);
	}

	/** Lets the player go. */
	public void free(boolean loud) {
		Player p = player();
		if (p != null) {
			bind(p, false);
			WRAPPED.remove(p.getUUID(), this);
		}
		if (owner != null) WRAPPED.remove(owner, this);
		if (loud && level() instanceof ServerLevel level) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.4f, 0.7f);
			level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 1, getZ(), 40, 0.5, 0.9, 0.5, 0.05);
		}
		discard();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			free(false);
			return true;
		}
		if (source.getEntity() instanceof Player by) cutBy(by);
		else if (source.is(DamageTypeTags.IS_FIRE)) {
			hold -= 0.25f;
			entityData.set(HOLD, Math.max(0, hold));
			if (hold <= 0) free(true);
		}
		return false;
	}

	@Override
	protected InteractionResult mobInteract(Player by, net.minecraft.world.InteractionHand hand) {
		if (!level().isClientSide()) cutBy(by);
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void remove(RemovalReason reason) {
		Player p = player();
		if (p != null && WRAPPED.get(p.getUUID()) == this) {
			bind(p, false);
			WRAPPED.remove(p.getUUID());
		}
		super.remove(reason);
	}

	/** Wrapped hands do nothing but tear at the silk; leaving the game frees you. */
	static void init() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!webbed(player)) return InteractionResult.PASS;
			if (entity instanceof WebWrap w && !level.isClientSide()) w.cutBy(player);
			return entity instanceof WebWrap ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> webbed(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				webbed(player) && !(entity instanceof WebWrap) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			WebWrap w = WRAPPED.remove(handler.getPlayer().getUUID());
			if (w != null) server.execute(() -> w.free(false));
			bind(handler.getPlayer(), false);
		});
	}

	/** Everyone wrapped (tests, cleanup). */
	public static Map<UUID, WebWrap> wrapped() {
		return WRAPPED;
	}
}
