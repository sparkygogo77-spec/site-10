package com.sparky.lanternring.nest;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * An egg sac of the Queen's brood, silk-wrapped and glowing with eggs. Swords bounce off: only fire kills it (flint and steel,
 * a fire charge, a torch held to it, a burning blade or arrow, lava). The sacs of one chamber are webbed together and burn
 * together. The co-op rule ({@link NestFights}): once one chamber is lit, the other must be lit within a few seconds, or its
 * sacs split and the brood pours out.
 */
public class EggSac extends Mob {
	public static final int WHOLE = 0, BURNING = 1, HATCHING = 2;
	/** The state as this client eases between them (the drawing's weights). */
	public final com.sparky.lanternring.moon.life.Mood mood = new com.sparky.lanternring.moon.life.Mood(4, 3, 3);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(EggSac.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> BIG = SynchedEntityData.defineId(EggSac.class, EntityDataSerializers.BOOLEAN);
	private long nest;
	private int chamber, t;

	public EggSac(EntityType<? extends EggSac> type, Level level) {
		super(type, level);
		setNoAi(true);
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 10).add(Attributes.KNOCKBACK_RESISTANCE, 1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, WHOLE);
		builder.define(BIG, false);
	}

	public void place(long nest, int chamber, boolean big) {
		this.nest = nest;
		this.chamber = chamber;
		entityData.set(BIG, big);
	}

	public long nest() {
		return nest;
	}

	public int chamber() {
		return chamber;
	}

	public boolean big() {
		return entityData.get(BIG);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public int ticksInState() {
		return t;
	}

	void setState(int s) {
		if (state() != s) {
			entityData.set(STATE, s);
			t = 0;
		}
	}

	/** Set alight: this sac and its chamber's (they share the silk). */
	public void ignite() {
		if (!(level() instanceof ServerLevel level) || state() != WHOLE) return;
		NestFights.chamberLit(level, this);
	}

	void burnNow() {
		if (state() != WHOLE) return;
		setState(BURNING);
		setRemainingFireTicks(200);
		playSound(SoundEvents.FIRECHARGE_USE, 1.2f, 0.8f);
	}

	void hatchNow() {
		if (state() != WHOLE) return;
		setState(HATCHING);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(Math.max(0, Math.min(2, state())));
		if (!(level() instanceof ServerLevel level)) return;
		t++;
		if (state() == WHOLE && isOnFire()) ignite();
		switch (state()) {
			case BURNING -> {
				if (t % 4 == 0) {
					level.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.6, getZ(), 6, 0.3, 0.4, 0.3, 0.02);
					level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 2, 0.2, 0.2, 0.2, 0.01);
				}
				if (t % 10 == 0) playSound(SoundEvents.SPIDER_HURT, 0.6f, 2f);   // the eggs shrill as they cook
				if (t >= NestSettings.SAC_BURN.ticks()) {
					level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_DEATH, SoundSource.HOSTILE, 1f, 0.6f);
					level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.6, getZ(), 20, 0.3, 0.4, 0.3, 0.03);
					discard();
				}
			}
			case HATCHING -> {
				if (t % 3 == 0) playSound(SoundEvents.TURTLE_EGG_CRACK, 1f, 0.7f + random.nextFloat() * 0.4f);
				if (t == 20) {
					int n = NestSettings.SAC_HATCH.i() * (big() ? 2 : 1);
					for (int i = 0; i < n; i++) NestDread.spawnSpider(level, getX() + random.nextGaussian() * 0.5, getY() + 0.5, getZ() + random.nextGaussian() * 0.5);
					level.playSound(null, getX(), getY(), getZ(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.HOSTILE, 1.6f, 0.6f);
					level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.6, getZ(), 40, 0.4, 0.5, 0.4, 0.05);
					discard();
				}
			}
			default -> {
				if (random.nextInt(160) == 0) playSound(SoundEvents.SPIDER_STEP, 0.3f, 2f);   // something moves inside
			}
		}
	}

	private static boolean lights(ItemStack s) {
		return s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE) || s.is(Items.TORCH) || s.is(Items.SOUL_TORCH) || s.is(Items.LAVA_BUCKET);
	}

	@Override
	protected InteractionResult mobInteract(Player by, InteractionHand hand) {
		ItemStack s = by.getItemInHand(hand);
		if (!lights(s)) return InteractionResult.PASS;
		if (!level().isClientSide()) {
			ignite();
			if (s.is(Items.FLINT_AND_STEEL)) s.hurtAndBreak(1, by, hand);
			else if (s.is(Items.FIRE_CHARGE) && !by.getAbilities().instabuild) s.shrink(1);
			playSound(SoundEvents.FLINTANDSTEEL_USE, 1f, 1f);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
		if (source.is(DamageTypeTags.IS_FIRE) || source.getDirectEntity() != null && source.getDirectEntity().isOnFire()) {
			ignite();
			return false;
		}
		// A blade bounces off the silk: the sac shudders and the eggs inside stir.
		if (source.getEntity() instanceof Player) {
			playSound(SoundEvents.WOOL_HIT, 1f, 0.6f);
			level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.6, getZ(), 6, 0.3, 0.3, 0.3, 0.01);
		}
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putLong("Nest", nest);
		out.putInt("Chamber", chamber);
		out.putBoolean("Big", big());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		nest = in.getLongOr("Nest", 0);
		chamber = in.getIntOr("Chamber", 0);
		entityData.set(BIG, in.getBooleanOr("Big", false));
	}
}
