package com.sparky.lanternring.testview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * TESTVIEW part 2: J watches a test in the world he is in, with his shaders, no second game and no restart.
 * {@code /lrtest <name>} builds the test's scene a few blocks in front of him, plays the steps on a stand-in, shows the
 * tick and the result on screen and writes it where the lanes read it. F7 (freeze) stops the test on the same tick;
 * {@code /lrtest step} moves world and test on one tick at a time. Tests come from {@code data/<ns>/livetests/*.json}
 * and come again with {@code /reload}. The blocks the scene covered come back with {@code /lrtest clear}.
 */
public final class LiveTests {
	/** How far in front of J the scene's near edge goes. */
	public static final int AHEAD = 6;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Map<String, TestScript> SCRIPTS = new TreeMap<>();
	private static final List<String> PROBLEMS = new ArrayList<>();
	private static Session session;

	/** What the client panel and the markup read in a singleplayer game (same JVM): the test on screen and its tick. */
	public static volatile String showing = "";
	public static volatile int showingTick;

	private LiveTests() {
	}

	/** One run in the world: the scene, what was there before, the bodies, the clock. */
	static final class Session implements ScriptRunner.Stage {
		final MinecraftServer server;
		final ServerLevel level;
		final BlockPos corner;
		final TestScript script;
		final UUID watcher;
		final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
		final List<Entity> made = new ArrayList<>();
		final TickStepper clock;
		FakePlayer body;
		Mannequin look;
		ScriptRunner runner;
		boolean told;

		Session(ServerPlayer by, TestScript script) {
			this.server = by.level().getServer();
			this.level = by.level();
			this.script = script;
			this.watcher = by.getUUID();
			this.clock = new TickStepper(script.ticks);
			// In front of him along the way he faces (rounded to x or z), floor at his feet's block minus one.
			double r = Math.toRadians(by.getYRot());
			int dx = (int) Math.round(-Math.sin(r)), dz = (int) Math.round(Math.cos(r));
			int[] size = script.size();
			BlockPos feet = by.blockPosition();
			int x = feet.getX() + dx * AHEAD - (dx < 0 ? size[0] - 1 : 0) - (dx == 0 ? size[0] / 2 : 0);
			int z = feet.getZ() + dz * AHEAD - (dz < 0 ? size[2] - 1 : 0) - (dz == 0 ? size[2] / 2 : 0);
			this.corner = new BlockPos(x, feet.getY() - 1, z);
		}

		@Override
		public ServerLevel level() {
			return level;
		}

		@Override
		public Vec3 abs(Vec3 rel) {
			return rel.add(corner.getX(), corner.getY(), corner.getZ());
		}

		@Override
		public Vec3 rel(Vec3 abs) {
			return abs.subtract(corner.getX(), corner.getY(), corner.getZ());
		}

		@Override
		public ServerPlayer standIn() {
			return body;
		}

		@Override
		public void made(Entity e) {
			made.add(e);
		}

		/** Clears the scene's space (keeping what was there), then builds it fresh. */
		boolean start() {
			int[] size = script.size();
			for (int x = 0; x < size[0]; x++) for (int y = 0; y < size[1] + 2; y++) for (int z = 0; z < size[2]; z++) {
				BlockPos b = corner.offset(x, y, z);
				before.put(b, level.getBlockState(b));
				level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
			}
			body = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes(("lrtest:" + script.name).getBytes(StandardCharsets.UTF_8)), "Stand-in"));
			body.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			body.setHealth(body.getMaxHealth());
			runner = new ScriptRunner(script, this);
			boolean ok = runner.build();
			look = net.minecraft.world.entity.EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
			if (look != null) {
				look.setNoGravity(true);
				look.setCustomName(Component.literal("Stand-in: " + script.title));
				look.setCustomNameVisible(true);
				mirror();
				level.addFreshEntity(look);
				made.add(look);
			}
			return ok;
		}

		/** The mannequin shows where the stand-in is and what it holds. */
		void mirror() {
			if (look == null || body == null) return;
			look.snapTo(body.getX(), body.getY(), body.getZ(), body.getYRot(), body.getXRot());
			look.setYHeadRot(body.getYHeadRot());
			look.setYBodyRot(body.getYRot());
			look.setItemSlot(EquipmentSlot.MAINHAND, body.getMainHandItem().copy());
		}

		void clear() {
			if (body != null) com.sparky.lanternring.web.WebGrab.letGo(body, 0, false);
			for (Entity e : made) if (!e.isRemoved()) e.discard();
			made.clear();
			for (Map.Entry<BlockPos, BlockState> e : before.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
			before.clear();
		}

		ServerPlayer watcher() {
			return server.getPlayerList().getPlayer(watcher);
		}
	}

	public static void register() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(LanternRing.id("livetests"), (ResourceManagerReloadListener) LiveTests::reload);
		ServerTickEvents.END_SERVER_TICK.register(LiveTests::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("lrtest")
					.executes(c -> list(c.getSource()))
					.then(Commands.literal("list").executes(c -> list(c.getSource())))
					.then(Commands.literal("pause").executes(c -> pause(c.getSource())))
					.then(Commands.literal("resume").executes(c -> resume(c.getSource())))
					.then(Commands.literal("step").executes(c -> step(c.getSource(), 1))
							.then(Commands.argument("ticks", IntegerArgumentType.integer(1, 200)).executes(c -> step(c.getSource(), IntegerArgumentType.getInteger(c, "ticks")))))
					.then(Commands.literal("again").executes(c -> again(c.getSource())))
					.then(Commands.literal("cam").executes(c -> cam(c.getSource())))
					.then(Commands.literal("clear").executes(c -> clear(c.getSource())))
					.then(Commands.argument("name", StringArgumentType.word())
							.suggests((c, b) -> {
								for (String n : SCRIPTS.keySet()) if (n.startsWith(b.getRemaining())) b.suggest(n);
								return b.buildFuture();
							})
							.executes(LiveTests::run));
			dispatcher.register(root);
		});
	}

	/** Reads every {@code livetests/*.json}; a bad file is named in /lrtest list, the rest still load. */
	static void reload(ResourceManager manager) {
		SCRIPTS.clear();
		PROBLEMS.clear();
		Map<Identifier, Resource> found = manager.listResources("livetests", id -> id.getPath().endsWith(".json"));
		for (Map.Entry<Identifier, Resource> e : found.entrySet()) {
			String path = e.getKey().getPath();
			String name = path.substring(path.lastIndexOf('/') + 1, path.length() - ".json".length());
			try (Reader r = e.getValue().openAsReader()) {
				StringBuilder sb = new StringBuilder();
				char[] buf = new char[4096];
				for (int n; (n = r.read(buf)) > 0; ) sb.append(buf, 0, n);
				SCRIPTS.put(name, TestScript.parse(name, sb.toString()));
			} catch (Exception ex) {
				PROBLEMS.add(name + ": " + ex.getMessage());
				LanternRing.LOGGER.warn("Live test {} not read: {}", e.getKey(), ex.toString());
			}
		}
		LanternRing.LOGGER.info("Live tests: {} read, {} with problems", SCRIPTS.size(), PROBLEMS.size());
	}

	/** A test from the mod jar by name, for the gametests (they run before any /reload a player would do). */
	public static TestScript fromJar(String name) {
		String at = "/data/lanternring/livetests/" + name + ".json";
		try (InputStream in = LiveTests.class.getResourceAsStream(at)) {
			if (in == null) throw new IllegalArgumentException("no test file " + at);
			return TestScript.parse(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (java.io.IOException e) {
			throw new IllegalArgumentException(at + ": " + e.getMessage());
		}
	}

	public static Map<String, TestScript> scripts() {
		return SCRIPTS;
	}

	private static int list(CommandSourceStack src) {
		if (SCRIPTS.isEmpty()) src.sendSystemMessage(Component.literal("No live tests loaded. They live in data/<namespace>/livetests/*.json; /reload reads them again."));
		for (TestScript s : SCRIPTS.values()) {
			MutableComponent line = Component.literal("[Watch] ").withStyle(st -> st.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent.RunCommand("/lrtest " + s.name)));
			src.sendSystemMessage(line.append(Component.literal(s.name + " - " + s.title + (s.lane.isEmpty() ? "" : " (" + s.lane + ")")).withStyle(ChatFormatting.WHITE)));
		}
		for (String p : PROBLEMS) src.sendSystemMessage(Component.literal("Not read: " + p).withStyle(ChatFormatting.RED));
		return SCRIPTS.size();
	}

	private static int run(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer by = c.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(c, "name");
		TestScript s = SCRIPTS.get(name);
		if (s == null) {
			c.getSource().sendFailure(Component.literal("No live test called " + name + ". /lrtest list shows them."));
			return 0;
		}
		return start(by, s) ? 1 : 0;
	}

	/** Starts {@code s} in front of {@code by}, clearing any test still standing. */
	public static boolean start(ServerPlayer by, TestScript s) {
		if (session != null) session.clear();
		session = new Session(by, s);
		boolean ok = session.start();
		showing = s.name;
		showingTick = 0;
		by.sendSystemMessage(Component.literal("Watching " + s.title + ". F7 freezes it, /lrtest step moves one tick, ")
				.append(Component.literal("[camera]").withStyle(st -> st.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand("/lrtest cam"))))
				.append(Component.literal(" "))
				.append(Component.literal("[again]").withStyle(st -> st.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand("/lrtest again"))))
				.append(Component.literal(" "))
				.append(Component.literal("[clear]").withStyle(st -> st.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand("/lrtest clear")))));
		if (!ok) finish(session);
		return ok;
	}

	private static Session need(CommandSourceStack src) {
		if (session == null) src.sendFailure(Component.literal("No test running. /lrtest list"));
		return session;
	}

	/** Pause: freezes the world when it can (singleplayer), so mobs and the test stop together; else the test alone. */
	private static int pause(CommandSourceStack src) {
		Session s = need(src);
		if (s == null) return 0;
		s.server.tickRateManager().setFrozen(true);
		src.sendSystemMessage(Component.literal("Frozen at " + s.clock.label()));
		return 1;
	}

	private static int resume(CommandSourceStack src) {
		Session s = need(src);
		if (s == null) return 0;
		s.server.tickRateManager().setFrozen(false);
		s.clock.resume();
		return 1;
	}

	/** One (or n) ticks: the world steps if it is frozen, so the test and everything in it move on together. */
	private static int step(CommandSourceStack src, int n) {
		Session s = need(src);
		if (s == null) return 0;
		if (!s.server.tickRateManager().isFrozen()) s.server.tickRateManager().setFrozen(true);
		s.server.tickRateManager().stepGameIfPaused(n);
		return 1;
	}

	private static int again(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Session s = need(src);
		if (s == null) return 0;
		TestScript fresh = SCRIPTS.getOrDefault(s.script.name, s.script);
		ServerPlayer by = src.getPlayerOrException();
		s.clear();
		session = null;
		return start(by, fresh) ? 1 : 0;
	}

	/** Puts J at the test's camera spot, looking at it (he can still fly away with F7's free camera). */
	private static int cam(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Session s = need(src);
		if (s == null) return 0;
		ServerPlayer p = src.getPlayerOrException();
		double[] a = s.script.camera != null ? s.script.camera.at() : new double[] {-3, 4, -3};
		int[] size = s.script.size();
		double[] l = s.script.camera != null ? s.script.camera.look() : new double[] {size[0] / 2.0, 1, size[2] / 2.0};
		Vec3 at = s.abs(new Vec3(a[0], a[1], a[2])), look = s.abs(new Vec3(l[0], l[1], l[2]));
		Vec3 d = look.subtract(at);
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(s.level, at.x, at.y, at.z, java.util.Set.of(), yaw, pitch, true);
		return 1;
	}

	private static int clear(CommandSourceStack src) {
		Session s = need(src);
		if (s == null) return 0;
		s.clear();
		session = null;
		showing = "";
		src.sendSystemMessage(Component.literal("Test cleared; the blocks it covered are back."));
		return 1;
	}

	private static void tick(MinecraftServer server) {
		Session s = session;
		if (s == null || s.server != server) return;
		boolean runs = server.tickRateManager().runsNormally();
		if (!s.runner.finished() && s.clock.advance(runs)) {
			s.runner.tick(s.clock.tick());
			showingTick = s.clock.tick();
		}
		s.mirror();
		ServerPlayer w = s.watcher();
		if (w != null && !s.told) {
			String state = s.runner.finished() ? (s.runner.passed() ? "PASS" : "FAIL") : runs ? "" : "frozen";
			w.sendOverlayMessage(Component.literal("\uD83C\uDFA5 " + s.script.name + "  " + s.clock.label() + (state.isEmpty() ? "" : "  " + state))
					.withStyle(state.equals("FAIL") ? ChatFormatting.RED : state.equals("PASS") ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
		}
		if (s.runner.finished() && !s.told) finish(s);
	}

	/** Says the result on screen and writes it where the lanes read it. */
	static void finish(Session s) {
		s.told = true;
		boolean pass = s.runner.passed();
		ServerPlayer w = s.watcher();
		if (w != null) {
			w.sendSystemMessage(Component.literal((pass ? "PASS " : "FAIL ") + s.script.title + (pass ? "" : ": " + s.runner.why()))
					.withStyle(pass ? ChatFormatting.GREEN : ChatFormatting.RED));
			w.sendOverlayMessage(Component.literal("\uD83C\uDFA5 " + s.script.name + (pass ? "  PASS" : "  FAIL")).withStyle(pass ? ChatFormatting.GREEN : ChatFormatting.RED));
		}
		write(s.script, pass, s.runner.why(), s.runner.lastTick(), s.runner.notes(), "world");
	}

	/**
	 * Keeps the newest result per test in {@code <game dir>/lanternring/testview-results.json} and, when the Pleo folder
	 * is on this PC, in {@code handovers/open/testview-results.json} (lanes and the coordinator read it there).
	 */
	public static void write(TestScript script, boolean pass, String why, int tick, List<String> notes, String where) {
		JsonObject row = new JsonObject();
		row.addProperty("test", script.name);
		row.addProperty("title", script.title);
		row.addProperty("lane", script.lane);
		row.addProperty("result", pass ? "pass" : "fail");
		if (why != null) row.addProperty("why", why);
		row.addProperty("tick", tick);
		row.addProperty("ran", where);
		row.addProperty("at", Instant.now().toString());
		row.add("notes", GSON.toJsonTree(notes));
		List<Path> files = new ArrayList<>();
		files.add(FabricLoader.getInstance().getGameDir().resolve("lanternring").resolve("testview-results.json"));
		Path pleo = Path.of(System.getProperty("lanternring.pleo", "C:/Users/Josh/Downloads/New folder")).resolve("handovers").resolve("open");
		if (Files.isDirectory(pleo)) files.add(pleo.resolve("testview-results.json"));
		for (Path f : files) {
			try {
				JsonObject all = Files.exists(f) ? JsonParser.parseString(Files.readString(f)).getAsJsonObject() : new JsonObject();
				all.add(script.name, row);
				Files.createDirectories(f.getParent());
				Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
				Files.writeString(tmp, GSON.toJson(all));
				Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			} catch (Exception e) {
				LanternRing.LOGGER.warn("Live test result not written to {}: {}", f, e.toString());
			}
		}
	}
}
