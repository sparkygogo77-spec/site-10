package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.WhatsNew;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;

/**
 * 🪚 TOOLKIT (J, 16 Dec: "give me a chainsaw"; brief: "pull-start, idle and rev sounds, cuts trees fast (fells the whole tree with
 * a fall), cuts mobs with gore, fuel"). Use with the engine off pulls the cord: it may take a pull or three to catch. Running, it
 * idles on its own (burning a little fuel) and holding use revs it: the chain runs and whatever is in front of the bar is cut
 * ({@link ChainsawCut}). Sneak + use stops it, or fills it when the other hand holds a fuel can. Put away, it stops. Its state is
 * on the stack (synced to everyone, so the model's moving chain, the arm pose and the engine sound follow it on every client).
 */
public class ChainsawItem extends Item {
	public static final int OFF = 0, IDLE = 1, REV = 2, CUT_WOOD = 3, CUT_FLESH = 4, CUT_HARD = 5;
	/** A full tank: about five minutes idling, a minute and a quarter flat out. */
	public static final int TANK = 6000;
	private static final Map<UUID, Integer> PULLS = new HashMap<>();

	public ChainsawItem(Properties p) {
		super(p);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> PULLS.remove(h.player.getUUID()));
	}

	public static void clearPulls() {
		PULLS.clear();
	}

	public static int fuel(ItemStack s) {
		return s.getOrDefault(Toolkit.SAW_FUEL, 0);
	}

	public static int state(ItemStack s) {
		return s.getOrDefault(Toolkit.SAW_STATE, OFF);
	}

	public static boolean running(ItemStack s) {
		return state(s) != OFF;
	}

	/** Sets the engine state (and the model's running look: custom model data 0 off, 1 idle, 2 cutting). */
	public static void set(ItemStack s, int state) {
		if (state(s) == state) return;
		s.set(Toolkit.SAW_STATE, state);
		float look = state == OFF ? 0 : state == IDLE ? 1 : 2;
		s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(look), List.of(), List.of(), List.of()));
	}

	public static void burn(ItemStack s, int fuel) {
		s.set(Toolkit.SAW_FUEL, Math.max(0, fuel(s) - fuel));
	}

	@Override
	public InteractionResult use(Level level, Player p, InteractionHand hand) {
		ItemStack s = p.getItemInHand(hand);
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		ItemStack other = p.getOffhandItem();
		if (p.isShiftKeyDown() && other.getItem() instanceof FuelCanItem) {
			if (!level.isClientSide()) FuelCanItem.fill(p, s, other);
			return InteractionResult.SUCCESS;
		}
		if (!running(s)) {
			if (level instanceof ServerLevel sl && p instanceof ServerPlayer sp) pull(sl, sp, s);
			return InteractionResult.SUCCESS;
		}
		if (p.isShiftKeyDown()) {
			if (level instanceof ServerLevel sl) stop(sl, p, s, false);
			return InteractionResult.SUCCESS;
		}
		p.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	/** One pull of the cord: it catches on the first pull about half the time, nearly always by the third. */
	private static void pull(ServerLevel level, ServerPlayer p, ItemStack s) {
		int n = PULLS.merge(p.getUUID(), 1, Integer::sum);
		level.playSound(null, p.getX(), p.getEyeY() - 0.4, p.getZ(), ToolSounds.CHAINSAW_PULL, SoundSource.PLAYERS, 1f, 0.95f + level.getRandom().nextFloat() * 0.1f);
		ToolFx.send(p, ToolFx.SAW_PULL, 10, p.getEyePosition());
		p.getCooldowns().addCooldown(s, 9);
		if (fuel(s) <= 0) {
			level.playSound(null, p.getX(), p.getEyeY() - 0.4, p.getZ(), ToolSounds.CHAINSAW_SPUTTER, SoundSource.PLAYERS, 0.7f, 1.1f);
			p.sendOverlayMessage(Component.translatable("item.lanternring.chainsaw.empty"));
			return;
		}
		double chance = n == 1 ? 0.5 : n == 2 ? 0.75 : 1;
		if (level.getRandom().nextDouble() >= chance) return;
		PULLS.remove(p.getUUID());
		set(s, IDLE);
		level.playSound(null, p.getX(), p.getEyeY() - 0.4, p.getZ(), ToolSounds.CHAINSAW_START, SoundSource.PLAYERS, 1.2f, 1f);
		ToolFx.send(p, ToolFx.SAW_START, 26, p.getEyePosition());
		WhatsNew.done(p, "toolkit.chainsaw_start");
	}

	/** Stops the engine (quietly when it was only put away). */
	public static void stop(ServerLevel level, Entity by, ItemStack s, boolean dry) {
		if (!running(s)) return;
		set(s, OFF);
		level.playSound(null, by.getX(), by.getEyeY() - 0.4, by.getZ(), dry ? ToolSounds.CHAINSAW_SPUTTER : ToolSounds.CHAINSAW_STOP, SoundSource.PLAYERS, 1f, 1f);
	}

	@Override
	public int getUseDuration(ItemStack s, LivingEntity e) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack s) {
		return ItemUseAnimation.NONE;
	}

	@Override
	public void onUseTick(Level level, LivingEntity e, ItemStack s, int left) {
		if (!(level instanceof ServerLevel sl) || !(e instanceof ServerPlayer p)) return;
		if (!running(s)) {
			p.releaseUsingItem();
			return;
		}
		int state = ChainsawCut.tick(sl, p, s, 72000 - left);
		set(s, state);
		if ((72000 - left) % 10 == 0) burn(s, state == REV ? 25 : 40);
		if (fuel(s) <= 0) {
			stop(sl, p, s, true);
			p.releaseUsingItem();
		}
	}

	@Override
	public boolean releaseUsing(ItemStack s, Level level, LivingEntity e, int left) {
		if (!level.isClientSide() && running(s)) set(s, IDLE);
		return false;
	}

	@Override
	public void inventoryTick(ItemStack s, ServerLevel level, Entity e, EquipmentSlot slot) {
		if (!running(s)) return;
		boolean held = slot == EquipmentSlot.MAINHAND;
		if (!held) {
			stop(level, e, s, false);
			return;
		}
		boolean revving = e instanceof LivingEntity l && l.isUsingItem() && l.getUseItem() == s;
		if (!revving && state(s) != IDLE) set(s, IDLE);
		if (!revving && level.getGameTime() % 10 == 0) {
			burn(s, 10);
			if (fuel(s) <= 0) stop(level, e, s, true);
		}
	}

	@Override
	public boolean isBarVisible(ItemStack s) {
		return fuel(s) < TANK;
	}

	@Override
	public int getBarWidth(ItemStack s) {
		return Math.round(13f * fuel(s) / TANK);
	}

	@Override
	public int getBarColor(ItemStack s) {
		return Mth.hsvToRgb(0.08f, 0.9f, 1f);
	}

	/** Fuel and state changes every few ticks must not make the hand dip as if a new item came up. */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
		return false;
	}

	@Override
	public boolean allowContinuingBlockBreaking(Player player, ItemStack oldStack, ItemStack newStack) {
		return true;
	}

	/** How full, for the tooltip. */
	public static Component fuelLine(ItemStack s) {
		int pct = Math.round(100f * fuel(s) / TANK);
		return Component.translatable("item.lanternring.chainsaw.fuel", pct).withStyle(pct < 15 ? ChatFormatting.RED : ChatFormatting.GOLD);
	}
}
