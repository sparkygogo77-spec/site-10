package com.sparky.lanternring.sea;

import com.sparky.lanternring.WhatsNew;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The altar in the drowned gate, at the bottom of the world. It holds the deep star. Take it: the gate notices. Lay it back:
 * the sleeper is called ({@link #CALLED}). Until a boss answers that event, the sleeper only turns over.
 */
public class SleeperAltar extends Block {
	public static final BooleanProperty STAR = BooleanProperty.create("star");

	/** Someone laid the star on the altar. Return true if something rises to answer; otherwise the ground only stirs. */
	@FunctionalInterface
	public interface Called {
		boolean called(ServerLevel level, BlockPos altar, ServerPlayer by);
	}

	public static final Event<Called> CALLED = EventFactory.createArrayBacked(Called.class, all -> (level, altar, by) -> {
		for (Called c : all) if (c.called(level, altar, by)) return true;
		return false;
	});

	public SleeperAltar(Properties props) {
		super(props);
		registerDefaultState(stateDefinition.any().setValue(STAR, false));
	}

	static void init() {
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(STAR);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!state.getValue(STAR)) return InteractionResult.PASS;
		if (level instanceof ServerLevel server) {
			level.setBlockAndUpdate(pos, state.setValue(STAR, false));
			ItemStack star = new ItemStack(SeaMobs.DEEP_STAR);
			if (!player.getInventory().add(star)) popResource(level, pos.above(), star);
			stir(server, pos, 0.6f);
			WhatsNew.done(player, "sea_star");
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (state.getValue(STAR) || !stack.is(SeaMobs.DEEP_STAR)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
		if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
			level.setBlockAndUpdate(pos, state.setValue(STAR, true));
			stack.consume(1, player);
			WhatsNew.done(player, "sea_called");
			if (!CALLED.invoker().called(server, pos, by)) {
				stir(server, pos, 1.4f);
				for (Player p : level.getEntitiesOfClass(Player.class, new net.minecraft.world.phys.AABB(pos).inflate(40))) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0));
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** The gate notices: the floor shakes, the runes breathe, something behind the door turns over. */
	private static void stir(ServerLevel level, BlockPos pos, float strength) {
		Vec3 at = Vec3.atCenterOf(pos);
		SeaMobs.send(level, new SeaFxPayload(SeaFxPayload.STIR, at, strength, 48));
		level.playSound(null, at.x, at.y, at.z, SeaSounds.STIR, SoundSource.HOSTILE, 4f, strength > 1 ? 0.9f : 1.1f);
		level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y - 3, at.z, 500, 9, 1, 9, 0.2);
		level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y - 2, at.z, 40, 7, 1, 7, 0.02);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource r) {
		if (state.getValue(STAR)) level.addParticle(ParticleTypes.GLOW, pos.getX() + r.nextDouble(), pos.getY() + 1 + r.nextDouble() * 0.6, pos.getZ() + r.nextDouble(), 0, 0.02, 0);
		else if (r.nextInt(6) == 0) level.addParticle(ParticleTypes.SCULK_SOUL, pos.getX() + r.nextDouble(), pos.getY() + 1.1, pos.getZ() + r.nextDouble(), 0, 0.03, 0);
	}
}
