package com.sparky.lanternring.gunplay;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.util.RandomSource;

/**
 * 🎯 GUNPLAY (J, 16 Dec: "create the wall gun chalk effect"): a gun drawn in chalk on a wall that glows faintly. Place the chalk on
 * the side of any block; it draws the M16 until a builder sets another: sneak and right click it with the gun in hand (in creative).
 * Anyone else right clicks to buy that gun, in a zombies game with points, outside one with emeralds; holding that gun
 * already, the same click buys a full refill at half the price. The chalk shimmers bright when it sells. FACING is the way the
 * drawing faces (away from its wall).
 */
public final class WallChalk {
	private WallChalk() {
	}

	/** Points in a zombies game: the gun's {@code wall_cost} (guns.json), else by what it is. */
	public static int cost(GunSpec g) {
		if (g.wall_cost > 0) return g.wall_cost;
		return g.special != null ? 3000 : (int) Math.max(500, Math.min(3000, g.damage * g.magazine / 3 / 100) * 100);
	}

	/** Emeralds outside a game: one per 250 points, at least one. */
	public static int emeralds(int points) {
		return Math.max(1, Math.round(points / 250f));
	}

	public static class ChalkBlock extends BaseEntityBlock {
		public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
		private static final VoxelShape[] SHAPES = {Block.box(0, 0, 15, 16, 16, 16), Block.box(0, 0, 0, 16, 16, 1), Block.box(15, 0, 0, 16, 16, 16), Block.box(0, 0, 0, 1, 16, 16)};

		public ChalkBlock(Properties p) {
			super(p);
			registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(FACING);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext ctx) {
			Direction face = ctx.getClickedFace();
			if (face.getAxis().isVertical()) face = ctx.getHorizontalDirection().getOpposite();
			BlockState s = defaultBlockState().setValue(FACING, face);
			return s.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? s : null;
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			BlockPos wall = pos.relative(state.getValue(FACING).getOpposite());
			return level.getBlockState(wall).isFaceSturdy(level, wall, state.getValue(FACING));
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction way, BlockPos next, BlockState there, RandomSource random) {
			return way == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(state, level, ticks, pos, way, next, there, random);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return switch (state.getValue(FACING)) {
				case NORTH -> SHAPES[0];
				case SOUTH -> SHAPES[1];
				case WEST -> SHAPES[2];
				default -> SHAPES[3];
			};
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return Shapes.empty();
		}

		@Override
		protected RenderShape getRenderShape(BlockState state) {
			return RenderShape.INVISIBLE;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Chalk(pos, state);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
			GunSpec g = Guns.of(stack);
			if (g != null && player.isSecondaryUseActive() && player.getAbilities().instabuild) {
				if (level.getBlockEntity(pos) instanceof Chalk c && player instanceof ServerPlayer p) {
					c.gun(g.id);
					p.sendOverlayMessage(Component.translatable("message.lanternring.chalk_set", Component.translatable(Guns.item(g.id).getDescriptionId())));
					level.playSound(null, pos, SoundEvents.CALCITE_PLACE, SoundSource.BLOCKS, 1f, 1.6f);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof Chalk c) c.buy(p);
			return InteractionResult.SUCCESS;
		}
	}

	/** What a chalk drawing holds: which gun, and when it last sold (for the shimmer). */
	public static class Chalk extends BlockEntity {
		private String gun = "m16";
		private long soldAt = -1000;

		public Chalk(BlockPos pos, BlockState state) {
			super(Gunplay.CHALK_ENTITY, pos, state);
		}

		public String gun() {
			return gun;
		}

		public long soldAt() {
			return soldAt;
		}

		public void gun(String id) {
			gun = id;
			changed();
		}

		private void changed() {
			setChanged();
			if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}

		/** A right click: buy the gun, or a refill when it is already held. True when it sold. */
		public boolean buy(ServerPlayer p) {
			GunSpec g = Guns.byId(gun);
			if (g == null) return false;
			ServerLevel level = p.level();
			int full = cost(g);
			ItemStack have = held(p, g.id);
			boolean refill = !have.isEmpty();
			int price = refill ? full / 2 : full;
			ZombieGame game = ZombieGame.of(p);
			if (refill && full(p, game, g, have)) {
				p.sendOverlayMessage(Component.translatable("message.lanternring.chalk_full"));
				return false;
			}
			if (game != null) {
				if (!game.buy(p, price)) return false;
			} else if (!p.getAbilities().instabuild) {
				int em = emeralds(price);
				if (p.getInventory().countItem(Items.EMERALD) < em) {
					p.sendOverlayMessage(Component.translatable("message.lanternring.chalk_emeralds", em));
					level.playSound(null, worldPosition, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.7f, 1f);
					return false;
				}
				take(p, em);
			}
			if (refill) {
				if (game != null) game.gamer(p).fill(p, g);
				else {
					have.set(ModComponents.ROUNDS, com.sparky.lanternring.gunbench.GunTuner.of(have).magazine(false));
					ZombieGun.anim(have, level, com.sparky.lanternring.zombies.GunAnim.RELOAD, 30);
				}
				level.playSound(null, worldPosition, SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1f, 1f);
			} else {
				ItemStack fresh = Guns.stack(g.id);
				if (game != null) game.gamer(p).drop(g.id);
				if (!p.getInventory().add(fresh)) Block.popResource(level, p.blockPosition(), fresh);
				ZombieGun.anim(fresh, level, com.sparky.lanternring.zombies.GunAnim.INSPECT, 50);
				level.playSound(null, worldPosition, SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1f, 1.1f);
			}
			// The chalk shimmers: a bright pulse on every client and dust off the wall.
			soldAt = level.getGameTime();
			changed();
			Vec3 at = Vec3.atCenterOf(worldPosition);
			level.sendParticles(ParticleTypes.WAX_OFF, at.x, at.y, at.z, 24, 0.35, 0.3, 0.35, 0.02);
			level.sendParticles(ParticleTypes.WHITE_ASH, at.x, at.y, at.z, 40, 0.4, 0.3, 0.4, 0.01);
			level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, 1.5f);
			return true;
		}

		private static ItemStack held(ServerPlayer p, String id) {
			for (ItemStack s : p.getInventory()) {
				GunSpec g = Guns.of(s);
				if (g != null && g.id.equals(id)) return s;
			}
			return ItemStack.EMPTY;
		}

		private static boolean full(ServerPlayer p, ZombieGame game, GunSpec g, ItemStack have) {
			if (game != null) {
				ZombieGun.GunState st = game.gamer(p).gun(g.id);
				return st.mag >= g.magazine(st.upgraded) && st.reserve >= g.reserve(st.upgraded);
			}
			return have.getOrDefault(ModComponents.ROUNDS, 0) >= com.sparky.lanternring.gunbench.GunTuner.of(have).magazine(false);
		}

		private static void take(ServerPlayer p, int n) {
			for (ItemStack s : p.getInventory()) {
				if (n <= 0) return;
				if (s.is(Items.EMERALD)) {
					int k = Math.min(n, s.getCount());
					s.shrink(k);
					n -= k;
				}
			}
		}

		@Override
		protected void saveAdditional(ValueOutput out) {
			super.saveAdditional(out);
			out.putString("gun", gun);
			out.putLong("sold", soldAt);
		}

		@Override
		protected void loadAdditional(ValueInput in) {
			super.loadAdditional(in);
			gun = in.getStringOr("gun", "m16");
			soldAt = in.getLongOr("sold", -1000);
		}

		@Override
		public Packet<ClientGamePacketListener> getUpdatePacket() {
			return ClientboundBlockEntityDataPacket.create(this);
		}

		@Override
		public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
			return saveCustomOnly(registries);
		}
	}
}
