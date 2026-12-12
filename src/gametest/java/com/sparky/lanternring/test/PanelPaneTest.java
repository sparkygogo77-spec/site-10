package com.sparky.lanternring.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.client.CoordHelper;
import com.sparky.lanternring.client.PanelCore;
import com.sparky.lanternring.client.PanelSettings;
import com.sparky.lanternring.client.PanelView;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Headless checks for MCPANEL3 (no game window), one per line J said: the feed parse of a real Helper sample (chats
 * newest status first, beats fresh for two minutes, a needs-you chat listed, an old Helper with no beats), the pane
 * the panel shows (newest status; stepping; jumping back when another chat updates), the click and drag hit-test
 * that is true while an inventory or chest screen is open, and no book class left. Run with {@code main}; pass the
 * sample's path as the first argument (default {@code src/gametest/resources/panel/helper-lanes-sample.json}).
 */
public class PanelPaneTest {
	private static int checks;

	private static void check(boolean ok, String what) {
		checks++;
		if (!ok) throw new AssertionError(what);
	}

	private static CoordHelper.Chat byCode(CoordHelper.Feed f, String code) {
		return f.chats().stream().filter(c -> c.code().equals(code)).findFirst().orElse(null);
	}

	public static void main(String[] args) throws Exception {
		Path sample = Path.of(args.length > 0 ? args[0] : "src/gametest/resources/panel/helper-lanes-sample.json");
		String json = Files.readString(sample);

		// 1. The feed: a real Helper answer (trimmed from 127.0.0.1:47821/lanes on 6 Dec).
		CoordHelper.Feed feed = CoordHelper.parse(json);
		check(feed.error().isEmpty(), "the sample parses: " + feed.error());
		check(feed.chats().size() == 25, "all 25 working chats are listed, not just the beating ones (got " + feed.chats().size() + ")");
		for (int i = 1; i < feed.chats().size(); i++) check(feed.chats().get(i - 1).at() >= feed.chats().get(i).at(), "chats are newest status first");
		check(feed.chats().get(0).at() > 0, "a status time was read");
		CoordHelper.Chat me = byCode(feed, "GAMEPANEL");
		check(me != null && me.beating() && me.stateWord().equals("working"), "a chat with a fresh beat (named by its name, not its code) is working");
		CoordHelper.Chat old = byCode(feed, "ICONSETS");
		check(old != null && !old.beating() && old.stateWord().equals("idle"), "a beat older than two minutes is idle");
		CoordHelper.Chat coord = byCode(feed, "C72");
		check(coord != null && coord.stateWord().equals("working"), "a coordinator keeps the feed's word");
		check(feed.chats().stream().allMatch(c -> c.budget() >= 0 && c.contextPct() >= 0), "steps, budget and memory read");
		CoordHelper.Chat pv = byCode(feed, "PAPERVIEW2");
		check(pv.steps() == 48 && pv.budget() == 120 && pv.contextPct() == 47, "steps, budget and memory of a lane");
		check(feed.questions().size() == 3 && feed.questions().get(0).options().size() == 4, "three open questions with their options");

		JsonObject noBeats = JsonParser.parseString(json).getAsJsonObject();
		noBeats.remove("beats");
		CoordHelper.Feed oldHelper = CoordHelper.parse(noBeats.toString());
		check(oldHelper.chats().size() == 25 && oldHelper.chats().stream().allMatch(c -> c.stateWord().equals("working")), "an old Helper with no beats keeps the feed's word, not 'idle' everywhere");

		JsonObject needs = JsonParser.parseString(json).getAsJsonObject();
		for (var ce : needs.getAsJsonObject("feed").getAsJsonArray("coordinators")) {
			if (!ce.getAsJsonObject().has("chats")) continue;
			for (var che : ce.getAsJsonObject().getAsJsonArray("chats")) {
				if (che.getAsJsonObject().get("code").getAsString().equals("PAPERVIEW2")) che.getAsJsonObject().addProperty("state", "need");
			}
		}
		CoordHelper.Chat first = CoordHelper.parse(needs.toString()).chats().stream().filter(c -> c.state().equals("need")).findFirst().orElse(null);
		check(first != null && first.stateWord().equals("needs you") && first.colour() == 0xFFFF4D4D, "a chat that needs J is listed, red");

		// 2. The pane: the chat whose status changed last; stepping; jumping back when another chat updates.
		List<CoordHelper.Chat> chats = feed.chats();
		PanelCore.Pane pane = new PanelCore.Pane();
		check(pane.current(chats) == chats.get(0), "the pane shows the newest status");
		pane.step(chats, 1);
		check(pane.current(chats) == chats.get(1) && pane.index(chats) == 1, "stepping goes to the next chat");
		pane.step(chats, -1);
		pane.step(chats, -1);
		check(pane.current(chats) == chats.get(chats.size() - 1), "stepping back wraps round");
		List<CoordHelper.Chat> reordered = new java.util.ArrayList<>(chats);
		reordered.add(0, reordered.remove(5));
		check(pane.current(reordered) == reordered.get(0), "when another chat's status changes last, the pane follows it");
		check(pane.current(List.of()) == null, "no chats, no pane");

		// 3. Where it sits and whether a click is the panel's, with an inventory or chest screen open.
		PanelSettings.file = Files.createTempDirectory("pane-test").resolve("panel.json");
		PanelSettings s = PanelSettings.reload();
		int sw = 427, sh = 240;
		PanelCore.Rect def = PanelCore.rect(s, sw, sh);
		check(def.x() > sw / 2 && def.y() >= 40, "the default corner is bottom right, away from Lunar's top boxes");
		check(def.x() + def.w() <= sw && def.y() + def.h() <= sh, "the default sits inside the screen");
		check(PanelCore.takesClick(s, sw, sh, def.x() + 20, def.y() + 20, net.minecraft.client.gui.screens.inventory.InventoryScreen.class), "a click on the panel is the panel's while the inventory is open");
		check(PanelCore.takesClick(s, sw, sh, def.x() + 20, def.y() + 20, net.minecraft.client.gui.screens.inventory.ContainerScreen.class), "and while a chest is open");
		check(PanelCore.takesClick(s, sw, sh, def.x() + 20, def.y() + 20, net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class), "and the creative screen");
		check(!PanelCore.takesClick(s, sw, sh, 5, 5, net.minecraft.client.gui.screens.inventory.InventoryScreen.class), "a click elsewhere falls through to the screen");
		check(!PanelCore.takesClick(s, sw, sh, def.x() + 20, def.y() + 20, net.minecraft.client.gui.screens.ChatScreen.class), "a screen that is not a container leaves the panel alone");
		s.shown = false;
		check(!PanelCore.takesClick(s, sw, sh, def.x() + 20, def.y() + 20, net.minecraft.client.gui.screens.inventory.InventoryScreen.class), "a hidden panel takes no click");
		s.shown = true;
		check(PanelView.click(null, sw, sh, def.x() + 20, def.y() + 4, 0), "PanelView takes the click on its title bar");
		check(PanelView.drag(sw, sh, 100, 60), "and a drag moves it");
		check(PanelView.release(), "and the release ends it");
		PanelSettings saved = PanelSettings.reload();
		check(saved.x >= 0 && saved.x < def.x() && saved.y < def.y(), "the dragged place is remembered");
		check(!PanelView.click(null, sw, sh, 2, 2, 0), "a click away from the panel is not taken");
		s = PanelSettings.get();
		s.x = 9999;
		s.y = 9999;
		PanelCore.Rect clamped = PanelCore.rect(s, sw, sh);
		check(clamped.x() + clamped.w() <= sw && clamped.y() + clamped.h() <= sh, "a saved place off a smaller screen is pulled back in");

		// 4. No book left.
		for (String gone : new String[] {"CoordBookScreen", "SidePanel"}) {
			boolean found;
			try {
				Class.forName("com.sparky.lanternring.client." + gone);
				found = true;
			} catch (ClassNotFoundException e) {
				found = false;
			}
			check(!found, gone + " is gone");
		}
		System.out.println("PanelPaneTest: " + checks + " checks passed");
	}
}
