package com.sparky.lanternring.client;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * What the panel's buttons do with the Polio Helper: refresh the feed, send a note (with the snap if one is
 * attached), send a try verdict, send an answer. Every result lands in {@link PanelDraft#status}; nothing throws.
 */
public final class PanelSend {
	private static final int OK = 0xFF6AE29A, BAD = 0xFFFF6A6A, DIM = 0xFF9AA3C2;

	private PanelSend() {
	}

	/** Reads the feed again and what lies on disk (tries, what chats left running). */
	public static void refresh(Minecraft mc) {
		CoordHelper.fetch().thenAccept(f -> mc.execute(() -> {
			PanelDraft d = PanelDraft.DRAFT;
			d.feed = f;
			d.tries = CoordDisk.tries();
			d.running = CoordDisk.running();
			d.fedAt = System.currentTimeMillis();
		}));
	}

	/** Who a note goes to: the chosen chat, else the chat in view, else the first coordinator. */
	public static CoordHelper.Chat target() {
		PanelDraft d = PanelDraft.DRAFT;
		List<CoordHelper.Chat> all = d.feed.chats();
		for (CoordHelper.Chat c : all) if (c.id().equals(d.target)) return c;
		CoordHelper.Chat shown = d.pane.current(all);
		if (shown != null) return shown;
		for (CoordHelper.Chat c : all) if (c.kind().equals("coordinator")) return c;
		return null;
	}

	public static void cycleTarget() {
		PanelDraft d = PanelDraft.DRAFT;
		List<CoordHelper.Chat> all = d.feed.chats();
		if (all.isEmpty()) return;
		int i = all.indexOf(target());
		d.target = all.get(Math.floorMod(i + 1, all.size())).id();
	}

	public static CoordDisk.Try tryItem() {
		PanelDraft d = PanelDraft.DRAFT;
		for (CoordDisk.Try t : d.tries) if (t.key().equals(d.selectedTry)) return t;
		return d.tries.isEmpty() ? null : d.tries.get(0);
	}

	public static CoordHelper.Question question() {
		PanelDraft d = PanelDraft.DRAFT;
		for (CoordHelper.Question q : d.feed.questions()) if (q.id().equals(d.selectedQuestion)) return q;
		return d.feed.questions().isEmpty() ? null : d.feed.questions().get(0);
	}

	public static void sendNote(Minecraft mc) {
		PanelDraft d = PanelDraft.DRAFT;
		CoordHelper.Chat t = target();
		String text = d.note.trim();
		if (t == null) {
			d.say("Needs a chat to send to: the Helper shows none yet.", BAD);
			return;
		}
		if (text.isEmpty() && d.picture == null) {
			d.say("Write something first.", BAD);
			return;
		}
		if (d.sending) return;
		d.sending = true;
		String where = d.picture != null && !d.where.isEmpty() ? d.where : PanelDraft.where(mc);
		String full = (text.isEmpty() ? "(a picture from Minecraft)" : text) + "\n\n[from Minecraft: " + where + "]";
		d.say("Sending...", DIM);
		boolean withPicture = d.picture != null;
		var future = d.picture == null ? CoordHelper.say(t.id(), full)
				: CoordHelper.snapshot(t.id(), full, "image/jpeg", d.picture, d.pictureW, d.pictureH, "Minecraft: " + where);
		future.thenAccept(r -> mc.execute(() -> {
			d.sending = false;
			if (r.ok()) {
				d.note = "";
				d.picture = null;
				d.pictureInfo = "";
				d.say("Sent to " + t.code() + " at " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + (withPicture ? " with the picture" : "") + ".", OK);
			} else {
				d.say("Not sent: " + r.error(), BAD);
			}
		}));
	}

	/** A verdict (or a plain note) on one thing a lane asked J to try, with the snap if one is attached. */
	public static void sendTry(Minecraft mc, String verdict) {
		PanelDraft d = PanelDraft.DRAFT;
		CoordDisk.Try t = tryItem();
		if (t == null || d.sending) return;
		String words = d.note.trim();
		if (verdict.equals("note") && words.isEmpty() && d.picture == null) {
			d.say("Write something first.", BAD);
			return;
		}
		d.sending = true;
		String where = d.picture != null && !d.where.isEmpty() ? d.where : PanelDraft.where(mc);
		String head = verdict.equals("note") ? "TRY NOTE" : "TRY " + verdict.toUpperCase(java.util.Locale.ROOT);
		String full = head + " - " + t.text() + (words.isEmpty() ? "" : "\n" + words) + "\n\n[from Minecraft: " + where + "]";
		String target = t.lane() + "-try";
		d.say("Sending...", DIM);
		var future = d.picture == null ? CoordHelper.note(target, full)
				: CoordHelper.snapshot(target, full, "image/jpeg", d.picture, d.pictureW, d.pictureH, "Minecraft: " + where);
		future.thenAccept(r -> mc.execute(() -> {
			d.sending = false;
			if (r.ok()) {
				if (!verdict.equals("note")) d.verdicts.put(t.key(), verdict);
				d.note = "";
				d.picture = null;
				d.pictureInfo = "";
				d.say("Sent " + verdict + " for " + t.lane() + ".", OK);
			} else {
				d.say("Not sent: " + r.error(), BAD);
			}
		}));
	}

	public static void sendAnswer(Minecraft mc) {
		PanelDraft d = PanelDraft.DRAFT;
		CoordHelper.Question q = question();
		if (q == null || d.picked.isEmpty() || d.sending) return;
		d.sending = true;
		String answer = String.join(", ", d.picked);
		d.say("Sending...", DIM);
		// A round (picture question) is chosen with a choose press, like the Builder's Choose; a question is answered.
		var sent = q.kind().equals("round") ? CoordHelper.choose(q.id(), answer) : CoordHelper.answer(q.id(), answer);
		sent.thenAccept(r -> mc.execute(() -> {
			d.sending = false;
			if (r.ok()) {
				d.picked.clear();
				d.say("Answered " + answer + ".", OK);
				refresh(mc);
			} else {
				d.say("Not sent: " + r.error(), BAD);
			}
		}));
	}
}
