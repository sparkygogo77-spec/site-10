package com.sparky.lanternring.drinks;

import com.sparky.lanternring.WhatsNew;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 🥤 TOOLKIT vending: what a vending machine knows, all of it on the server and sent whole to every player who can see it.
 * Six coils of drinks with a few in each that come back slowly; which one is picked; and a sale under way, timed from the
 * game tick it was paid in, so every client plays the same animation from the same start: the coil turns once, the front drink
 * drops into the bin, then the flap swings and the drink is pushed out toward whoever paid.
 */
public class VendingMachineBlockEntity extends BlockEntity {
	public static final int SLOTS = 6, MAX_STOCK = 5;
	/** One drink comes back to the emptiest coil this often (90 s). */
	public static final int RESTOCK_TICKS = 1800;
	/** The sale, in ticks from payment: the motor starts, the coil turns once, the drink falls. */
	public static final int WHIRR = 3, COIL_START = 4, COIL_END = 28;

	/** How long the drink falls from its shelf (top row furthest). */
	public static int fallTicks(int slot) {
		return switch (slot / 2) {
			case 0 -> 7;
			case 1 -> 5;
			default -> 4;
		};
	}

	/** It lands in the bin. */
	public static int land(int slot) {
		return COIL_END + fallTicks(slot);
	}

	/** The flap swings and it is pushed out. */
	public static int pop(int slot) {
		return land(slot) + 12;
	}

	/** The machine is free again. */
	public static int end(int slot) {
		return pop(slot) + 10;
	}

	final int[] stock = new int[SLOTS];
	int selected = -1;
	/** The coil being sold from, or -1. */
	int vendSlot = -1;
	long vendStart;
	/** How far this sale has got on the server: 0 paid, 1 motor, 2 landed, 3 out. */
	int stage;
	/** The last button pressed and when, for the press-in on every client. */
	int pressSlot = -1;
	long pressAt = -100;
	/** When it last said no (the screen flashes). */
	long refuseAt = -100;
	int restock;
	UUID buyer;

	public VendingMachineBlockEntity(BlockPos pos, BlockState state) {
		super(Drinks.VENDING_ENTITY, pos, state);
		Arrays.fill(stock, MAX_STOCK);
	}

	public int stock(int slot) {
		return stock[slot];
	}

	public int selected() {
		return selected;
	}

	public int vendSlot() {
		return vendSlot;
	}

	public long vendStart() {
		return vendStart;
	}

	public int pressSlot() {
		return pressSlot;
	}

	public long pressAt() {
		return pressAt;
	}

	public long refuseAt() {
		return refuseAt;
	}

	public boolean busy() {
		return vendSlot >= 0;
	}

	/** For towns and bases: a machine that shows this drink first, with its coil full. */
	public void feature(Drink d) {
		selected = d.ordinal();
		stock[d.ordinal()] = MAX_STOCK;
		changed();
	}

	public void setStock(int slot, int n) {
		stock[slot] = Math.max(0, Math.min(MAX_STOCK, n));
		changed();
	}

	void changed() {
		setChanged();
		if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	private long now() {
		return level == null ? 0 : level.getGameTime();
	}

	private Vec3 at(double x, double y, double z) {
		return VendingMachineBlock.toWorld(worldPosition, getBlockState().getValue(VendingMachineBlock.FACING), x, y, z);
	}

	private void sound(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> s, double x, double y, double z, float volume, float pitch) {
		Vec3 p = at(x, y, z);
		level.playSound(null, p.x, p.y, p.z, s, SoundSource.BLOCKS, volume, pitch);
	}

	private void no(Player p, Component why) {
		refuseAt = now();
		sound(DrinkSounds.REFUSE, 3, 25, 0, 0.6f, 1f);
		if (p instanceof ServerPlayer sp) sp.sendOverlayMessage(why);
		changed();
	}

	private static Component name(Drink d) {
		return Component.translatable("item.lanternring." + d.id);
	}

	/** A button (or the drink behind the glass) was pressed. */
	public void select(Player p, int slot) {
		Drink d = Drink.of(slot);
		if (d == null || level == null) return;
		pressSlot = slot;
		pressAt = now();
		if (busy()) {
			no(p, Component.translatable("message.lanternring.vending.busy"));
			return;
		}
		selected = slot;
		sound(DrinkSounds.BEEP, 3, 19, 0, 0.5f, 0.85f + slot * 0.06f);
		if (stock[slot] <= 0) {
			no(p, Component.translatable("message.lanternring.vending.sold_out", name(d)));
			return;
		}
		if (p instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable("message.lanternring.vending.selected", slot + 1, name(d)));
		changed();
	}

	/** Money in the slot: sells the picked drink, or gives it back (it is never taken) when it cannot. */
	public boolean pay(Player p, InteractionHand hand) {
		ItemStack money = p.getItemInHand(hand);
		if (!Drinks.pays(money) || level == null) return false;
		if (busy()) {
			no(p, Component.translatable("message.lanternring.vending.busy"));
			return false;
		}
		if (selected < 0) {
			no(p, Component.translatable("message.lanternring.vending.pick"));
			return false;
		}
		if (stock[selected] <= 0) {
			no(p, Component.translatable("message.lanternring.vending.sold_out", name(Drink.of(selected))));
			return false;
		}
		if (!p.hasInfiniteMaterials()) money.shrink(1);
		stock[selected]--;
		vendSlot = selected;
		vendStart = now();
		stage = 0;
		buyer = p.getUUID();
		sound(DrinkSounds.COIN, 3, 12, 0, 0.8f, 1f);
		changed();
		return true;
	}

	/** An empty bottle back in the machine fills its coil by one. */
	public boolean deposit(Player p, InteractionHand hand, Drink d) {
		if (level == null) return false;
		if (stock[d.ordinal()] >= MAX_STOCK) {
			no(p, Component.translatable("message.lanternring.vending.full", name(d)));
			return false;
		}
		if (!p.hasInfiniteMaterials()) p.getItemInHand(hand).shrink(1);
		stock[d.ordinal()]++;
		sound(DrinkSounds.DEPOSIT, 3, 8.5, 0, 0.8f, 1f);
		if (p instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable("message.lanternring.vending.returned", name(d)));
		changed();
		return true;
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, VendingMachineBlockEntity be) {
		be.tick((ServerLevel) level);
	}

	private void tick(ServerLevel level) {
		if (++restock >= RESTOCK_TICKS) {
			restock = 0;
			int low = -1;
			for (int i = 0; i < SLOTS; i++) if (stock[i] < MAX_STOCK && (low < 0 || stock[i] < stock[low])) low = i;
			if (low >= 0) {
				stock[low]++;
				changed();
			}
		}
		if (vendSlot < 0) return;
		long t = level.getGameTime() - vendStart;
		int s = vendSlot, row = s / 2;
		float sx = s % 2 == 0 ? 12.5f : 7.5f, sy = 23.5f - row * 7;
		if (stage == 0 && t >= WHIRR) {
			stage = 1;
			sound(DrinkSounds.WHIRR, sx, sy, 6, 0.7f, 1f);
		}
		if (stage == 1 && t >= land(s)) {
			stage = 2;
			sound(DrinkSounds.CLUNK, 10, 3, 2.5, 0.9f, 0.9f + level.getRandom().nextFloat() * 0.2f);
		}
		if (stage == 2 && t >= pop(s)) {
			stage = 3;
			popOut(level, Drink.of(s));
		}
		if (stage == 3 && t >= end(s)) {
			vendSlot = -1;
			stage = 0;
			buyer = null;
			changed();
		}
	}

	/** The drink out of the bin, toward whoever paid if he is near, else straight out of the front. */
	private void popOut(ServerLevel level, Drink d) {
		Direction front = getBlockState().getValue(VendingMachineBlock.FACING);
		Vec3 from = at(10, 3.5, -1.5);
		Player p = buyer == null ? null : level.getPlayerByUUID(buyer);
		Vec3 v = new Vec3(front.getStepX(), 0, front.getStepZ()).scale(0.16);
		if (p != null && p.distanceToSqr(from) < 64) {
			Vec3 to = p.position().subtract(from).multiply(1, 0, 1);
			double dist = to.length();
			if (dist > 0.3) v = to.normalize().scale(Math.min(0.32, 0.07 + dist * 0.09));
			WhatsNew.done(p, "toolkit.vending");
		}
		ItemEntity item = new ItemEntity(level, from.x, from.y, from.z, Drinks.stack(d), v.x, 0.22, v.z);
		item.setPickUpDelay(6);
		level.addFreshEntity(item);
		sound(DrinkSounds.THUD, 10, 3.5, 0, 0.9f, 1f);
	}

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		out.putIntArray("stock", stock.clone());
		out.putInt("selected", selected);
		out.putInt("vend_slot", vendSlot);
		out.putLong("vend_start", vendStart);
		out.putInt("stage", stage);
		out.putInt("press_slot", pressSlot);
		out.putLong("press_at", pressAt);
		out.putLong("refuse_at", refuseAt);
		out.putInt("restock", restock);
		if (buyer != null) out.store("buyer", UUIDUtil.CODEC, buyer);
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		in.getIntArray("stock").ifPresent(a -> {
			for (int i = 0; i < SLOTS; i++) stock[i] = i < a.length ? Math.max(0, Math.min(MAX_STOCK, a[i])) : MAX_STOCK;
		});
		selected = in.getIntOr("selected", -1);
		vendSlot = in.getIntOr("vend_slot", -1);
		vendStart = in.getLongOr("vend_start", 0);
		stage = in.getIntOr("stage", 0);
		pressSlot = in.getIntOr("press_slot", -1);
		pressAt = in.getLongOr("press_at", -100);
		refuseAt = in.getLongOr("refuse_at", -100);
		restock = in.getIntOr("restock", 0);
		buyer = in.read("buyer", UUIDUtil.CODEC).orElse(null);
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
