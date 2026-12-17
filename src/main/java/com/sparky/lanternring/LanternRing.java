package com.sparky.lanternring;

import com.sparky.lanternring.ally.ModEntities;
import com.sparky.lanternring.net.AnvilInputPayload;
import com.sparky.lanternring.net.BuildAreaPayload;
import com.sparky.lanternring.net.BuildStatePayload;
import com.sparky.lanternring.net.LanternChargePayload;
import com.sparky.lanternring.item.PowerBatteryItem;
import com.sparky.lanternring.net.LassoInputPayload;
import com.sparky.lanternring.net.DismissPayload;
import com.sparky.lanternring.net.LassoPayload;
import com.sparky.lanternring.net.GolemPayload;
import com.sparky.lanternring.net.PlaceLanternPayload;
import com.sparky.lanternring.net.PortalPayload;
import com.sparky.lanternring.net.RingFxPayload;
import com.sparky.lanternring.net.ToggleFlightPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LanternRing implements ModInitializer {
	public static final String MOD_ID = "lanternring";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** This jar's version, e.g. 2.1.73+26.3. */
	public static String version() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		RingTuning.load();
		com.sparky.lanternring.net.TuningNet.register();
		MoveGrace.register();
		MpBoot.register();
		MpCleanup.register();
		com.sparky.lanternring.boss.Bosses.init();
		com.sparky.lanternring.testview.MpScenarios.register();
		ModComponents.init();
		ModParticles.init();
		ModRegistry.init();
		ModFluids.init();
		com.sparky.lanternring.worldgen.ModWorldgen.init();
		ModEntities.init();
		com.sparky.lanternring.mob.ModMobs.init();
		com.sparky.lanternring.boneyard.BoneMobs.init();
		com.sparky.lanternring.nest.Nest.init();
		com.sparky.lanternring.corps.CorpsMobs.init();
		com.sparky.lanternring.corps.FlierHighway.init();
		com.sparky.lanternring.corps.BlueDefence.init();
		com.sparky.lanternring.carriage.Carriages.init();
		com.sparky.lanternring.cities.CityLife.init();
		com.sparky.lanternring.siege.SiegeNights.init();
		com.sparky.lanternring.mob.MobEggs.init();
		com.sparky.lanternring.zombies.Zombies.init();
		ModEffects.init();
		// 🎭 DOOMGAME: the mask and suit, his powers, the ravine cutter and the Doom boss.
		com.sparky.lanternring.doom.Doom.init();
		PayloadTypeRegistry.serverboundPlay().register(com.sparky.lanternring.net.GunInputPayload.TYPE, com.sparky.lanternring.net.GunInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(com.sparky.lanternring.net.ZmHudPayload.TYPE, com.sparky.lanternring.net.ZmHudPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(com.sparky.lanternring.net.ZmFeelPayload.TYPE, com.sparky.lanternring.net.ZmFeelPayload.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(com.sparky.lanternring.net.GunInputPayload.TYPE,
				(payload, context) -> com.sparky.lanternring.zombies.ZombieGun.input(context.player(), payload.what()));
		PayloadTypeRegistry.serverboundPlay().register(ToggleFlightPayload.TYPE, ToggleFlightPayload.CODEC);
		ModeWheel.register();
		PayloadTypeRegistry.clientboundPlay().register(RingFxPayload.TYPE, RingFxPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LassoInputPayload.TYPE, LassoInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LassoPayload.TYPE, LassoPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DismissPayload.TYPE, DismissPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AnvilInputPayload.TYPE, AnvilInputPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PlaceLanternPayload.TYPE, PlaceLanternPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LanternChargePayload.TYPE, LanternChargePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(com.sparky.lanternring.net.LanternKeyPayload.TYPE, com.sparky.lanternring.net.LanternKeyPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(com.sparky.lanternring.net.LanternFlashPayload.TYPE, com.sparky.lanternring.net.LanternFlashPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PortalPayload.TYPE, PortalPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GolemPayload.TYPE, GolemPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BuildAreaPayload.TYPE, BuildAreaPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BuildStatePayload.TYPE, BuildStatePayload.CODEC);
		// 🌙 MOONFLIGHT: fly past the build height to the moon and back.
		com.sparky.lanternring.moon.MoonFlight.register();
		RingFlight.register();
		com.sparky.lanternring.flight.slam.FlySlam.register();
		// 🩸 BULLETWOUND: rounds in the air, wounds, J's hitboxes and rates of fire.
		com.sparky.lanternring.wound.Ballistics.register();
		// 🩸 BODIES: bodies stay and react, skinning, swords that catch, the dead everywhere.
		com.sparky.lanternring.body.Bodies.register();
		// 🪚 TOOLKIT: the chainsaw, axes that chop, stick and fly, and trees that fall.
		com.sparky.lanternring.toolkit.Toolkit.register();
		com.sparky.lanternring.trees.rip.TreeRip.register();
		// ⚡ WILDPOWERS: rail spike rifle, chain harpoon, meteor drop, gravity well grenade.
		com.sparky.lanternring.powers.wild.Wild.register();
		// 🗡 SWORDARMS: sword patterns everyone sees, guard and parry, the quick knife, kneeling to skin (after BODIES).
		com.sparky.lanternring.melee.Melee.register();
		// 🥤 TOOLKIT: six drinks in their own bottles, a coin, and the vending machine that sells them.
		com.sparky.lanternring.drinks.Drinks.register();
		com.sparky.lanternring.gunbench.BenchNet.register();
		RingSlot.register();
		SuperJumps.register();
		// ⚡ SUPERSPEED: super speed on a key (the run is the client's; hits, step, chunks ahead and the slowed world here).
		com.sparky.lanternring.speed.SuperSpeed.register();
		OmegaBeams.register();
		com.sparky.lanternring.item.SwordSweeps.register();
		RamBarrier.register();
		MoveFlights.register();
		PowerLandings.register();
		CombatMoves.register();
		HitEffects.register();
		ChargeWarnings.register();
		HeldConstructs.register();
		ReplacedBlocks.register();
		Dismissal.register();
		Shockwaves.register();
		Bridges.register();
		Saws.register();
		BlastDrills.register();
		Lasso.register();
		com.sparky.lanternring.web.WebShooters.register();
		// Pass 442: Titanfall slide, speed slam, feet-first landings, pin kick, dizzy, body-type reactions.
		com.sparky.lanternring.slide.SlideSlam.register();
		com.sparky.lanternring.web.WebGrab.register();
		// TESTVIEW: /lrtest <name> plays a test beside you in your own world; tests reload with /reload.
		com.sparky.lanternring.testview.LiveTests.register();
		Anvils.register();
		HammerSlams.register();
		Deluges.register();
		FlameRings.register();
		MindLinks.register();
		CrystalPrisons.register();
		Avarice.register();
		Portals.register();
		LootGolems.register();
		BlackHoles.register();
		ChargeLight.register();
		Builds.register();
		com.sparky.lanternring.warren.WarrenEntrance.register();
		com.sparky.lanternring.warren.WarrenTunnel.register();
		com.sparky.lanternring.arena.ArenaCommand.register();
		Hope.register();
		com.sparky.lanternring.corps.FearNuke.register();
		com.sparky.lanternring.corps.DreadTrails.register();
		com.sparky.lanternring.corps.FearFrenzy.register();
		com.sparky.lanternring.corps.HoardRain.register();
		com.sparky.lanternring.corps.HopeDrop.register();
		PowerBatteryItem.register();
		LanternSlot.register();
		OrangeHorde.register();
		RedSelfDestruct.register();
		GreenFortress.register();
		UltimateDome.register();
		WhatsNew.register();
		NewThings.register();
		BlueBeacon.register();
		VioletCharm.register();
		com.sparky.lanternring.corps.RedRingBearers.register();
		com.sparky.lanternring.infinity.Infinity.register();
		com.sparky.lanternring.city.CityBlocks.register();
		com.sparky.lanternring.city.CityBuilds.register();
		com.sparky.lanternring.city.HardLightSet.register();

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(ModRegistry.PISTOL_1911);
			output.accept(ModRegistry.WEB_SHOOTER);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(ModRegistry.POWER_RING);
			output.accept(ModRegistry.POWER_BATTERY_ITEM);
			output.accept(ModRegistry.RING_FORGE_ITEM);
			output.accept(ModRegistry.GUN_BENCH_ITEM);
			output.accept(ModRegistry.SHOOTING_TARGET_ITEM);
			output.accept(ModRegistry.GREAT_BATTERY_ITEM);
			output.accept(ModRegistry.LAVA_FONT_ITEM);
			// The other Lantern Corps (see Corps).
			for (Corps corps : Corps.values()) {
				if (corps == Corps.GREEN) continue;
				output.accept(corps.ring());
				output.accept(corps.lantern());
			}
		});
		// J's jade constructs with moving ripples and a thin smoke skin. The R1 pack carries J's R2 K1 pick (dark jade fragments); Wall bricks stay bricks (J: bring back my bricks).
		// It is on by default (J couldn't find the blocks: Lunar Client may not list mod packs). The old
		// R3/R4 and 16px/64px drafts were dropped to keep the jar under 30 MB.
		FabricLoader.getInstance().getModContainer(MOD_ID).ifPresent(mod ->
				ResourceLoader.registerBuiltinPack(id("constructs_jade_r1"), mod,
						Component.literal("Lantern Ring: jade constructs R1"), PackActivationType.DEFAULT_ENABLED));
		LOGGER.info("The ring has chosen you.");
	}
}
