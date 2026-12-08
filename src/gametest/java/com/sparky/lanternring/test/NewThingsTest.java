package com.sparky.lanternring.test;

import com.sparky.lanternring.NewThings;
import com.sparky.lanternring.WhatsNew;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** New things on a server with no window: items given once and only where allowed; tasks tick by themselves. */
public class NewThingsTest {
	private static int count(ServerPlayer player, Item item) {
		int n = 0;
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
		return n;
	}

	private static NewThings.Thing thing(String id) {
		return NewThings.things().stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
	}

	private static boolean open(ServerPlayer player, String id) {
		return NewThings.open(player).stream().anyMatch(t -> t.id().equals(id));
	}

	@GameTest
	public void givenOnceAndOnlyWhereAllowed(GameTestHelper h) {
		for (NewThings.Thing t : NewThings.things()) {
			h.assertTrue(t.item() == null || NewThings.item(t) != null, "no such item: " + t.item());
			h.assertTrue(t.use() ? t.item() != null : t.done() != null && !t.done().isEmpty(), "nothing ticks " + t.id());
		}
		ServerPlayer player = h.makeMockServerPlayerInLevel();
		player.getInventory().clearContent();
		player.removeAttached(NewThings.STATE);
		Item shooter = NewThings.item(thing("web_shooter"));
		h.assertTrue(!NewThings.allowed(player), "a guest in someone else's world gets nothing by default");
		NewThings.join(player, NewThings.allowed(player));
		h.assertTrue(count(player, shooter) == 0, "given without the setting");
		NewThings.join(player, true);
		h.assertTrue(count(player, shooter) == 2, "two web-shooters: " + count(player, shooter));
		h.assertTrue(count(player, NewThings.item(thing("mammoth_egg"))) == 1, "the mammoth egg");
		NewThings.join(player, true);
		h.assertTrue(count(player, shooter) == 2, "given twice");
		player.getInventory().clearContent();
		NewThings.join(player, true);
		h.assertTrue(count(player, shooter) == 0, "given again after being put away");
		h.succeed();
	}

	@GameTest
	public void tasksTickByThemselves(GameTestHelper h) {
		ServerPlayer player = h.makeMockServerPlayerInLevel();
		player.removeAttached(NewThings.STATE);
		NewThings.join(player, true);
		h.assertTrue(open(player, "web_shooter") && open(player, "slide"), "tasks start open");
		WhatsNew.done(player, "web_shooter");
		h.assertTrue(!open(player, "web_shooter") && open(player, "slide"), "the swing ticks its own task only");
		NewThings.checkUses(player);
		h.assertTrue(open(player, "mammoth_egg"), "ticked before the egg was used");
		h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
		BlockPos floor = h.absolutePos(new BlockPos(1, 1, 1));
		ItemStack egg = new ItemStack(NewThings.item(thing("mammoth_egg")));
		player.setItemInHand(InteractionHand.MAIN_HAND, egg);
		player.snapTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 2.5, 180f, 30f);
		player.gameMode.useItemOn(player, h.getLevel(), egg, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false));
		NewThings.checkUses(player);
		h.assertTrue(!open(player, "mammoth_egg"), "using the egg did not tick its task");
		h.succeed();
	}
}
