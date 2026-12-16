package com.sparky.lanternring.block;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.wound.ChipGrid;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 🕳 BLOCKHOLES: the block a CarvedBlock was, and what is left of it; sent to clients so they draw and collide with the same. */
public class CarvedBlockEntity extends BlockEntity {
	private BlockState real = Blocks.STONE.defaultBlockState();
	private ChipGrid grid = ChipGrid.full();
	private VoxelShape shape;
	private List<int[]> boxes;
	/** Bumps on every change, so a client can tell its drawing is old. */
	private int version;

	public CarvedBlockEntity(BlockPos pos, BlockState state) {
		super(ModRegistry.CARVED_ENTITY, pos, state);
	}

	public BlockState real() {
		return real;
	}

	public ChipGrid grid() {
		return grid;
	}

	public int version() {
		return version;
	}

	/** Takes a new shape: saved, sent, and its collision worked out again. */
	public void set(BlockState real, ChipGrid grid) {
		this.real = real;
		this.grid = grid;
		changed();
		setChanged();
		if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
	}

	private void changed() {
		shape = null;
		boxes = null;
		version++;
	}

	/** What is left as cuboids in sixteenths (worked out once per change). */
	public List<int[]> boxes() {
		if (boxes == null) boxes = grid.boxes();
		return boxes;
	}

	/** What is left, as the game's shape: rounds, eyes, feet and the outline all go by it. */
	public VoxelShape shape() {
		if (shape == null) {
			if (grid.count() == 0) shape = Shapes.empty();
			else {
				BitSetDiscreteVoxelShape d = new BitSetDiscreteVoxelShape(ChipGrid.N, ChipGrid.N, ChipGrid.N);
				for (int x = 0; x < ChipGrid.N; x++) for (int y = 0; y < ChipGrid.N; y++) for (int z = 0; z < ChipGrid.N; z++) if (grid.at(x, y, z)) d.fill(x, y, z);
				shape = new CubeVoxelShape(d);
			}
		}
		return shape;
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		real = input.read("real", BlockState.CODEC).orElse(Blocks.STONE.defaultBlockState());
		grid = ChipGrid.load(input.getIntArray("grid").orElse(null));
		changed();
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("real", BlockState.CODEC, real);
		output.putIntArray("grid", grid.save());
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
