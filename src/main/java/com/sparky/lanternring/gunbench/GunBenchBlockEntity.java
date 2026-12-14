package com.sparky.lanternring.gunbench;

import com.mojang.serialization.Codec;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** 🔧 GUNBENCH: the gun that lies on a bench, and the firing lane built beside it. */
public class GunBenchBlockEntity extends BlockEntity {
	private ItemStack gun = ItemStack.EMPTY;
	/** Every block the lane put down, so taking it away takes only those. */
	final List<BlockPos> lane = new ArrayList<>();

	public GunBenchBlockEntity(BlockPos pos, BlockState state) {
		super(ModRegistry.GUN_BENCH_ENTITY, pos, state);
	}

	public ItemStack gun() {
		return gun;
	}

	public void put(ItemStack stack) {
		gun = stack;
		changed();
	}

	public boolean hasLane() {
		return !lane.isEmpty();
	}

	void changed() {
		setChanged();
		if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Into his hand: what he held goes on the bench if it is a gun, else the gun goes where there is room. */
	public void give(ServerPlayer p) {
		if (gun.isEmpty()) return;
		ItemStack held = p.getMainHandItem(), was = gun;
		if (held.isEmpty()) {
			p.setItemInHand(InteractionHand.MAIN_HAND, was);
			gun = ItemStack.EMPTY;
		} else if (Guns.of(held) != null) {
			p.setItemInHand(InteractionHand.MAIN_HAND, was);
			gun = held;
		} else {
			int free = p.getInventory().getFreeSlot();
			if (free >= 0 && free < 9) {
				p.getInventory().setItem(free, was);
				p.getInventory().setSelectedSlot(free);
				p.connection.send(new ClientboundSetHeldSlotPacket(free));
			} else if (!p.getInventory().add(was)) Block.popResource(p.level(), p.blockPosition(), was);
			gun = ItemStack.EMPTY;
		}
		changed();
		p.level().playSound(null, worldPosition, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.8f, 1.1f);
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (!(level instanceof ServerLevel in)) return;
		if (!gun.isEmpty()) Block.popResource(in, pos, gun);
		gun = ItemStack.EMPTY;
		FiringLane.clear(in, this);
	}

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		if (!gun.isEmpty()) out.store("gun", ItemStack.CODEC, gun);
		if (!lane.isEmpty()) out.store("lane", Codec.LONG.listOf(), lane.stream().map(BlockPos::asLong).toList());
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		gun = in.read("gun", ItemStack.CODEC).orElse(ItemStack.EMPTY);
		lane.clear();
		in.read("lane", Codec.LONG.listOf()).ifPresent(l -> l.forEach(x -> lane.add(BlockPos.of(x))));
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
