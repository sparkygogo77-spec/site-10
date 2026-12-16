package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.Builds;
import com.sparky.lanternring.cities.Plot;
import com.sparky.lanternring.cities.Plot.Pen;
import com.sparky.lanternring.drinks.Drink;
import com.sparky.lanternring.drinks.Drinks;
import com.sparky.lanternring.drinks.VendingMachineBlock;
import com.sparky.lanternring.drinks.VendingMachineBlockEntity;
import com.sparky.lanternring.moon.life.MoonBase;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🥤 TOOLKIT drinks and vending, on the server: every drink gives its effects and leaves its own empty bottle; a machine
 * sells the picked drink for an emerald or a coin after its animation, takes the money once, its coil goes down, and a
 * second coin while it is busy is refused and kept; a second player gets the whole state; an empty refills a coil; breaking
 * either half takes both and drops one; towns and the moon base put whole machines.
 */
public class DrinksVendingServerTest {
	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal("DRINKS " + why));
	}

	/** A click on the machine's front at model pixels (x, y), the lower half at low. */
	private static BlockHitResult click(BlockPos low, Direction facing, float x, float y) {
		Vec3 p = VendingMachineBlock.toWorld(low, facing, x, y, 0);
		return new BlockHitResult(p, facing, y >= 16 ? low.above() : low, false);
	}

	private static BlockHitResult button(BlockPos low, Direction facing, int slot) {
		float[] b = VendingMachineBlock.BUTTONS[slot];
		return click(low, facing, b[0], b[1]);
	}

	/** A player in survival, standing before the machine (a mock player is in creative and would keep his coins). */
	private static ServerPlayer player(GameTestHelper h, BlockPos low, Direction facing) {
		ServerPlayer p = survivor(h);
		Vec3 at = VendingMachineBlock.toWorld(low, facing, 8, 0, -20);
		p.snapTo(at.x, at.y, at.z, facing.getOpposite().toYRot(), 0);
		return p;
	}

	private static ServerPlayer survivor(GameTestHelper h) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		return p;
	}

	/** Uses the machine where the click landed, as the game does (the half that was hit). */
	private static void use(GameTestHelper h, ServerPlayer p, BlockHitResult hit) {
		BlockState s = h.getLevel().getBlockState(hit.getBlockPos());
		check(h, s.is(Drinks.VENDING_MACHINE), "a click on the machine, not " + s);
		BlockPos low = VendingMachineBlock.lower(hit.getBlockPos(), s);
		float[] at = VendingMachineBlock.front(low, s.getValue(VendingMachineBlock.FACING), hit);
		var r = s.useItemOn(p.getMainHandItem(), h.getLevel(), p, InteractionHand.MAIN_HAND, hit);
		if (r instanceof net.minecraft.world.InteractionResult.TryEmptyHandInteraction) r = s.useWithoutItem(h.getLevel(), p, hit);
		check(h, r.consumesAction(), "the click is taken (at " + (at == null ? "off the front" : at[0] + ", " + at[1] + " = slot " + VendingMachineBlock.slotAt(at)) + "): " + r);
	}

	@GameTest
	public void drinks_give_effects_and_leave_their_bottle(GameTestHelper h) {
		ServerPlayer p = survivor(h);
		for (Drink d : Drink.values()) {
			p.removeAllEffects();
			ItemStack stack = Drinks.stack(d);
			p.setItemInHand(InteractionHand.MAIN_HAND, stack);
			check(h, stack.getItem().getUseDuration(stack, p) > 20, d.id + " drinks in more than a second");
			check(h, stack.getMaxStackSize() == 16, d.id + " stacks to 16");
			ItemStack left = stack.finishUsingItem(h.getLevel(), p);
			for (Drink.Effect e : d.effects) {
				MobEffectInstance got = p.getEffect(e.what());
				check(h, got != null, d.id + " gives " + e.what().getRegisteredName());
				check(h, got.getAmplifier() == e.amplifier() && got.getDuration() > e.ticks() - 5, d.id + " gives level " + e.amplifier() + " for " + e.ticks() + " ticks, got " + got);
			}
			check(h, left.is(Drinks.empty(d)) && left.getCount() == 1, d.id + " leaves its empty, left " + left);
		}
		h.succeed();
	}

	@GameTest(maxTicks = 200)
	public void vending_sells_the_picked_drink(GameTestHelper h) {
		BlockPos low = h.absolutePos(new BlockPos(3, 1, 4));
		Direction facing = Direction.NORTH;
		VendingMachineBlockEntity be = VendingMachineBlock.place(h.getLevel(), low, facing);
		check(h, be != null, "a placed machine has its block entity");
		ServerPlayer a = player(h, low, facing), b = player(h, low, facing);
		int slot = Drink.LONGNECK.ordinal();
		int before = be.stock(slot);
		// A paid button picks and pays in one.
		a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 3));
		use(h, a, button(low, facing, slot));
		check(h, be.selected() == slot, "the button picked slot " + slot + ", picked " + be.selected());
		check(h, be.busy() && be.vendSlot() == slot, "paying starts the sale");
		check(h, a.getMainHandItem().getCount() == 2, "one emerald taken, " + a.getMainHandItem().getCount() + " left");
		check(h, be.stock(slot) == before - 1, "the coil goes down by one");
		// A second player's coin while it is busy: refused and kept.
		b.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Drinks.COIN, 2));
		use(h, b, click(low, facing, 3, 12));
		check(h, b.getMainHandItem().getCount() == 2, "a coin while busy is kept, " + b.getMainHandItem().getCount() + " left");
		check(h, be.vendSlot() == slot, "the second coin does not change the sale");
		// The second player gets the whole state: what the client loads from the update packet.
		ClientboundBlockEntityDataPacket packet = (ClientboundBlockEntityDataPacket) be.getUpdatePacket();
		CompoundTag tag = packet.getTag();
		VendingMachineBlockEntity copy = new VendingMachineBlockEntity(low, be.getBlockState());
		copy.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), tag));
		check(h, copy.vendSlot() == slot && copy.vendStart() == be.vendStart() && copy.selected() == slot && copy.stock(slot) == be.stock(slot),
				"the update carries the sale: slot " + copy.vendSlot() + " start " + copy.vendStart());
		ServerLevel level = h.getLevel();
		int end = VendingMachineBlockEntity.end(slot);
		h.runAfterDelay(VendingMachineBlockEntity.pop(slot) - 3, () -> {
			List<ItemEntity> early = level.getEntitiesOfClass(ItemEntity.class, new AABB(low).inflate(4), e -> e.getItem().is(Drinks.drink(Drink.LONGNECK)));
			check(h, early.isEmpty(), "nothing comes out before the animation ends");
		});
		h.runAfterDelay(end + 2, () -> {
			List<ItemEntity> out = level.getEntitiesOfClass(ItemEntity.class, new AABB(low).inflate(4), e -> e.getItem().is(Drinks.drink(Drink.LONGNECK)));
			check(h, out.size() == 1, "one Longneck comes out, " + out.size());
			check(h, !be.busy(), "the machine is free again");
			// Now the second player can buy: pick the Fizz Can by its button, then pay with a coin anywhere.
			use(h, b, button(low, facing, Drink.FIZZ_CAN.ordinal()));
			check(h, be.vendSlot() == Drink.FIZZ_CAN.ordinal() && b.getMainHandItem().getCount() == 1, "the second player's coin buys a Fizz Can");
			h.succeed();
		});
	}

	@GameTest
	public void vending_refuses_without_a_pick_or_stock(GameTestHelper h) {
		BlockPos low = h.absolutePos(new BlockPos(3, 1, 4));
		Direction facing = Direction.EAST;
		VendingMachineBlockEntity be = VendingMachineBlock.place(h.getLevel(), low, facing);
		ServerPlayer a = player(h, low, facing);
		a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Drinks.COIN, 1));
		// Off the buttons with nothing picked: kept.
		use(h, a, click(low, facing, 3, 4));
		check(h, a.getMainHandItem().getCount() == 1 && !be.busy(), "no pick, no sale");
		// Sold out: picked but kept.
		be.setStock(Drink.GLOW_VIAL.ordinal(), 0);
		use(h, a, click(low, facing, 8, 17));
		check(h, be.selected() == Drink.GLOW_VIAL.ordinal(), "tapping the drink behind the glass picks it (turned machine), picked " + be.selected());
		check(h, a.getMainHandItem().getCount() == 1 && !be.busy(), "sold out keeps the coin");
		// An empty refills its coil by one.
		a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Drinks.empty(Drink.GLOW_VIAL), 1));
		use(h, a, click(low, facing, 3, 4));
		check(h, be.stock(Drink.GLOW_VIAL.ordinal()) == 1 && a.getMainHandItem().isEmpty(), "an empty refills its coil");
		h.succeed();
	}

	@GameTest(maxTicks = 40)
	public void vending_saves_and_breaks_whole(GameTestHelper h) {
		BlockPos low = h.absolutePos(new BlockPos(3, 1, 4));
		VendingMachineBlockEntity be = VendingMachineBlock.place(h.getLevel(), low, Direction.SOUTH);
		be.setStock(2, 1);
		be.feature(Drink.BULB_FLASK);
		CompoundTag tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
		VendingMachineBlockEntity copy = new VendingMachineBlockEntity(low, be.getBlockState());
		copy.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), tag));
		check(h, copy.stock(2) == 1 && copy.selected() == Drink.BULB_FLASK.ordinal(), "stock and pick are saved");
		BlockState top = h.getLevel().getBlockState(low.above());
		check(h, top.is(Drinks.VENDING_MACHINE) && top.getValue(VendingMachineBlock.HALF) == DoubleBlockHalf.UPPER, "an upper half");
		// Breaking the top takes the bottom; one machine drops.
		h.getLevel().destroyBlock(low.above(), true);
		h.runAfterDelay(2, () -> {
			check(h, h.getLevel().getBlockState(low).isAir() && h.getLevel().getBlockState(low.above()).isAir(), "both halves gone");
			List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(low).inflate(3), e -> e.getItem().is(Drinks.VENDING_MACHINE_ITEM));
			int n = drops.stream().mapToInt(e -> e.getItem().getCount()).sum();
			check(h, n == 1, "one machine drops, " + n);
			h.succeed();
		});
	}

	@GameTest
	public void towns_and_moon_base_put_whole_machines(GameTestHelper h) {
		// The town's well, drawn to a plot: a machine of two halves beside it, facing the street.
		Plot plot = new Plot();
		Builds.well(new Pen(plot, new Random(1), 0, 0, 0, 0), Builds.DARK);
		String lowId = plot.at(-2, 1, 2), highId = plot.at(-2, 2, 2);
		check(h, lowId != null && lowId.equals("lanternring:vending_machine[facing=west,half=lower]"), "the well's machine, lower: " + lowId);
		check(h, highId != null && highId.equals("lanternring:vending_machine[facing=west,half=upper]"), "the well's machine, upper: " + highId);
		// Turned plots turn the machine too, and the words make real blocks.
		Plot turned = new Plot();
		Builds.hall(new Pen(turned, new Random(1), 0, 0, 0, 1), Builds.DARK);
		long machines = turned.blocks.values().stream().filter(s -> s.startsWith("lanternring:vending_machine") && s.contains("half=lower")).count();
		check(h, machines == 2, "the market hall has two machines, " + machines);
		check(h, turned.blocks.values().stream().filter(s -> s.startsWith("lanternring:vending_machine")).allMatch(s -> s.contains("facing=east")), "turned a quarter, they face east");
		BlockState parsed = parse(h, lowId);
		check(h, parsed.is(Drinks.VENDING_MACHINE) && parsed.getValue(VendingMachineBlock.FACING) == Direction.WEST, "the town's words make a machine");
		// Shops: every other one has a machine at its door.
		Plot shops = new Plot();
		int with = 0;
		for (int i = 0; i < 4; i++) {
			Pen pen = new Pen(shops, new Random(i), i * 20, 0, 0, 0);
			Builds.house(pen, Builds.DARK, 9, 9, i % 4, "cleric");
			if ("lanternring:vending_machine[facing=north,half=lower]".equals(shops.at(i * 20 + 7, 1, -1))) with++;
		}
		check(h, with == 2, "two of four shops have a machine, " + with);
		// The moon base: the machine beside the workbench, with the Moon Canteen picked.
		BlockPos at = h.absolutePos(new BlockPos(4, 1, 4));
		MoonBase.vending(h.getLevel(), at);
		BlockState lo = h.getLevel().getBlockState(at), hi = h.getLevel().getBlockState(at.above());
		check(h, lo.is(Drinks.VENDING_MACHINE) && lo.getValue(VendingMachineBlock.HALF) == DoubleBlockHalf.LOWER, "the moon base's machine, lower");
		check(h, hi.is(Drinks.VENDING_MACHINE) && hi.getValue(VendingMachineBlock.HALF) == DoubleBlockHalf.UPPER, "the moon base's machine, upper");
		VendingMachineBlockEntity be = (VendingMachineBlockEntity) h.getLevel().getBlockEntity(at);
		check(h, be != null && be.selected() == Drink.MOON_CANTEEN.ordinal() && be.stock(Drink.MOON_CANTEEN.ordinal()) == VendingMachineBlockEntity.MAX_STOCK,
				"the moon base sells the Moon Canteen first");
		h.succeed();
	}

	private static BlockState parse(GameTestHelper h, String id) {
		try {
			return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, id, false).blockState();
		} catch (Exception e) {
			throw h.assertionException(Component.literal("DRINKS cannot read " + id + ": " + e.getMessage()));
		}
	}
}
