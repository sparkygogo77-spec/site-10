package com.sparky.lanternring.moon.life;

import com.mojang.math.Transformation;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonPlaces.Kind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * The landing ground as a place: a paved round with lights about the beacon, a board that says who is here and what has been
 * found, a ring of flags with one for each player who has ever landed, a lit pad under each landing spot, and a small glass
 * house with beds and a chest to start from. It goes up once. Each part is left out where somebody has built already, and
 * nothing here is ever put back or cleared again: what players change stays changed.
 */
public final class MoonBase {
	static final String BOARD = "lanternring_moon_board", NAMES = "lanternring_moon_flag";
	private static final int ROUND = 8, FLAGS = 12;
	/** The house stands here from the beacon, and is this wide. */
	private static final int HOUSE_X = 28, HOUSE_Z = 4, HOUSE = 7;
	private static final int MAST_X = -22, MAST_Z = -14;
	/** Colours that tell apart against grey ground. */
	private static final DyeColor[] COLORS = {DyeColor.LIME, DyeColor.ORANGE, DyeColor.LIGHT_BLUE, DyeColor.RED, DyeColor.YELLOW, DyeColor.MAGENTA, DyeColor.CYAN, DyeColor.PINK,
			DyeColor.BLUE, DyeColor.GREEN, DyeColor.PURPLE, DyeColor.BROWN};

	private MoonBase() {
	}

	private static BlockState v(String name) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState();
	}

	static BlockPos ground(ServerLevel moon, int x, int z) {
		return MoonTrips.ground(moon, x, z);
	}

	/** Nobody is sent down onto the round, the house or the mast. dx, dz: from the middle of the landing ground. */
	public static boolean covers(int dx, int dz) {
		return Math.hypot(dx, dz) < FLAGS + 3 || Math.hypot(dx - HOUSE_X, dz - HOUSE_Z) < HOUSE + 3 || dx > 0 && dx < HOUSE_X && Math.abs(dz - HOUSE_Z * dx / HOUSE_X) < 4
				|| Math.hypot(dx - MAST_X, dz - MAST_Z) < 6;
	}

	// ---- going up ----

	/** Called when somebody is on the way and the ground is loaded: builds the base the first time, at the beacon. */
	public static void raise(ServerLevel moon, BlockPos beacon) {
		MoonLifeSave save = MoonLifeSave.get(moon.getServer());
		if (save.base.isPresent() && save.base.get().distManhattan(beacon) < 16) return;
		round(moon, beacon);
		board(moon, beacon);
		house(moon, beacon);
		mast(moon, beacon);
		save.base = Optional.of(beacon);
		save.setDirty();
		for (Map.Entry<UUID, MoonLifeSave.Crew> e : save.crew.entrySet()) flag(moon, save, beacon, e.getKey(), e.getValue());
		LanternRing.LOGGER.info("Moon base raised at {}", beacon);
	}

	/** Free: only the moon's own ground, air, and what the landing ground itself put there. */
	private static boolean free(BlockState s) {
		return s.isAir() || MoonBlocks.natural(s) || s.is(MoonBlocks.FLAG) || s.is(MoonBlocks.TRACK);
	}

	private static boolean free(ServerLevel moon, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) if (!free(moon.getBlockState(p))) return false;
		return true;
	}

	private static void put(ServerLevel moon, BlockPos at, BlockState s) {
		if (free(moon.getBlockState(at))) moon.setBlock(at, s, Block.UPDATE_CLIENTS);
	}

	/** Makes a column level: air over {@code y}, {@code top} at y - 1, filled below. Leaves built columns alone. */
	private static void lay(ServerLevel moon, int x, int y, int z, int high, BlockState top) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int h = y + high - 1; h >= y; h--) put(moon, p.set(x, h, z), Blocks.AIR.defaultBlockState());
		put(moon, p.set(x, y - 1, z), top);
		for (int h = y - 2; h > y - 8 && moon.getBlockState(p.set(x, h, z)).isAir(); h--) put(moon, p, MoonBlocks.ROCK.defaultBlockState());
	}

	/** Paved, lit, and with one launch pad in it, to try what it is like up here. */
	private static void round(ServerLevel moon, BlockPos mid) {
		int y = mid.getY();
		for (int x = -ROUND; x <= ROUND; x++) {
			for (int z = -ROUND; z <= ROUND; z++) {
				double d = Math.hypot(x, z);
				if (d > ROUND + 0.4 || Math.max(Math.abs(x), Math.abs(z)) <= 1) continue;
				boolean rim = d > ROUND - 0.7, line = (x == 0 || z == 0) && d > 2.5;
				lay(moon, mid.getX() + x, y, mid.getZ() + z, 4, x == 5 && z == 5 ? MoonGear.LAUNCH_PAD.defaultBlockState() : rim || line ? MoonBlocks.BRICKS.defaultBlockState() : MoonGear.TILES.defaultBlockState());
			}
		}
		for (int i = 0; i < 12; i++) {
			double a = i * Math.PI / 6 + Math.PI / 12;
			put(moon, mid.offset((int) Math.round(Math.cos(a) * (ROUND - 0.4)), 0, (int) Math.round(Math.sin(a) * (ROUND - 0.4))), MoonGear.PAD_LIGHT.defaultBlockState());
		}
	}

	private static BlockPos boardAt(BlockPos mid) {
		return mid.offset(0, 0, -ROUND - 3);
	}

	private static void board(ServerLevel moon, BlockPos mid) {
		BlockPos b = boardAt(mid);
		if (!free(moon, b.getX() - 6, b.getY(), b.getZ(), b.getX() + 6, b.getY() + 5, b.getZ())) return;
		BlockState dark = v("gray_concrete"), frame = MoonBlocks.BRICKS.defaultBlockState();
		for (int x = -6; x <= 6; x++) {
			for (int z = 0; z <= 2; z++) lay(moon, b.getX() + x, b.getY(), b.getZ() + z, 6, MoonGear.TILES.defaultBlockState());
			for (int y = 0; y <= 5; y++) put(moon, b.offset(x, y, 0), Math.abs(x) == 6 || y == 0 || y == 5 ? frame : x == 0 ? frame : dark);
		}
		for (int x = -6; x <= 6; x += 6) put(moon, b.offset(x, 6, 0), MoonGear.LAMP.defaultBlockState());
		text(moon, b.getX() - 2.5, b.getY() + 1.2, b.getZ() + 1.03, BOARD + "_here", 1.35f, Display.BillboardConstraints.FIXED);
		text(moon, b.getX() + 3.5, b.getY() + 1.2, b.getZ() + 1.03, BOARD + "_found", 1.35f, Display.BillboardConstraints.FIXED);
	}

	/** A piece of hanging text, known again by its tag. */
	private static Display.TextDisplay text(ServerLevel moon, double x, double y, double z, String tag, float size, Display.BillboardConstraints turn) {
		Display.TextDisplay t = EntityTypes.TEXT_DISPLAY.create(moon, EntitySpawnReason.TRIGGERED);
		if (t == null) return null;
		t.snapTo(x, y, z, 0, 0);
		t.addTag(tag);
		t.setLineWidth(400);
		t.setBackgroundColor(0);
		t.setBillboardConstraints(turn);
		t.setBrightnessOverride(Brightness.FULL_BRIGHT);
		t.setTransformation(new Transformation(null, null, new Vector3f(size, size, size), null));
		moon.addFreshEntity(t);
		return t;
	}

	private static void house(ServerLevel moon, BlockPos mid) {
		int cx = mid.getX() + HOUSE_X, cz = mid.getZ() + HOUSE_Z, y = ground(moon, cx, cz).getY();
		if (!free(moon, cx - HOUSE, y, cz - HOUSE, cx + HOUSE, y + HOUSE, cz + HOUSE)) return;
		BlockState rib = MoonBlocks.BRICKS.defaultBlockState(), glass = MoonGear.GLASS.defaultBlockState();
		for (int x = -HOUSE; x <= HOUSE; x++) {
			for (int z = -HOUSE; z <= HOUSE; z++) {
				double flat = Math.hypot(x, z);
				if (flat > HOUSE + 0.3) continue;
				lay(moon, cx + x, y, cz + z, HOUSE + 1, flat > HOUSE - 1 ? rib : (x + z & 1) == 0 ? MoonGear.TILES.defaultBlockState() : rib);
				for (int h = 0; h <= HOUSE; h++) {
					double d = Math.sqrt(x * x + z * z + h * h);
					if (d > HOUSE + 0.3 || d <= HOUSE - 0.75) continue;
					boolean beam = x == 0 || z == 0 || Math.abs(Math.abs(x) - Math.abs(z)) == 0 || h == 0;
					put(moon, new BlockPos(cx + x, y + h, cz + z), beam ? rib : glass);
				}
			}
		}
		// The doorway looks back at the beacon: a short porch with a door of light.
		for (int x = -HOUSE - 2; x <= -HOUSE + 1; x++) {
			for (int z = -2; z <= 2; z++) {
				lay(moon, cx + x, y, cz + z, 0, MoonGear.TILES.defaultBlockState());
				for (int h = 0; h <= 3; h++) {
					boolean wall = Math.abs(z) == 2 || h == 3;
					BlockPos p = new BlockPos(cx + x, y + h, cz + z);
					if (free(moon.getBlockState(p)) || ours(moon.getBlockState(p))) {
						moon.setBlock(p, wall ? rib : x == -HOUSE - 1 ? MoonGear.LIGHT_DOOR.defaultBlockState().setValue(MoonFixtures.LightDoor.AXIS, Direction.Axis.X) : Blocks.AIR.defaultBlockState(),
								Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		BlockPos in = new BlockPos(cx, y, cz);
		put(moon, in.above(HOUSE - 1), MoonGear.LAMP.defaultBlockState());
		for (int s = -1; s <= 1; s += 2) {
			BlockState bed = v(s < 0 ? "lime_bed" : "light_blue_bed").setValue(BedBlock.FACING, Direction.EAST);
			put(moon, in.offset(3, 0, s * 3), bed.setValue(BedBlock.PART, BedPart.FOOT));
			put(moon, in.offset(4, 0, s * 3), bed.setValue(BedBlock.PART, BedPart.HEAD));
		}
		put(moon, in.offset(-1, 0, 5), Blocks.CRAFTING_TABLE.defaultBlockState());
		put(moon, in.offset(0, 0, 5), v("furnace"));
		put(moon, in.offset(1, 0, 5), v("smithing_table"));
		vending(moon, in.offset(2, 0, 5));
		put(moon, in.offset(-1, 0, -5), v("potted_azalea_bush"));
		put(moon, in.offset(1, 0, -5), v("potted_cactus"));
		BlockPos chest = in.offset(0, 0, -5);
		put(moon, chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
		if (moon.getBlockEntity(chest) instanceof RandomizableContainerBlockEntity box) {
			box.setLootTable(MoonPlaces.loot("moon_start"));
			box.setLootTableSeed(1);
		}
		// The way there from the round, lit.
		int from = ROUND + 1, to = HOUSE_X - HOUSE - 3;
		for (int x = from; x <= to; x++) {
			int z = (int) Math.round(HOUSE_Z * x / (double) HOUSE_X);
			for (int o = -1; o <= 1; o++) {
				BlockPos g = ground(moon, mid.getX() + x, mid.getZ() + z + o);
				put(moon, g.below(), o == 0 ? MoonGear.TILES.defaultBlockState() : MoonBlocks.BRICKS.defaultBlockState());
				put(moon, g, Blocks.AIR.defaultBlockState());
			}
			if (x % 5 == 0) for (int o = -2; o <= 2; o += 4) put(moon, ground(moon, mid.getX() + x, mid.getZ() + z + o), MoonGear.PAD_LIGHT.defaultBlockState());
		}
	}

	/** 🥤 TOOLKIT: a vending machine beside the workbench, facing into the room, with the Moon Canteen picked first and its coil full. */
	public static void vending(ServerLevel moon, BlockPos at) {
		if (!free(moon.getBlockState(at)) || !free(moon.getBlockState(at.above()))) return;
		com.sparky.lanternring.drinks.VendingMachineBlockEntity be = com.sparky.lanternring.drinks.VendingMachineBlock.place(moon, at, Direction.NORTH);
		if (be != null) be.feature(com.sparky.lanternring.drinks.Drink.MOON_CANTEEN);
	}

	private static boolean ours(BlockState s) {
		return s.is(MoonBlocks.BRICKS) || s.is(MoonGear.GLASS) || s.is(MoonGear.TILES);
	}

	/** A girder mast with a dish turned to the earth and a lamp on top, seen from far off. */
	private static void mast(ServerLevel moon, BlockPos mid) {
		int cx = mid.getX() + MAST_X, cz = mid.getZ() + MAST_Z;
		BlockPos at = ground(moon, cx, cz);
		if (!free(moon, cx - 3, at.getY(), cz - 4, cx + 3, at.getY() + 17, cz + 2)) return;
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) + Math.abs(z) < 4) lay(moon, cx + x, at.getY(), cz + z, 2, MoonGear.TILES.defaultBlockState());
		for (int y = 0; y < 15; y++) put(moon, at.above(y), MoonGear.GIRDER.defaultBlockState());
		put(moon, at.above(15), MoonGear.LAMP.defaultBlockState());
		for (int x = -3; x <= 3; x++) {
			for (int y = -3; y <= 3; y++) {
				double d = Math.hypot(x, y);
				if (d > 3.3) continue;
				put(moon, at.offset(x, 11 + y, d > 2.4 ? -3 : d > 1 ? -2 : -1), d > 2.4 ? v("quartz_block") : MoonGear.GLASS.defaultBlockState());
			}
		}
		put(moon, at.offset(0, 11, -2), MoonGear.GIRDER.defaultBlockState());
		put(moon, at.offset(0, 11, -3), MoonGear.GIRDER.defaultBlockState());
		put(moon, at.offset(0, 11, -4), MoonGear.PAD_LIGHT.defaultBlockState());
	}

	// ---- who has landed ----

	static MoonLifeSave.Crew join(MoonLifeSave save, ServerPlayer p) {
		MoonLifeSave.Crew c = save.crew.get(p.getUUID());
		if (c == null) {
			int n = save.crew.size();
			c = new MoonLifeSave.Crew(p.getPlainTextName(), COLORS[n % COLORS.length].getId(), n, 0, p.level().getGameTime() / 72000 + 1, List.of(), Optional.empty());
			save.crew.put(p.getUUID(), c);
			save.setDirty();
		}
		if (!c.name.equals(p.getPlainTextName())) {
			c.name = p.getPlainTextName();
			save.setDirty();
		}
		return c;
	}

	/** Somebody came down: their pad under them, their flag in the ring. */
	public static void landed(ServerPlayer p, BlockPos spot) {
		ServerLevel moon = p.level();
		if (!MoonWorld.is(moon)) return;
		MoonLifeSave save = MoonLifeSave.get(moon.getServer());
		MoonLifeSave.Crew me = join(save, p);
		me.landings++;
		save.setDirty();
		if (me.pad.isEmpty() || me.pad.get().distManhattan(spot) > 3) {
			if (pad(moon, spot)) me.pad = Optional.of(spot);
		}
		save.base.ifPresent(b -> flag(moon, save, b, p.getUUID(), me));
		WhatsNew.done(p, "moon.base");
	}

	/** Five by five, level, its corners lit: only on the moon's own ground. He stands on its middle. */
	private static boolean pad(ServerLevel moon, BlockPos spot) {
		if (!MoonBlocks.natural(moon.getBlockState(spot.below()))) return false;
		if (!free(moon, spot.getX() - 2, spot.getY(), spot.getZ() - 2, spot.getX() + 2, spot.getY() + 3, spot.getZ() + 2)) return false;
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				lay(moon, spot.getX() + x, spot.getY(), spot.getZ() + z, 4, corner ? MoonBlocks.BRICKS.defaultBlockState()
						: Math.max(Math.abs(x), Math.abs(z)) == 2 ? MoonGear.TILES.defaultBlockState() : MoonGear.PAD.defaultBlockState());
				if (corner) put(moon, spot.offset(x, 0, z), MoonGear.PAD_LIGHT.defaultBlockState());
			}
		}
		return true;
	}

	/** Their flag, once; and the words over it, every time. */
	private static void flag(ServerLevel moon, MoonLifeSave save, BlockPos mid, UUID id, MoonLifeSave.Crew c) {
		// The board and the way to the house have the north and the east; the flags go round the rest, a second ring outside it.
		int ring = c.flag / 18, i = c.flag % 18;
		double a = Math.PI * 0.16 + i * Math.PI * 1.22 / 17 + ring * 0.12;
		double r = FLAGS + ring * 3;
		int x = mid.getX() + (int) Math.round(Math.cos(a) * r), z = mid.getZ() + (int) Math.round(Math.sin(a) * r);
		if (moon.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return;
		String tag = NAMES + "_" + id;
		List<Display.TextDisplay> had = moon.getEntitiesOfClass(Display.TextDisplay.class, new AABB(mid).inflate(60, 60, 60), t -> t.entityTags().contains(tag));
		Display.TextDisplay t = had.isEmpty() ? null : had.getFirst();
		if (t == null && c.landings <= 1) {
			BlockPos g = ground(moon, x, z);
			if (!free(moon.getBlockState(g)) || !free(moon.getBlockState(g.above()))) return;
			put(moon, g.below(), MoonGear.TILES.defaultBlockState());
			put(moon, g, MoonGear.CREW_FLAG.defaultBlockState().setValue(MoonFixtures.CrewFlag.COLOR, DyeColor.byId(c.color)));
			t = text(moon, x + 0.5, g.getY() + 2.2, z + 0.5, tag, 0.7f, Display.BillboardConstraints.CENTER);
		}
		if (t == null) return;
		MutableComponent words = Component.literal(c.name).withColor(DyeColor.byId(c.color).getTextColor());
		words.append(Component.literal("\nsince moon day " + c.day + "\n" + c.landings + (c.landings == 1 ? " landing" : " landings")).withStyle(ChatFormatting.GRAY));
		t.setText(words);
	}

	// ---- the board ----

	/** Writes the board again, every second while somebody is near enough to read it. */
	static void tick(MinecraftServer server, ServerLevel moon) {
		MoonLifeSave save = MoonLifeSave.get(server);
		if (save.base.isEmpty()) return;
		BlockPos b = boardAt(save.base.get());
		if (moon.getNearestPlayer(b.getX(), b.getY(), b.getZ(), 70, false) == null || moon.getChunkSource().getChunkNow(b.getX() >> 4, b.getZ() >> 4) == null) return;
		for (Display.TextDisplay t : moon.getEntitiesOfClass(Display.TextDisplay.class, new AABB(b).inflate(8))) {
			if (t.entityTags().contains(BOARD + "_here")) t.setText(here(server, save, b));
			else if (t.entityTags().contains(BOARD + "_found")) t.setText(foundList(save));
		}
	}

	/** Who is here, who is on the way, who is home. */
	static Component here(MinecraftServer server, MoonLifeSave save, BlockPos from) {
		MutableComponent out = Component.literal("WHO IS HERE").withStyle(ChatFormatting.AQUA);
		List<MutableComponent> up = new ArrayList<>(), away = new ArrayList<>();
		for (Map.Entry<UUID, MoonLifeSave.Crew> e : save.crew.entrySet()) {
			MoonLifeSave.Crew c = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			MutableComponent dot = Component.literal("\n■ ").withColor(DyeColor.byId(c.color).getTextColor()).append(Component.literal(c.name + "  ").withStyle(ChatFormatting.WHITE));
			if (p == null) away.add(dot.append(Component.literal("away").withStyle(ChatFormatting.DARK_GRAY)));
			else if (MoonTrips.travelling(p)) up.add(dot.append(Component.literal("in flight").withStyle(ChatFormatting.YELLOW)));
			else if (MoonWorld.is(p.level())) up.add(dot.append(Component.literal(where(p, from)).withStyle(ChatFormatting.GREEN)));
			else away.add(dot.append(Component.literal("on earth").withStyle(ChatFormatting.GRAY)));
		}
		up.addAll(away);
		for (int i = 0; i < Math.min(9, up.size()); i++) out.append(up.get(i));
		if (up.size() > 9) out.append(Component.literal("\nand " + (up.size() - 9) + " more").withStyle(ChatFormatting.GRAY));
		for (int i = up.size(); i < 9; i++) out.append("\n");
		return out;
	}

	private static String where(ServerPlayer p, BlockPos from) {
		double dx = p.getX() - from.getX(), dz = p.getZ() - from.getZ(), d = Math.hypot(dx, dz);
		return d < 40 ? "here" : Math.round(d) + " blocks " + toward(dx, dz);
	}

	static String toward(double dx, double dz) {
		String[] names = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		return names[(int) Math.floorMod(Math.round(Math.atan2(dz, dx) / (Math.PI / 4)), 8)];
	}

	private static Component foundList(MoonLifeSave save) {
		MutableComponent out = Component.literal("WHAT WE FOUND").withStyle(ChatFormatting.AQUA);
		Set<String> all = new HashSet<>(save.foundByAll());
		for (Kind k : Kind.values()) {
			long n = all.stream().filter(f -> f.startsWith(k.name().toLowerCase(java.util.Locale.ROOT) + " ")).count();
			out.append(Component.literal("\n" + (k == Kind.TEMPLE ? "The temple" : k.title) + "  ").withStyle(n > 0 ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY));
			out.append(Component.literal(k.single() ? n > 0 ? "found" : "?" : n > 0 ? String.valueOf(n) : "?").withStyle(n > 0 ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
		}
		return out.append("\n");
	}

	/** For the settings: the middle the spots are counted from. */
	static BlockPos middle() {
		return BlockPos.containing(MoonSettings.GROUND_X.get(), 0, MoonSettings.GROUND_Z.get());
	}
}
