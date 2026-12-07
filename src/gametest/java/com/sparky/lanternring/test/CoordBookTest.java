package com.sparky.lanternring.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.client.CoordBookScreen;
import com.sparky.lanternring.client.CoordDisk;
import com.sparky.lanternring.client.CoordHelper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The coordinator book: one key opens and closes it; against a fake Helper it lists two chats and a question,
 * sends a note, a picture note and an answer with the right JSON (and the Builder's Origin).
 */
public class CoordBookTest implements FabricClientGameTest {
	private static final String FEED = "{\"feed\":{\"updated\":\"x\",\"decisions\":[{\"id\":\"q-old\",\"question\":\"Old\",\"answer\":\"A\",\"options\":[]},"
			+ "{\"id\":\"look-1\",\"about\":\"MCPANEL\",\"question\":\"Which look for the book?\",\"what\":\"Pick one or more.\",\"multi\":true,"
			+ "\"options\":[{\"key\":\"A\",\"label\":\"A \u00b7 Parchment\",\"desc\":\"warm\"},{\"key\":\"B\",\"label\":\"B \u00b7 Slate\",\"desc\":\"cool\"},{\"key\":\"C\",\"label\":\"C \u00b7 Green\",\"desc\":\"ring\"}]}],"
			+ "\"coordinators\":[{\"id\":\"c1\",\"name\":\"Coordinator 70\",\"chats\":["
			+ "{\"id\":\"local_coord\",\"name\":\"C70\",\"code\":\"C70\",\"emoji\":\"\ud83e\uddec\",\"state\":\"work\",\"kind\":\"coordinator\",\"note\":\"Running the lanes.\",\"last\":\"Merged two.\",\"messages\":[{\"at\":\"t\",\"text\":\"Merged two PRs \u2014 live checked.\"}]},"
			+ "{\"id\":\"local_lane\",\"name\":\"MCPANEL\",\"code\":\"MCPANEL\",\"emoji\":\"\ud83d\udcd6\",\"state\":\"work\",\"kind\":\"lane\",\"note\":\"Book panel.\",\"last\":\"Building.\",\"log\":[{\"at\":\"2026-12-06T11:38:38.177Z\",\"text\":\"Compile the screen\",\"kind\":\"run\"},{\"at\":\"2026-12-06T11:39:38.177Z\",\"text\":\"Run the gametest\",\"kind\":\"run\"}]},"
			+ "{\"id\":\"local_done\",\"name\":\"OLD\",\"code\":\"OLD\",\"state\":\"done\",\"kind\":\"lane\"}]}]},"
			+ "\"beats\":[{\"session\":\"s\",\"name\":\"MCPANEL\",\"at\":1}],\"now\":1}";

	private static void tap(ClientGameTestContext ctx, int key) {
		ctx.getInput().holdKey(key);
		ctx.waitTicks(2);
		ctx.getInput().releaseKey(key);
		ctx.waitTicks(4);
	}

	private static void until(ClientGameTestContext ctx, java.util.function.BooleanSupplier ok, String what) {
		for (int i = 0; i < 150 && !ok.getAsBoolean(); i++) ctx.waitTicks(2);
		if (!ok.getAsBoolean()) throw new AssertionError("timed out: " + what);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			run(ctx);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private void run(ClientGameTestContext ctx) throws IOException {
		List<String> posts = new CopyOnWriteArrayList<>();
		List<String> origins = new CopyOnWriteArrayList<>();
		HttpServer fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		fake.createContext("/", ex -> {
			origins.add(String.valueOf(ex.getRequestHeaders().getFirst("Origin")));
			byte[] out;
			if (ex.getRequestMethod().equals("GET") && ex.getRequestURI().getPath().equals("/lanes")) {
				out = FEED.getBytes(StandardCharsets.UTF_8);
			} else {
				posts.add(ex.getRequestURI().getPath() + " " + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				out = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
			}
			ex.getResponseHeaders().add("content-type", "application/json");
			ex.sendResponseHeaders(200, out.length);
			ex.getResponseBody().write(out);
			ex.close();
		});
		java.nio.file.Path pleo = java.nio.file.Files.createTempDirectory("pleo-test");
		java.nio.file.Files.createDirectories(pleo.resolve("handovers/open"));
		java.nio.file.Files.createDirectories(pleo.resolve("agents/running"));
		java.nio.file.Files.writeString(pleo.resolve("handovers/open/webshooter2-try.json"),
				"[{\"try\":\"Fire a web at a wall and hold nothing\",\"expect\":\"You are pulled along the line without holding space\"},{\"try\":\"Double-click a wall\",\"expect\":\"You zip to it\"}]");
		java.nio.file.Files.writeString(pleo.resolve("agents/running/1.json"), "{\"session\":\"MCPANEL\",\"purpose\":\"Gametest copy\",\"port\":1234}");
		CoordDisk.root = pleo;
		fake.start();
		CoordHelper.base = "http://127.0.0.1:" + fake.getAddress().getPort();
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("time set 6000");
			ctx.waitTicks(40);

			com.sparky.lanternring.client.PanelSettings.get().mode = com.sparky.lanternring.client.PanelSettings.Mode.OVER;
			tap(ctx, InputConstants.KEY_GRAVE);
			boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof CoordBookScreen);
			if (!open) throw new AssertionError("the book key did not open the book");
			until(ctx, () -> CoordBookScreen.DRAFT.feed.chats().size() == 2, "two chats listed");
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_chats");
			if (CoordBookScreen.DRAFT.feed.questions().size() != 1) throw new AssertionError("expected one open question");
			var first = CoordBookScreen.DRAFT.feed.chats().get(1);
			if (!first.asking() && first.stateWord().equals("idle")) throw new AssertionError("MCPANEL should read as working");
			tap(ctx, InputConstants.KEY_GRAVE);
			if (!ctx.computeOnClient(mc -> mc.gui.screen() == null)) throw new AssertionError("the book key did not close the book");

			// A note: typed text goes out as a say press to the coordinator.
			CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.NOTES;
			CoordBookScreen.DRAFT.note = "Make the book bigger";
			tap(ctx, InputConstants.KEY_GRAVE);
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_notes");
			ctx.computeOnClient(mc -> {
				((CoordBookScreen) mc.gui.screen()).sendNote();
				return null;
			});
			until(ctx, () -> posts.stream().anyMatch(p -> p.startsWith("/lanes/press") && p.contains("\"say\"")), "say press");
			until(ctx, () -> CoordBookScreen.DRAFT.status.startsWith("Sent to"), "say confirmed on screen");

			// A picture note: Snap closes the book, takes the game, brings the book back.
			ctx.computeOnClient(mc -> {
				CoordBookScreen.DRAFT.note = "This corner looks wrong";
				((CoordBookScreen) mc.gui.screen()).snap();
				return null;
			});
			until(ctx, () -> CoordBookScreen.DRAFT.picture != null, "snap picture");
			until(ctx, () -> ctx.computeOnClient(mc -> mc.gui.screen() instanceof CoordBookScreen), "book back after the snap");
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_picture");
			ctx.computeOnClient(mc -> {
				((CoordBookScreen) mc.gui.screen()).sendNote();
				return null;
			});
			until(ctx, () -> posts.stream().anyMatch(p -> p.contains("\"snapshot\"")), "snapshot press");

			// An answer: two options of the multi question.
			ctx.computeOnClient(mc -> {
				CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.QUESTIONS;
				CoordBookScreen.DRAFT.picked.add("A");
				CoordBookScreen.DRAFT.picked.add("C");
				mc.gui.screen().onClose();
				return null;
			});
			tap(ctx, InputConstants.KEY_GRAVE);
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_questions");
			ctx.computeOnClient(mc -> {
				((CoordBookScreen) mc.gui.screen()).sendAnswer();
				return null;
			});
			until(ctx, () -> posts.stream().anyMatch(p -> p.startsWith("/lanes/answer")), "answer");

			// The Try page: the lane's tries from disk; Pass sends a note press aimed at "<lane>-try".
			if (CoordBookScreen.DRAFT.tries.size() != 2 || CoordBookScreen.DRAFT.running.size() != 1) throw new AssertionError("tries/running not read from disk");
			ctx.computeOnClient(mc -> {
				CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.TRY;
				CoordBookScreen.DRAFT.note = "Felt great";
				mc.gui.screen().onClose();
				return null;
			});
			tap(ctx, InputConstants.KEY_GRAVE);
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_try");
			ctx.computeOnClient(mc -> {
				((CoordBookScreen) mc.gui.screen()).sendTry("pass");
				return null;
			});
			until(ctx, () -> posts.stream().anyMatch(p -> p.contains("webshooter2-try") && p.contains("TRY PASS")), "try verdict");
			CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.CHATS;
			CoordBookScreen.DRAFT.selectedChat = "local_lane";
			ctx.computeOnClient(mc -> {
				mc.gui.screen().onClose();
				return null;
			});
			tap(ctx, InputConstants.KEY_GRAVE);
			ctx.waitTicks(4);
			ctx.takeScreenshot("coord_book_chat_detail");

			// The real Helper (read only): the panes and the questions with the live feed, for a picture.
			CoordHelper.base = "http://127.0.0.1:47821";
			CoordDisk.root = java.nio.file.Path.of("C:/Users/Josh/Downloads/New folder");
			ctx.computeOnClient(mc -> {
				CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.CHATS;
				CoordBookScreen.DRAFT.feed = CoordHelper.Feed.failed("reading");
				mc.gui.screen().onClose();
				return null;
			});
			tap(ctx, InputConstants.KEY_GRAVE);
			for (int i = 0; i < 40 && CoordBookScreen.DRAFT.feed.chats().size() < 2; i++) ctx.waitTicks(5);
			ctx.waitTicks(10);
			ctx.takeScreenshot("coord_book_live_chats");
			ctx.computeOnClient(mc -> {
				CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.QUESTIONS;
				CoordBookScreen.DRAFT.selectedQuestion = "";
				mc.gui.screen().onClose();
				return null;
			});
			tap(ctx, InputConstants.KEY_GRAVE);
			ctx.waitTicks(40);
			ctx.takeScreenshot("coord_book_live_questions");
			CoordBookScreen.DRAFT.tab = CoordBookScreen.Tab.CHATS;
			CoordHelper.base = "http://127.0.0.1:" + fake.getAddress().getPort();

			String say = posts.stream().filter(p -> p.contains("\"say\"")).findFirst().orElseThrow();
			JsonObject s = JsonParser.parseString(say.substring(say.indexOf(' ') + 1)).getAsJsonObject();
			String snap = posts.stream().filter(p -> p.contains("\"snapshot\"")).findFirst().orElseThrow();
			JsonObject n = JsonParser.parseString(snap.substring(snap.indexOf(' ') + 1)).getAsJsonObject();
			String ans = posts.stream().filter(p -> p.startsWith("/lanes/answer")).findFirst().orElseThrow();
			JsonObject a = JsonParser.parseString(ans.substring(ans.indexOf(' ') + 1)).getAsJsonObject();
			boolean ok = s.get("target").getAsString().equals("local_coord") && s.get("text").getAsString().startsWith("Make the book bigger")
					&& n.get("target").getAsString().equals("local_coord") && n.get("note").getAsString().startsWith("This corner looks wrong")
					&& n.getAsJsonObject("picture").get("mime").getAsString().equals("image/jpeg") && n.getAsJsonObject("picture").get("data").getAsString().length() > 1000
					&& n.getAsJsonObject("view").get("w").getAsInt() > 0
					&& a.get("id").getAsString().equals("look-1") && a.get("answer").getAsString().equals("A, C")
					&& origins.stream().allMatch(CoordHelper.ORIGIN::equals);
			System.out.println("[CoordBookTest] say=" + say.length() + " snapshot=" + snap.length() + " answer=" + ans + " origins=" + origins.stream().distinct().toList());
			n.getAsJsonObject("picture").addProperty("data", "...");
			if (!ok) throw new AssertionError("a press had the wrong JSON: " + s + " | " + n + " | " + a + " | " + origins);
		} finally {
			fake.stop(0);
			CoordDisk.root = java.nio.file.Path.of("C:/Users/Josh/Downloads/New folder");
			CoordHelper.base = "http://127.0.0.1:47821";
		}
	}
}
