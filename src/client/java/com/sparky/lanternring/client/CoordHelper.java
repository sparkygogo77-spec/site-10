package com.sparky.lanternring.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The coordinator book's line to the Polio Helper on this PC (127.0.0.1:47821). It reads the same
 * `GET /lanes` feed the Builder's Agents board reads and sends the same presses and answers; the Helper lets
 * the Builder's origin do exactly that without a pairing, so this speaks as that origin. Nothing leaves the PC.
 * Every call is asynchronous (the feed is a few MB) and never throws: a failure becomes {@link Feed#error}
 * or a "needs the Helper" line on the page.
 */
public final class CoordHelper {
	/** The Helper's address; tests point it at a fake Helper. */
	public static volatile String base = System.getProperty("lanternring.helper", "http://127.0.0.1:47821");
	/** The origin the Helper allows to read the lanes and send presses and answers. */
	public static final String ORIGIN = "https://polio-two.vercel.app";

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

	private CoordHelper() {
	}

	/** One working chat as the book shows it. */
	public record Chat(String id, String code, String emoji, String state, String note, String last, String kind, String model,
			List<String> lines, List<String> logs, boolean beating, boolean asking, double pct, int tokens, int steps, int budget, String tint,
			List<Line> status) {
		/** Red: waits on J. Blue: working now. Green: through its turns, doing nothing. */
		public int colour() {
			return asking ? 0xFFE5484D : beating ? 0xFF3E8BFF : 0xFF46C37B;
		}

		public String stateWord() {
			return asking ? "waits on you" : beating ? "working" : "idle";
		}
	}

	/** One option of an open question. */
	/** One status line of a chat: when, what, and its kind (run, edit, said). */
	public record Line(String at, String text, String kind) {
	}

	public record Option(String key, String label, String desc, String picture) {
	}

	/** One open question for J. */
	public record Question(String id, String about, String question, String what, boolean multi, List<Option> options, String kind, String picture) {
	}

	/** What one read of the feed found. */
	public record Feed(List<Chat> chats, List<Question> questions, String error) {
		public static Feed failed(String why) {
			return new Feed(List.of(), List.of(), why);
		}
	}

	/** Result of a send: ok, or why not. */
	public record Sent(boolean ok, String error) {
	}

	private static HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(20)).header("Origin", ORIGIN);
	}

	public static CompletableFuture<Feed> fetch() {
		return HTTP.sendAsync(request("/lanes").GET().build(), HttpResponse.BodyHandlers.ofString())
				.thenApply(r -> r.statusCode() == 200 ? parse(r.body()) : Feed.failed("the Helper answered " + r.statusCode()))
				.exceptionally(e -> Feed.failed("needs the Helper: Update Polio Helper, or start it on this PC"));
	}

	/** POSTs a JSON body to one of the Helper's lanes routes. */
	public static CompletableFuture<Sent> post(String path, JsonObject body) {
		return HTTP.sendAsync(request(path).header("content-type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString())
				.thenApply(r -> {
					if (r.statusCode() == 200) return new Sent(true, "");
					String why = "the Helper answered " + r.statusCode();
					try {
						JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
						if (o.has("error")) why = o.get("error").getAsString();
					} catch (RuntimeException ignored) {
						// not JSON: keep the status line
					}
					if (r.statusCode() == 403 || r.statusCode() == 404) why = "needs a newer Helper (" + why + ")";
					return new Sent(false, why);
				})
				.exceptionally(e -> new Sent(false, "needs the Helper: Update Polio Helper, or start it on this PC"));
	}

	/** A say press: words for the coordinator. */
	public static CompletableFuture<Sent> say(String target, String text) {
		JsonObject b = new JsonObject();
		b.addProperty("kind", "say");
		b.addProperty("target", target);
		b.addProperty("text", text);
		return post("/lanes/press", b);
	}

	/** A snapshot press: a picture of the game with a note, tagged with where the player is and what they hold. */
	public static CompletableFuture<Sent> snapshot(String target, String note, String mime, String base64, int w, int h, String where) {
		JsonObject b = new JsonObject();
		b.addProperty("kind", "snapshot");
		b.addProperty("target", target);
		b.addProperty("note", note);
		JsonObject pic = new JsonObject();
		pic.addProperty("mime", mime);
		pic.addProperty("data", base64);
		b.add("picture", pic);
		JsonObject view = new JsonObject();
		view.addProperty("w", w);
		view.addProperty("h", h);
		view.addProperty("page", where);
		view.addProperty("site", "Minecraft");
		b.add("view", view);
		return post("/lanes/press", b);
	}

	/** A note press: words for a chat or a lane's try list ("<lane>-try"). */
	public static CompletableFuture<Sent> note(String target, String text) {
		JsonObject b = new JsonObject();
		b.addProperty("kind", "note");
		b.addProperty("target", target);
		b.addProperty("text", text);
		return post("/lanes/press", b);
	}

	/** End a chat: it goes off the ring (its open questions stay with the coordinator). */
	public static CompletableFuture<Sent> end(String id) {
		JsonObject b = new JsonObject();
		b.addProperty("kind", "end");
		b.addProperty("target", id);
		return post("/lanes/press", b);
	}

	/** Choose an option of a round (a picture question) like the Builder's Choose. */
	public static CompletableFuture<Sent> choose(String roundId, String option) {
		JsonObject b = new JsonObject();
		b.addProperty("kind", "choose");
		b.addProperty("target", roundId);
		b.addProperty("option", option);
		return post("/lanes/press", b);
	}

	/** Skip: tell the coordinator J chose not to answer, then close the question (an older Helper may refuse the second part). */
	public static CompletableFuture<Sent> skip(String id, String title, boolean round) {
		return note(id, "Skipped: J chose not to answer \"" + title + "\"").thenCompose(told -> {
			if (round) return CompletableFuture.completedFuture(told);
			JsonObject b = new JsonObject();
			b.addProperty("id", id);
			b.addProperty("skip", true);
			return post("/lanes/answer", b).thenApply(r -> r.ok() || told.ok() ? new Sent(true, "") : r);
		});
	}

	/** Raw bytes of a picture the Helper serves from handovers/ (a round's option). */
	public static CompletableFuture<byte[]> file(String rel) {
		StringBuilder path = new StringBuilder("/lanes/file");
		for (String part : rel.split("/")) path.append('/').append(java.net.URLEncoder.encode(part, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"));
		return HTTP.sendAsync(request(path.toString()).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
				.thenApply(r -> r.statusCode() == 200 ? r.body() : new byte[0]).exceptionally(e -> new byte[0]);
	}

	/** An answer: the chosen option keys, joined as the Builder does ("A, C"), or words. */
	public static CompletableFuture<Sent> answer(String id, String answer) {
		JsonObject b = new JsonObject();
		b.addProperty("id", id);
		b.addProperty("answer", answer);
		return post("/lanes/answer", b);
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}

	/** Minecraft's font has no emoji: keep what it can draw. */
	public static String plain(String s) {
		StringBuilder out = new StringBuilder();
		s.codePoints().forEach(c -> {
			if (c == '\n' || c == '\t') out.append(' ');
			else if (c >= 32 && c < 0x2000 && c != 0x200D) out.append((char) c);
			else if (c == 0x2014 || c == 0x2013 || c == 0x2019 || c == 0x2018 || c == 0x201C || c == 0x201D) out.append(c == 0x2014 || c == 0x2013 ? '-' : c <= 0x2019 ? '\'' : '"');
		});
		return out.toString().replaceAll(" {2,}", " ").trim();
	}

	/** Reads the feed: live chats (newest coordinators' lanes first) and the questions nobody has answered. */
	public static Feed parse(String json) {
		try {
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonObject feed = root.getAsJsonObject("feed");
			if (feed == null) return Feed.failed("the Helper has no lanes.json yet");
			Set<String> beating = new HashSet<>();
			if (root.has("beats")) {
				for (JsonElement b : root.getAsJsonArray("beats")) beating.add(str(b.getAsJsonObject(), "name").toLowerCase());
			}
			List<Question> questions = new ArrayList<>();
			Set<String> askers = new HashSet<>();
			if (feed.has("decisions")) {
				for (JsonElement d : feed.getAsJsonArray("decisions")) {
					JsonObject q = d.getAsJsonObject();
					if (q.has("answer") || q.has("chosen") || q.has("closedAt")) continue;
					List<Option> options = new ArrayList<>();
					if (q.has("options")) {
						for (JsonElement o : q.getAsJsonArray("options")) {
							JsonObject oo = o.getAsJsonObject();
							String label = plain(str(oo, "label"));
							String key = str(oo, "key");
							if (key.isEmpty() && !label.isEmpty()) key = label.substring(0, 1);
							String desc = str(oo, "desc").isEmpty() ? str(oo, "gives") : str(oo, "desc");
							if (desc.isEmpty()) desc = str(oo, "why");
							options.add(new Option(key, label, plain(desc), str(oo, "picture")));
						}
					}
					String owner = str(q, "owner");
					if (!owner.isEmpty()) askers.add(owner);
					questions.add(new Question(str(q, "id"), plain(str(q, "about")), plain(str(q, "question")), plain(str(q, "what")),
							q.has("multi") && q.get("multi").getAsBoolean(), options, "question", str(q, "picture")));
				}
			}
			List<Chat> chats = new ArrayList<>();
			if (feed.has("coordinators")) {
				for (JsonElement ce : feed.getAsJsonArray("coordinators")) {
					JsonObject c = ce.getAsJsonObject();
					if (!c.has("chats")) continue;
					for (JsonElement che : c.getAsJsonArray("chats")) {
						JsonObject ch = che.getAsJsonObject();
						boolean hidden = ch.has("hidden") && ch.get("hidden").getAsBoolean();
						boolean archived = ch.has("archived") && ch.get("archived").getAsBoolean();
						String state = str(ch, "state");
						if (hidden || archived || !state.equals("work")) continue;
						String name = str(ch, "name"), code = str(ch, "code");
						List<String> lines = new ArrayList<>();
						if (ch.has("messages")) {
							JsonArray m = ch.getAsJsonArray("messages");
							for (int i = Math.max(0, m.size() - 4); i < m.size(); i++) lines.add(plain(str(m.get(i).getAsJsonObject(), "text")));
						}
						if (lines.isEmpty() && ch.has("history")) {
							JsonArray m = ch.getAsJsonArray("history");
							for (int i = Math.max(0, m.size() - 3); i < m.size(); i++) lines.add(plain(str(m.get(i).getAsJsonObject(), "text")));
						}
						List<String> logs = new ArrayList<>();
						if (ch.has("log")) {
							JsonArray m = ch.getAsJsonArray("log");
							for (int i = Math.max(0, m.size() - 8); i < m.size(); i++) {
								JsonObject l = m.get(i).getAsJsonObject();
								String at = str(l, "at");
								logs.add((at.length() >= 16 ? at.substring(11, 16) + " " : "") + plain(str(l, "text")));
							}
						}
						String id = str(ch, "id");
						List<Line> status = new ArrayList<>();
						if (ch.has("log")) {
							JsonArray m = ch.getAsJsonArray("log");
							for (int i = Math.max(0, m.size() - 6); i < m.size(); i++) {
								JsonObject l = m.get(i).getAsJsonObject();
								String at = str(l, "at");
								status.add(new Line(at.length() >= 16 ? at.substring(11, 16) : "", plain(str(l, "text")), str(l, "kind").isEmpty() ? "run" : str(l, "kind")));
							}
						}
						if (ch.has("messages")) {
							JsonArray m = ch.getAsJsonArray("messages");
							for (int i = Math.max(0, m.size() - 2); i < m.size(); i++) {
								JsonObject l = m.get(i).getAsJsonObject();
								String at = str(l, "at");
								status.add(new Line(at.length() >= 16 ? at.substring(11, 16) : "", plain(str(l, "text")), "said"));
							}
						}
						status.sort((x, y) -> x.at().compareTo(y.at()));
						chats.add(new Chat(id, plain(code.isEmpty() ? name : code), str(ch, "emoji"), state, plain(str(ch, "note")), plain(str(ch, "last")),
								str(ch, "kind"), str(ch, "model"), lines, logs, beating.contains(name.toLowerCase()) || beating.contains(code.toLowerCase()), askers.contains(id),
								ch.has("contextPct") && ch.get("contextPct").isJsonPrimitive() ? ch.get("contextPct").getAsDouble() : -1,
								ch.has("contextTokens") && ch.get("contextTokens").isJsonPrimitive() ? ch.get("contextTokens").getAsInt() : -1,
								ch.has("steps") && ch.get("steps").isJsonPrimitive() ? ch.get("steps").getAsInt() : -1,
								ch.has("budget") && ch.get("budget").isJsonPrimitive() ? ch.get("budget").getAsInt() : -1,
								str(ch, "colour").isEmpty() ? str(ch, "seat") : str(ch, "colour"), status));
					}
				}
			}
			// Rounds (picture questions) of the lanes that are still working.
			Set<String> codes = new HashSet<>();
			for (Chat c : chats) codes.add(c.code().toLowerCase());
			if (feed.has("iterations")) {
				for (JsonElement d : feed.getAsJsonArray("iterations")) {
					JsonObject q = d.getAsJsonObject();
					if (q.has("answer") || q.has("chosen") || q.has("closedAt") || q.has("closedBy")) continue;
					if (!codes.contains(str(q, "lane").toLowerCase())) continue;
					List<Option> options = new ArrayList<>();
					if (q.has("options")) {
						for (JsonElement o : q.getAsJsonArray("options")) {
							JsonObject oo = o.getAsJsonObject();
							String desc = str(oo, "why").isEmpty() ? str(oo, "desc") : str(oo, "why");
							options.add(new Option(str(oo, "key"), plain(str(oo, "label")), plain(desc), str(oo, "picture")));
						}
					}
					questions.add(new Question(str(q, "id"), plain(str(q, "lane")).toUpperCase(), plain(str(q, "title").isEmpty() ? str(q, "question") : str(q, "title")),
							plain(str(q, "question")), q.has("multi") && q.get("multi").getAsBoolean(), options, "round", str(q, "picture")));
				}
			}
			return new Feed(chats, questions, "");
		} catch (RuntimeException e) {
			return Feed.failed("couldn't read the Helper's answer: " + e.getMessage());
		}
	}
}
