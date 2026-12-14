package com.sparky.lanternring.sea;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/** What depth itself does. Only in our own sea zones, so a world without them is never touched. */
public final class DeepWater {
	private DeepWater() {
	}

	/** One of the dark zones (twilight and below) of a new world. */
	public static boolean deepZone(Holder<Biome> b) {
		return DeepSeasBiomeSource.DEEP.stream().anyMatch(b::is);
	}

	/** 0 at the top of the twilight, 1 on the trench floor; 0 anywhere that is not our deep water. */
	public static float depth(Level level, LivingEntity e) {
		double y = e.getEyeY();
		if (y >= DeepSeasBiomeSource.TWILIGHT_TOP || !e.isInWater() || !deepZone(level.getBiome(e.blockPosition()))) return 0;
		return (float) Math.min(1, (DeepSeasBiomeSource.TWILIGHT_TOP - y) / 85.0);
	}

	/** The weight of the water does not bother these. */
	public static boolean proof(LivingEntity e) {
		return e.hasEffect(MobEffects.WATER_BREATHING) || e.hasEffect(MobEffects.CONDUIT_POWER)
				|| e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator() || p.getInventory().contains(s -> s.is(SeaMobs.DEEP_STAR)));
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (!p.isUnderWater()) continue;
				float d = depth(p.level(), p);
				if (d <= 0) continue;
				if (d > 0.35f) WhatsNew.done(p, "sea_deep");
				// Below the twilight each breath is dearer: half as long again in the abyss, twice as fast in the trenches.
				if (proof(p) || p.getAirSupply() <= 0) continue;
				if (p.getEyeY() < DeepSeasBiomeSource.TRENCH_TOP ? true : p.getEyeY() < DeepSeasBiomeSource.ABYSS_TOP && p.tickCount % 2 == 0) p.setAirSupply(p.getAirSupply() - 1);
			}
		});
	}
}
