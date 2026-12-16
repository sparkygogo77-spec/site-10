package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import io.netty.buffer.ByteBuf;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH: what goes between the bench's screen and the server. */
public final class BenchNet {
	/** To the player: open the bench here. */
	public record Open(BlockPos pos) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Open> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("bench_open"));
		public static final StreamCodec<ByteBuf, Open> CODEC = BlockPos.STREAM_CODEC.map(Open::new, Open::pos);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * To the server: one change ({@link GunBench#apply}), to the gun on the bench at {@code pos} or, when {@code held}, the one in
	 * hand; or {@code take} it, {@code shoot} with it on the lane, {@code lane} up or down.
	 */
	public record Act(BlockPos pos, boolean held, String what, String value) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Act> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("bench_act"));
		public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Act::pos, ByteBufCodecs.BOOL, Act::held,
				ByteBufCodecs.stringUtf8(48), Act::what, ByteBufCodecs.stringUtf8(48), Act::value, Act::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private static final double REACH = 40;

	private BenchNet() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (a, ctx) -> act(ctx.player(), a));
	}

	public static void act(ServerPlayer p, Act a) {
		if (p.isSpectator() || !p.isAlive()) return;
		GunBenchBlockEntity bench = !a.held && p.distanceToSqr(Vec3.atCenterOf(a.pos)) < REACH * REACH && p.level().isLoaded(a.pos)
				&& p.level().getBlockEntity(a.pos) instanceof GunBenchBlockEntity b ? b : null;
		if (bench == null && !a.held) return;
		switch (a.what) {
			case "take" -> {
				if (bench != null) bench.give(p);
				return;
			}
			case "lane" -> {
				if (bench == null || !p.mayBuild()) return;
				if (bench.hasLane()) {
					FiringLane.clear(p.level(), bench);
					bench.changed();
				} else if (!FiringLane.build(p.level(), bench)) p.sendSystemMessage(Component.translatable("message.lanternring.no_lane"));
				return;
			}
			case "shoot" -> {
				if (bench != null) shoot(p, bench);
				return;
			}
			case "gallery" -> {
				// 🧪 GUNLAB: every version of this gun on show in his world, and him put in front of them.
				if (p.mayBuild()) GunGallery.show(p, a.value);
				return;
			}
			default -> {
			}
		}
		ItemStack stack = bench != null ? bench.gun() : p.getMainHandItem();
		GunBench.Did did = GunBench.apply(stack, HitSettings.SERVER, WoundNet.mayEdit(p), a.what, a.value);
		if (bench != null) bench.changed();
		if (did == GunBench.Did.SETTINGS) {
			HitSettings.SERVER.save();
			WoundNet.sendAll(p.level().getServer());
		} else if (did == GunBench.Did.NOTHING) WoundNet.send(p);
	}

	/** The gun in his hand, him on the line and the targets before him. */
	private static void shoot(ServerPlayer p, GunBenchBlockEntity b) {
		boolean lane = b.hasLane() || p.mayBuild() && FiringLane.build(p.level(), b);
		b.give(p);
		if (!lane) {
			p.sendSystemMessage(Component.translatable("message.lanternring.no_lane"));
			return;
		}
		Vec3 at = FiringLane.stand(b);
		p.teleportTo(p.level(), at.x, at.y, at.z, Set.of(), b.getBlockState().getValue(GunBenchBlock.FACING).getOpposite().toYRot(), 0, true);
	}
}
