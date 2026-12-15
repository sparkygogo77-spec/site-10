package com.sparky.lanternring.client.modview;

import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🗺 MODVIEW: what the viewer shows. The thing in your hand, or what you look at: a mob or any other entity, an item lying on
 * the ground, or a block. Entities and dropped items are read live, so a mob keeps walking and a dropped ring keeps its charge.
 */
public record Subject(From from, Entity entity, ItemStack held, BlockPos pos, BlockState block) {
	public enum From {
		HAND, LOOK;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public enum Kind {
		ITEM, RING, GUN, BLOCK, MOB, THING;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How far the viewer looks for something: further than a hand reaches, so a mob across a field can be opened. */
	public static final double REACH = 48;

	public static Subject hand(ItemStack stack) {
		return new Subject(From.HAND, null, stack.copy(), null, null);
	}

	public static Subject of(Entity e) {
		return new Subject(From.LOOK, e, null, null, null);
	}

	public static Subject of(BlockPos pos, BlockState state) {
		return new Subject(From.LOOK, null, null, pos.immutable(), state);
	}

	/** The item it is, for an item in the hand or one lying on the ground; empty for the rest. */
	public ItemStack stack() {
		if (held != null) return held;
		if (entity instanceof ItemEntity item) return item.getItem();
		return ItemStack.EMPTY;
	}

	public Kind kind() {
		if (block != null) return Kind.BLOCK;
		if (entity instanceof LivingEntity) return Kind.MOB;
		ItemStack s = stack();
		if (!s.isEmpty()) {
			if (s.getItem() instanceof PowerRingItem) return Kind.RING;
			if (Guns.of(s) != null) return Kind.GUN;
			return Kind.ITEM;
		}
		return Kind.THING;
	}

	/** Whether it lies on the ground (a dropped item). */
	public boolean dropped() {
		return entity instanceof ItemEntity;
	}

	public Component name() {
		if (block != null) return block.getBlock().getName();
		if (entity != null && !(entity instanceof ItemEntity)) return entity.getDisplayName();
		return stack().getHoverName();
	}

	/** Whether it is the same thing as another (the same mob, block or item), so a fresh look does not reset the camera. */
	public boolean same(Subject o) {
		if (o == null || from != o.from) return false;
		if (entity != null || o.entity != null) return entity == o.entity;
		if (block != null || o.block != null) return pos != null && pos.equals(o.pos) && block == o.block;
		return ItemStack.isSameItem(held, o.held);
	}

	/** Every subject there is now: what you look at first, then what is in your hand. */
	public static List<Subject> around(Minecraft mc) {
		List<Subject> out = new ArrayList<>();
		Player p = mc.player;
		if (p == null || mc.level == null) return out;
		Subject look = looked(mc, p, 1f);
		if (look != null) out.add(look);
		ItemStack hand = p.getItemInHand(InteractionHand.MAIN_HAND);
		if (hand.isEmpty()) hand = p.getItemInHand(InteractionHand.OFF_HAND);
		if (!hand.isEmpty()) out.add(hand(hand));
		return out;
	}

	/** The nearest thing under the crosshair: an entity (dropped items too, which the game's own aim passes through) before a block behind it. */
	public static Subject looked(Minecraft mc, Player p, float partial) {
		Vec3 eye = p.getEyePosition(partial), dir = p.getViewVector(partial), end = eye.add(dir.scale(REACH));
		HitResult hit = p.pick(REACH, partial, false);
		double far = hit.getType() == HitResult.Type.MISS ? REACH * REACH : hit.getLocation().distanceToSqr(eye);
		Entity best = null;
		AABB around = new AABB(eye, end).inflate(1);
		for (Entity e : mc.level.getEntities(p, around, e -> !e.isSpectator() && e != p.getVehicle())) {
			// Dropped items are small: a little more room makes them easy to aim at.
			AABB box = e.getBoundingBox().inflate(e instanceof ItemEntity ? 0.25 : Math.max(0.1, e.getPickRadius()));
			if (box.contains(eye)) {
				best = e;
				far = 0;
				continue;
			}
			var at = box.clip(eye, end);
			if (at.isPresent() && at.get().distanceToSqr(eye) < far) {
				far = at.get().distanceToSqr(eye);
				best = e;
			}
		}
		if (best != null) return of(best);
		if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) {
			BlockState state = mc.level.getBlockState(b.getBlockPos());
			if (!state.isAir()) return of(b.getBlockPos(), state);
		}
		return null;
	}
}
