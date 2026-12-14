package com.sparky.lanternring.wound;

import com.mojang.serialization.Codec;
import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;

/**
 * 🩸 BULLETWOUND: everything bullets have done to one body: the blocks of its head that are gone, the limbs that came off,
 * which side is caved in, which arm hangs, which leg limps, and its holes. Saved with the creature and sent to everyone who
 * sees it. Change a {@link #copy}, then {@link #put} it.
 */
public final class Wounds {
	/** Holes kept on one body; the oldest goes first. */
	public static final int MAX_HOLES = 14;
	public static final int DRY = 0, BLOOD = 1, HARD = 2,
			/** Too weak to go in: a dent in the hide. */
			GRAZE = 3,
			/** 🧲 Where a strong round came out again: this plus a {@link Matter}'s number, and {@link #WET} when it bleeds. */
			EXIT = 8, WET = 16;

	/**
	 * One hole. On a body whose skeleton both sides know ({@code node} 0 and up) the place is in that node's own space. Else
	 * ({@code node} -1) it is where the bullet came in, in the body's space (right, up, back) and the line it flew, and the
	 * client finds the drawn part it met.
	 */
	public record Hole(int id, int node, float x, float y, float z, float dx, float dy, float dz, int look, float size) {
	}

	public static final AttachmentType<Wounds> TYPE = AttachmentRegistry.create(LanternRing.id("wounds"), b -> b
			.persistent(Codec.BYTE_BUFFER.xmap(Wounds::ofBytes, Wounds::toBytes))
			.syncWith(StreamCodec.of((buf, w) -> w.write(buf), Wounds::read), AttachmentSyncPredicate.all()));

	public static final Wounds NONE = new Wounds();

	/** HeadGrid bits that are gone. */
	public long head;
	/** Bits by BodyPart ordinal: jaw, hands, forearms, shins, feet that came off. */
	public int off;
	/** How far each flank is caved in: 0, 1, 2. */
	public int dentL, dentR;
	/** An arm that hangs: 0 or 1. */
	public int armL, armR;
	/** A leg: 0 sound, 1 limps, 2 its knee is gone. */
	public int legL, legR;
	/** 🩹 WOUNDSALL. A front leg, as {@link #legL}; a wing or fin: 1 torn, 2 useless; a tail or trunk that hangs. */
	public int foreL, foreR, wingL, wingR, tail, trunk;
	/** It walks on four legs. A player never drags himself. */
	public boolean four, stands;
	/** The head lolls: 0 or 1. */
	public int neck;
	/** How badly it bleeds (0 to 1) and until which game tick it drips. */
	public float bleed;
	public long dripsUntil;
	public List<Hole> holes = new ArrayList<>();

	public static Wounds of(Entity e) {
		Wounds w = e.getAttached(TYPE);
		return w == null ? NONE : w;
	}

	public static void put(Entity e, Wounds w) {
		if (w == null || w.none()) e.removeAttached(TYPE);
		else e.setAttached(TYPE, w);
	}

	public boolean none() {
		return head == 0 && off == 0 && dentL == 0 && dentR == 0 && armL == 0 && armR == 0 && legL == 0 && legR == 0 && neck == 0 && foreL + foreR + wingL + wingR + tail + trunk == 0 && bleed == 0 && holes.isEmpty();
	}

	public Wounds copy() {
		Wounds w = new Wounds();
		w.head = head;
		w.off = off;
		w.dentL = dentL;
		w.dentR = dentR;
		w.armL = armL;
		w.armR = armR;
		w.legL = legL;
		w.legR = legR;
		w.neck = neck;
		w.more(more());
		w.bleed = bleed;
		w.dripsUntil = dripsUntil;
		w.holes = new ArrayList<>(holes);
		return w;
	}

	public boolean off(BodyPart p) {
		return (off & 1 << p.ordinal()) != 0;
	}

	public void takeOff(BodyPart... parts) {
		for (BodyPart p : parts) off |= 1 << p.ordinal();
	}

	public void hole(Hole h) {
		holes.add(h);
		while (holes.size() > MAX_HOLES) holes.remove(0);
	}

	/** A knee gone, or both sides shot: it goes down and drags itself. */
	public boolean drags() {
		if (stands) return false;
		if (four) return lame() >= 2;
		return legL == 2 || legR == 2 || dentL > 0 && dentR > 0 && legL > 0 && legR > 0;
	}

	/** Of four legs, how many no longer carry it. */
	public int lame() {
		return (foreL == 2 ? 1 : 0) + (foreR == 2 ? 1 : 0) + (legL == 2 ? 1 : 0) + (legR == 2 ? 1 : 0);
	}

	/** Too torn to fly. */
	public boolean grounded() {
		return wingL == 2 || wingR == 2 || wingL + wingR >= 2;
	}

	/** It moves changed at all. */
	public boolean moves() {
		return dentL + dentR + armL + armR + legL + legR + neck + foreL + foreR + wingL + wingR + tail + trunk > 0;
	}

	private int more() {
		return foreL | foreR << 2 | wingL << 4 | wingR << 6 | tail << 8 | trunk << 10 | (four ? 1 << 12 : 0) | (stands ? 1 << 13 : 0);
	}

	private void more(int s) {
		foreL = s & 3;
		foreR = s >> 2 & 3;
		wingL = s >> 4 & 3;
		wingR = s >> 6 & 3;
		tail = s >> 8 & 3;
		trunk = s >> 10 & 3;
		four = (s >> 12 & 1) != 0;
		stands = (s >> 13 & 1) != 0;
	}

	/** How fast it still goes (1 is whole). */
	public double speed() {
		if (four) {
			if (drags()) return 0.16;
			double s = 1;
			for (int l : new int[] {foreL, foreR, legL, legR}) s *= l == 0 ? 1 : l == 1 ? 0.8 : 0.6;
			return s * swim();
		}
		if (drags()) return dentL > 0 && dentR > 0 ? 0.24 : 0.32;
		double s = 1;
		if (legL > 0) s *= 0.68;
		if (legR > 0) s *= 0.68;
		if (dentL > 0) s *= 0.92;
		if (dentR > 0) s *= 0.92;
		return s * swim();
	}

	/** Torn wings and fins and a shot tail slow what flies and swims. */
	private double swim() {
		return (1 - 0.18 * wingL) * (1 - 0.18 * wingR) * (tail > 0 ? 0.8 : 1);
	}

	/** Arms it can still reach with. */
	public int arms() {
		return (armL == 0 ? 1 : 0) + (armR == 0 ? 1 : 0);
	}

	/* ---------------- bytes ---------------- */

	private void write(ByteBuf b) {
		b.writeLong(head);
		b.writeInt(off);
		b.writeShort(dentL | dentR << 2 | armL << 4 | armR << 5 | legL << 6 | legR << 8 | neck << 10);
		b.writeShort(more());
		b.writeFloat(bleed);
		b.writeLong(dripsUntil);
		b.writeByte(holes.size());
		for (Hole h : holes) {
			b.writeInt(h.id);
			b.writeByte(h.node);
			for (float f : new float[] {h.x, h.y, h.z, h.dx, h.dy, h.dz, h.size}) b.writeFloat(f);
			b.writeByte(h.look);
		}
	}

	private static Wounds read(ByteBuf b) {
		Wounds w = new Wounds();
		w.head = b.readLong();
		w.off = b.readInt();
		int s = b.readShort();
		w.dentL = s & 3;
		w.dentR = s >> 2 & 3;
		w.armL = s >> 4 & 1;
		w.armR = s >> 5 & 1;
		w.legL = s >> 6 & 3;
		w.legR = s >> 8 & 3;
		w.neck = s >> 10 & 1;
		w.more(b.readShort());
		w.bleed = b.readFloat();
		w.dripsUntil = b.readLong();
		int n = b.readUnsignedByte();
		for (int i = 0; i < n; i++) {
			int id = b.readInt(), node = b.readByte();
			float x = b.readFloat(), y = b.readFloat(), z = b.readFloat(), dx = b.readFloat(), dy = b.readFloat(), dz = b.readFloat(), size = b.readFloat();
			w.holes.add(new Hole(id, node, x, y, z, dx, dy, dz, b.readByte(), size));
		}
		return w;
	}

	private static ByteBuffer toBytes(Wounds w) {
		ByteBuf b = Unpooled.buffer();
		w.write(b);
		byte[] out = new byte[b.readableBytes()];
		b.readBytes(out);
		return ByteBuffer.wrap(out);
	}

	private static Wounds ofBytes(ByteBuffer b) {
		return read(Unpooled.wrappedBuffer(b));
	}

	static void init() {
	}
}
