package com.sparky.lanternring.boss;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * ⚔ BOSSCOOP: what every client near a fight is told (the server holds it all): the boss's phase, who holds its aggro,
 * whether its weak point is open, its ward and how far the seals or rings have got, who it holds and who broke free, and
 * the tell under way (its name, how long, its colour), so each client draws the same fight. And each downed player's
 * bleed and lift.
 */
public final class BossNet {
	private BossNet() {
	}

	public record State(int boss, String plan, int phase, int phases, String phaseKey, int holder, boolean weak, int lock, int seals,
			int sealProgress, int ringProgress, int ringHave, int ringNeed, int grabbed, int freed, int stagger, String tell, int tellLeft,
			int tellTotal, int rgb, boolean over) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(LanternRing.id("boss_state"));
		public static final StreamCodec<FriendlyByteBuf, State> CODEC = CustomPacketPayload.codec(State::write, State::read);

		private void write(FriendlyByteBuf b) {
			b.writeVarInt(boss);
			b.writeUtf(plan);
			b.writeVarInt(phase);
			b.writeVarInt(phases);
			b.writeUtf(phaseKey);
			b.writeVarInt(holder);
			b.writeBoolean(weak);
			b.writeVarInt(lock);
			b.writeVarInt(seals);
			b.writeVarInt(sealProgress);
			b.writeVarInt(ringProgress);
			b.writeVarInt(ringHave);
			b.writeVarInt(ringNeed);
			b.writeVarInt(grabbed);
			b.writeVarInt(freed);
			b.writeVarInt(stagger);
			b.writeUtf(tell);
			b.writeVarInt(tellLeft);
			b.writeVarInt(tellTotal);
			b.writeInt(rgb);
			b.writeBoolean(over);
		}

		private static State read(FriendlyByteBuf b) {
			return new State(b.readVarInt(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readVarInt(), b.readBoolean(), b.readVarInt(),
					b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
					b.readUtf(), b.readVarInt(), b.readVarInt(), b.readInt(), b.readBoolean());
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** A downed player: bleed ticks left of the whole, lift progress of the whole, who is lifting (-1), and a stand-up. */
	public record DownedState(int player, boolean down, int bleed, int bleedTotal, int lift, int liftTotal, int lifter, boolean stoodUp)
			implements CustomPacketPayload {
		public static final Type<DownedState> TYPE = new Type<>(LanternRing.id("downed_state"));
		public static final StreamCodec<FriendlyByteBuf, DownedState> CODEC = CustomPacketPayload.codec(DownedState::write, DownedState::read);

		private void write(FriendlyByteBuf b) {
			b.writeVarInt(player);
			b.writeBoolean(down);
			b.writeVarInt(bleed);
			b.writeVarInt(bleedTotal);
			b.writeVarInt(lift);
			b.writeVarInt(liftTotal);
			b.writeVarInt(lifter);
			b.writeBoolean(stoodUp);
		}

		private static DownedState read(FriendlyByteBuf b) {
			return new DownedState(b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean());
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DownedState.TYPE, DownedState.CODEC);
	}

	private static int id(ServerLevel level, java.util.@org.jspecify.annotations.Nullable UUID u) {
		if (u == null) return -1;
		Player p = level.getPlayerByUUID(u);
		return p == null ? -1 : p.getId();
	}

	public static State of(BossFight f, ServerLevel level) {
		BossPlan.Phase ph = f.now();
		boolean ringLock = f.warded && ph.lock() == BossPlan.Lock.RINGS;
		int need = BossSettings.solo() && f.standing(level).size() <= 1 ? 1 : (int) BossSettings.get("ringsNeeded");
		return new State(f.boss.getId(), f.plan.id(), f.phase, f.plan.phases().size(), ph.key(), id(level, f.holder), f.engaged() && !f.over() && f.weakOpen(level),
				f.warded ? ph.lock().ordinal() : 0, f.sealsMask(level), f.sealProgress(), ringLock ? f.ringProgress() : 0, ringLock ? f.fullRings(level).size() : 0, need,
				id(level, f.grabbed), level.getGameTime() - f.freedAt < 20 ? id(level, f.freed) : -1, f.stagger, f.tell == null ? "" : f.tell.id(), f.tellLeft,
				f.tell == null ? 0 : f.tell.windup(), f.tell == null ? f.plan.colour() : f.tell.rgb(), f.over() || !f.boss.isAlive());
	}

	/** To every player within reach of the fight. */
	public static void send(BossFight f, ServerLevel level) {
		if (!f.engaged()) return;
		State s = of(f, level);
		double r = f.plan.radius() * 2 + 48;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(f.boss) < Mth.square(r) && ServerPlayNetworking.canSend(p, State.TYPE)) ServerPlayNetworking.send(p, s);
		}
	}

	static void tell(BossFight f, ServerLevel level) {
		send(f, level);
	}

	public static void downed(ServerPlayer about, DownedState s) {
		if (!(about.level() instanceof ServerLevel level)) return;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(about) < 160 * 160 && ServerPlayNetworking.canSend(p, DownedState.TYPE)) ServerPlayNetworking.send(p, s);
		}
	}
}
