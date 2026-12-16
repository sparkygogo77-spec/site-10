package com.sparky.lanternring.test;

import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.chips.Chips;
import com.sparky.lanternring.chips.Chunk;
import com.sparky.lanternring.chips.FallingPiece;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.BlockKind;
import com.sparky.lanternring.wound.ChipGrid;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL: a pillar shot through at its base falls and lands as much stone as it was; what is still held stays; a big
 * cut throws chunks that break up; a blast at a pillar's foot brings the rest down; the Holes numbers are the server's and
 * both players are sent the same, and a friend who is not an operator changes nothing. Each test on its own ground.
 */
public class ChipFallServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** Open air of its own with a bedrock footing (what holds), chunks kept loaded; returns the footing's top middle. */
	private static synchronized BlockPos ground(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-31008 - 96 * made++, 200, -19008);
		for (int x = (o.getX() - 24) >> 4; x <= (o.getX() + 24) >> 4; x++) for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-8, -3, -8), o.offset(8, 10, 8))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-3, -1, -3), o.offset(3, -1, 3))) level.setBlock(p, Blocks.BEDROCK.defaultBlockState(), 2);
		return o;
	}

	/** Sixteenths of stone from y0 to y1 at x, z (whole blocks and cut ones). */
	private static int stone(ServerLevel level, BlockPos at, int up) {
		int n = 0;
		for (int y = 0; y <= up; y++) {
			BlockPos p = at.above(y);
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.STONE)) n += ChipGrid.CELLS;
			else if (level.getBlockEntity(p) instanceof CarvedBlockEntity c && c.real().is(Blocks.STONE)) n += c.grid().count();
		}
		return n;
	}

	/** Cuts a layer right through the block at pos, side to side, from y 0.25 to 0.75. */
	private static void sever(ServerLevel level, BlockPos pos) {
		for (double z = 0.1; z < 1; z += 0.2)
			BlockChips.cut(level, null, new Vec3(pos.getX() - 0.3, pos.getY() + 0.5, pos.getZ() + z), new Vec3(pos.getX() + 1.3, pos.getY() + 0.5, pos.getZ() + z), 0.26, 2);
	}

	private static int near(ServerLevel level, BlockPos o, Class<? extends net.minecraft.world.entity.Entity> kind) {
		return level.getEntitiesOfClass(kind, new AABB(o).inflate(8)).size();
	}

	@GameTest(maxTicks = 200)
	public void chipPillarShotAtBaseFalls(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int y = 0; y < 4; y++) level.setBlock(o.above(y), Blocks.STONE.defaultBlockState(), 2);
		sever(level, o);
		ChipGrid g = level.getBlockEntity(o) instanceof CarvedBlockEntity c ? c.grid() : null;
		check(h, g != null && g.pieces().size() == 2, "the base is not cut in two: " + (g == null ? "not cut" : g.pieces().size() + " pieces"));
		int before = stone(level, o, 5);
		int fell = Chips.settle(level);
		check(h, fell >= 4, "only " + fell + " pieces fell (the top of the base and three blocks should)");
		check(h, level.getBlockState(o.above(3)).isAir(), "the pillar's top is still up");
		// New entities are seen the tick after they are added.
		// The top of the base drops inside its own block at once; the three whole blocks are still in the air.
		h.runAfterDelay(2, () -> check(h, near(level, o, FallingPiece.class) >= 3, "no falling pieces to see: " + near(level, o, FallingPiece.class) + " near, column " + level.getBlockState(o).getBlock() + " " + level.getBlockState(o.above()).getBlock() + " " + level.getBlockState(o.above(2)).getBlock() + " " + level.getBlockState(o.above(3)).getBlock() + " all " + level.getEntities(com.sparky.lanternring.chips.Chips.FALLING_PIECE, e -> true).size()));
		h.runAfterDelay(80, () -> {
			check(h, near(level, o, FallingPiece.class) == 0, "pieces still falling after 4 s");
			int after = stone(level, o, 5);
			check(h, after == before, "stone lost or made in the fall: " + before + " sixteenths before, " + after + " after");
			// It came down half a block: the base is whole again and the top is a half block.
			check(h, level.getBlockState(o).is(Blocks.STONE) && level.getBlockState(o.above(2)).is(Blocks.STONE), "the pillar did not land solid: "
					+ level.getBlockState(o) + " / " + level.getBlockState(o.above(2)));
			// Nothing left hangs on nothing.
			for (int y = 0; y < 5; y++) Chips.mark(level, o.above(y));
			Chips.settle(level);
			check(h, stone(level, o, 5) == after && level.getBlockState(o.above(2)).is(Blocks.STONE), "what landed fell again");
			h.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void chipHeldStaysLooseFalls(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		// A beam out from a post: cut part way, it still holds.
		for (int y = 0; y < 3; y++) level.setBlock(o.above(y), Blocks.STONE.defaultBlockState(), 2);
		level.setBlock(o.offset(1, 2, 0), Blocks.OAK_PLANKS.defaultBlockState(), 2);
		level.setBlock(o.offset(2, 2, 0), Blocks.OAK_PLANKS.defaultBlockState(), 2);
		BlockChips.cut(level, null, Vec3.atCenterOf(o.offset(1, 2, 0)).add(0, 0, -1), Vec3.atCenterOf(o.offset(1, 2, 0)).add(0, 0, 1), 0.2, 2);
		// (Other tests share the level's marks, so this one looks at its own blocks, not the count.)
		Chips.settle(level);
		check(h, !level.getBlockState(o.offset(1, 2, 0)).isAir() && !level.getBlockState(o.offset(2, 2, 0)).isAir(), "a beam still held by its post fell");
		// A block floating by itself, cut: it falls onto the bedrock.
		BlockPos lone = o.offset(-2, 4, -2);
		level.setBlock(lone, Blocks.DIRT.defaultBlockState(), 2);
		BlockChips.cut(level, null, Vec3.atCenterOf(lone).add(0, 0, -1), Vec3.atCenterOf(lone).add(0, 0, 1), 0.15, 1);
		check(h, Chips.settle(level) >= 1, "a cut block hanging on nothing stayed up");
		h.runAfterDelay(60, () -> {
			check(h, level.getBlockState(lone).isAir(), "the lone block is still where it was");
			BlockState landed = level.getBlockState(lone.atY(o.getY()));
			check(h, !landed.isAir(), "the lone block did not land on the bedrock: " + landed);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void chipBigCutThrowsChunks(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 2);
		HitSettings.Holes holes = HitSettings.SERVER.holes;
		double stay = holes.get(HitSettings.Holes.STAY), many = holes.get(HitSettings.Holes.CHUNKS);
		try {
			holes.set(HitSettings.Holes.STAY, 0);
			holes.set(HitSettings.Holes.CHUNKS, 3);
			BlockChips.cut(level, null, Vec3.atCenterOf(o).add(0, 0.2, -1.2), Vec3.atCenterOf(o).add(0, 0.2, -0.1), 0.45, 4);
		} finally {
			holes.set(HitSettings.Holes.STAY, stay);
			holes.set(HitSettings.Holes.CHUNKS, many);
		}
		h.runAfterDelay(2, () -> check(h, near(level, o, Chunk.class) >= 1, "a big cut threw no chunks"));
		h.runAfterDelay(160, () -> {
			check(h, near(level, o, Chunk.class) == 0, "chunks set to lie 0 s did not break up when they landed");
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void chipBlastBringsPillarDown(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int y = 0; y < 7; y++) level.setBlock(o.above(y), Blocks.DIRT.defaultBlockState(), 2);
		level.explode(null, o.getX() + 1.6, o.getY() + 1.5, o.getZ() + 0.5, 2.5f, false, Level.ExplosionInteraction.TNT);
		// The blast broke the foot and bit what it did not break; the rest hangs on nothing and comes down.
		boolean bitten = false;
		for (int y = 0; y < 7; y++) bitten |= level.getBlockEntity(o.above(y)) instanceof CarvedBlockEntity;
		int fell = Chips.settle(level);
		check(h, fell >= 1 || bitten, "the blast neither bit the pillar nor brought it down");
		h.runAfterDelay(80, () -> {
			check(h, level.getBlockState(o.above(6)).isAir(), "the pillar's top is still up after a blast at its foot");
			check(h, near(level, o, FallingPiece.class) == 0, "pieces still falling after 4 s");
			h.succeed();
		});
	}

	/** The Holes numbers are the server's: both players are sent the same, the cut uses them, a friend changes nothing. */
	@GameTest(maxTicks = 20)
	public void chipHolesSameForBothPlayers(GameTestHelper h) {
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		HitSettings s = HitSettings.SERVER;
		String was = s.write();
		try {
			BlockChips.Size plain = BlockChips.size(Guns.byId("awm"), BlockKind.STONE, new HitSettings.Holes());
			if (!WoundNet.mayEdit(a)) {
				WoundNet.edit(a, new WoundNet.Edit("{\"holes\":{\"bore\":2.5}}", ""));
				check(h, s.holes.get(HitSettings.Holes.BORE) == 1, "a friend who is not an operator changed the bore");
			}
			s.merge("{\"holes\":{\"bore\":2,\"stone\":1.5,\"exit\":0.5,\"stay\":0,\"falls\":false}}");
			for (ServerPlayer p : new ServerPlayer[] {a, b}) {
				HitSettings client = new HitSettings();
				client.read(new WoundNet.Settings(s.write(), WoundNet.mayEdit(p)).json());
				check(h, client.holes.get(HitSettings.Holes.BORE) == 2 && client.holes.get(HitSettings.Holes.STONE) == 1.5 && client.holes.get(HitSettings.Holes.STAY) == 0
						&& !client.holes.falls, "a player was sent other hole numbers: " + client.holes.json());
			}
			BlockChips.Size now = BlockChips.size(Guns.byId("awm"), BlockKind.STONE);
			check(h, Math.abs(now.r() - plain.r() * 2) < 1e-9, "the bore slider did not widen the bore: " + plain.r() + " to " + now.r());
			check(h, Math.abs(now.crater() / now.r() - plain.crater() / plain.r() * 1.5) < 1e-9, "the stone crater slider did nothing");
			check(h, Math.abs(now.exit() / now.r() - plain.exit() / plain.r() * 0.5) < 1e-9, "the exit slider did nothing");
			s.merge("{\"holes\":{\"bore\":\"x\",\"chip\":99}}");
			check(h, s.holes.get(HitSettings.Holes.BORE) == 2 && s.holes.get(HitSettings.Holes.CHIP) == 2, "a broken or too big number got in: " + s.holes.json());
		} finally {
			s.read(was);
		}
		h.succeed();
	}
}
