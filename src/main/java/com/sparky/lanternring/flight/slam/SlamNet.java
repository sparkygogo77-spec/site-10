package com.sparky.lanternring.flight.slam;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM: what every player sees, decided on the server. The flyer carries a {@link Holder} (what it holds, what it is
 * doing with it and how fast), the body a {@link Held} (who has it and how it lies); both go to everyone who sees them.
 * A {@link Fx} is one moment (a grab, a block hit, a slam, a burial) for the screen shake and sound of those close by.
 */
public final class SlamNet {
	/** The flyer's moves: grabbing, holding out in front, bracing as it drags, the slam, the dive in, letting go. */
	public static final int GRAB = 1, HOLD = 2, DRAG = 3, SLAM = 4, BURROW = 5, DROP = 6;
	/** The body's: held out (alive it struggles, dead it hangs), dragged face down, pinned in a crater or a wall, buried. */
	public static final int HELD = 1, DRAGGED = 2, PINNED = 3, BURIED = 4;

	/** On the flyer: who is held, what it is doing (since game time), its speed (blocks a tick, x100). */
	public record Holder(int body, int move, long since, int speed) {
		public static final StreamCodec<ByteBuf, Holder> STREAM = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Holder::body,
				ByteBufCodecs.VAR_INT, Holder::move,
				ByteBufCodecs.VAR_LONG, Holder::since,
				ByteBufCodecs.VAR_INT, Holder::speed,
				Holder::new);
	}

	/** On the body: who holds it (-1 none), how it lies (since), when it can move again (game time), the slam tier (-1 none). */
	public record Held(int by, int pose, long since, long until, int tier) {
		public static final StreamCodec<ByteBuf, Held> STREAM = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Held::by,
				ByteBufCodecs.VAR_INT, Held::pose,
				ByteBufCodecs.VAR_LONG, Held::since,
				ByteBufCodecs.VAR_LONG, Held::until,
				ByteBufCodecs.VAR_INT, Held::tier,
				Held::new);
	}

	public static final AttachmentType<Holder> HOLDER = AttachmentRegistry.create(LanternRing.id("flyslam_holder"), b -> b
			.syncWith(Holder.STREAM.cast(), AttachmentSyncPredicate.all()));
	public static final AttachmentType<Held> HELD_BY = AttachmentRegistry.create(LanternRing.id("flyslam_held"), b -> b
			.syncWith(Held.STREAM.cast(), AttachmentSyncPredicate.all()));

	/** One moment: kind (a move above, or 0 a block hit), the flyer, the body, where, how hard. */
	public record Fx(int kind, int flyer, int body, Vec3 at, float power) implements CustomPacketPayload {
		public static final int BLOCK = 0;
		public static final CustomPacketPayload.Type<Fx> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("flyslam_fx"));
		public static final StreamCodec<ByteBuf, Fx> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Fx::kind,
				ByteBufCodecs.VAR_INT, Fx::flyer,
				ByteBufCodecs.VAR_INT, Fx::body,
				Vec3.STREAM_CODEC, Fx::at,
				ByteBufCodecs.FLOAT, Fx::power,
				Fx::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** How many moments went out (tests). */
	public static int sent;

	private SlamNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Fx.TYPE, Fx.CODEC);
	}

	public static Holder holder(Entity e) {
		return e.getAttached(HOLDER);
	}

	public static Held held(Entity e) {
		return e.getAttached(HELD_BY);
	}

	static void send(ServerLevel level, Fx fx) {
		sent++;
		for (ServerPlayer p : PlayerLookup.around(level, fx.at(), 96)) {
			if (p.connection != null && ServerPlayNetworking.canSend(p, Fx.TYPE)) ServerPlayNetworking.send(p, fx);
		}
	}
}
