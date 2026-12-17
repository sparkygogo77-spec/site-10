package com.sparky.lanternring.test;

import com.sparky.lanternring.ShiftKey;
import com.sparky.lanternring.guns.wild.ChainHarpoonItem;
import com.sparky.lanternring.guns.wild.GravityGrenade;
import com.sparky.lanternring.guns.wild.Harpoon;
import com.sparky.lanternring.guns.wild.RailRifleItem;
import com.sparky.lanternring.guns.wild.RailSpike;
import com.sparky.lanternring.powers.wild.MeteorDrop;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS: each of the four with two mock players. The rail spike goes through glass and a husk and pins it to the log wall
 * behind, and pins the friend for a moment then lets go; the harpoon reels a pig in and flails it into another, pulls the friend
 * in, and reels its holder to a wall; the meteor drop craters the ground with thrown block chunks, flips the pigs and hurts the
 * friend but not the diver; the gravity well holds pigs, items, the friend and torn-up blocks in a ball and flings them; a test
 * world gets every new thing on the ground. The tests stand in for each player's client where the game would: a moved player
 * goes where their motion takes them. Each test on its own ground far from the rest.
 */
public class WildPowersServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** Its own ground: stone with a deep dirt top, open air above, chunks kept loaded; returns the floor's middle (air above). */
	private static synchronized BlockPos ground(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		WildSettings.defaults();
		BlockPos o = new BlockPos(-66008 - 160 * made++, 150, -46008);
		for (int x = (o.getX() - 48) >> 4; x <= (o.getX() + 48) >> 4; x++) for (int z = (o.getZ() - 48) >> 4; z <= (o.getZ() + 48) >> 4; z++) level.setChunkForced(x, z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-20, -8, -20), o.offset(20, 40, 20)))
			level.setBlock(p, p.getY() < o.getY() - 5 ? Blocks.STONE.defaultBlockState() : p.getY() < o.getY() ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
		level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(o).inflate(40), e -> !(e instanceof ServerPlayer)).forEach(e -> e.discard());
		return o;
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, float yaw, float pitch, ItemStack hold) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.snapTo(at.x, at.y, at.z, yaw, pitch);
		p.setItemInHand(InteractionHand.MAIN_HAND, hold);
		return p;
	}

	private static Mob mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 at) {
		Mob m = type.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, 0, 0);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
	}

	/** Looks {@code p} at a point. */
	private static void lookAt(ServerPlayer p, Vec3 to) {
		Vec3 d = to.subtract(p.getEyePosition());
		float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90;
		float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
		p.snapTo(p.getX(), p.getY(), p.getZ(), yaw, pitch);
	}

	/** What a player's own client does with the motion the server sent: moves them by it, gravity and all. */
	private static void client(ServerPlayer p) {
		Vec3 v = p.getDeltaMovement();
		p.setPos(p.position().add(v));
		p.setDeltaMovement(v.add(0, -0.08, 0).scale(0.98));
	}

	/** The rail: through glass, through a husk, pinned to the log wall behind; the friend pinned, then let go. */
	@GameTest(maxTicks = 200)
	public void railSpikePinsMobAndFriend(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int x = -4; x <= 6; x++) for (int y = 0; y < 5; y++) level.setBlock(o.offset(x, y, -8), Blocks.OAK_LOG.defaultBlockState(), 2);
		level.setBlock(o.offset(0, 1, 1), Blocks.GLASS.defaultBlockState(), 2);
		ServerPlayer p1 = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 4.5), 180, 0, new ItemStack(Wild.RAIL_RIFLE));
		ServerPlayer p2 = player(h, new Vec3(o.getX() + 4.5, o.getY(), o.getZ() - 6.2), 0, 0, new ItemStack(Wild.RAIL_RIFLE));
		p2.setAbsorptionAmount(40);
		Mob husk = mob(level, EntityTypes.HUSK, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 4.5));
		husk.setNoAi(true);
		float hp = husk.getHealth();
		RailRifleItem.Shot[] shots = new RailRifleItem.Shot[2];
		h.runAtTickTime(2, () -> {
			Vec3 at = husk.getBoundingBox().getCenter();
			shots[0] = RailRifleItem.fire(level, p1, p1.getEyePosition(), at.subtract(p1.getEyePosition()));
			check(h, shots[0].hit() == husk, "the spike missed the husk (hit " + shots[0].hit() + ")");
			check(h, shots[0].pierced() >= 1 && level.getBlockState(o.offset(0, 1, 1)).isAir(), "it did not punch through the glass");
			check(h, shots[0].pinned() && shots[0].spike() != null, "the husk was not pinned");
			check(h, husk.getHealth() < hp, "the husk was not hurt");
		});
		h.runAtTickTime(4, () -> {
			Vec3 at = p2.getBoundingBox().getCenter();
			shots[1] = RailRifleItem.fire(level, p1, p1.getEyePosition(), at.subtract(p1.getEyePosition()));
			check(h, shots[1].hit() == p2 && shots[1].pinned(), "the friend was not hit and pinned (hit " + shots[1].hit() + ")");
			check(h, p2.getAbsorptionAmount() < 40, "the friend was not hurt");
			check(h, WildFx.SENT.getOrDefault(WildFx.PINNED, 0) > 0, "the friend's client was not told they are pinned");
		});
		h.runAtTickTime(14, () -> check(h, Math.abs(p2.getZ() - (o.getZ() - 7 + 0.36)) < 0.35, "the friend is not held on the wall (z " + p2.getZ() + ")"));
		h.runAtTickTime(60, () -> {
			double face = o.getZ() - 7;
			check(h, husk.isAlive() || com.sparky.lanternring.body.Corpses.is(husk), "the husk's body is gone");
			check(h, Math.abs(husk.getZ() - (face + husk.getBbWidth() * 0.5 + 0.06)) < 0.3, "the husk is not on the wall (z " + husk.getZ() + ", wall " + face + ")");
			check(h, husk.getY() > o.getY() - 0.05 && husk.getY() < o.getY() + 1.2, "the husk is not hanging where it was hit (y " + husk.getY() + ")");
			check(h, shots[1].spike().pinned() < 0, "the friend was never let go");
			check(h, shots[0].spike().pinned() == husk.getId(), "the husk fell off its spike");
			check(h, shots[0].spike().heat(0) > 0.5f, "the hole is not hot");
			check(h, p2.getMainHandItem().is(Wild.RAIL_RIFLE), "the friend's rifle changed");
			h.succeed();
		});
	}

	/** The harpoon: a pig reeled in, then swung round as a flail into another pig. */
	@GameTest(maxTicks = 200)
	public void harpoonReelsAndFlails(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		ServerPlayer p1 = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0, new ItemStack(Wild.CHAIN_HARPOON));
		ServerPlayer p2 = player(h, new Vec3(o.getX() + 8.5, o.getY(), o.getZ() + 8.5), 0, 0, new ItemStack(Wild.CHAIN_HARPOON));
		Mob pig = mob(level, EntityTypes.PIG, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 11.5));
		Mob victim = mob(level, EntityTypes.PIG, new Vec3(o.getX() + 3.0, o.getY(), o.getZ() + 0.5));
		victim.setNoAi(true);
		float vh = victim.getHealth();
		Harpoon[] hp = new Harpoon[1];
		h.runAtTickTime(1, () -> {
			lookAt(p1, pig.getBoundingBox().getCenter());
			hp[0] = ChainHarpoonItem.fire(level, p1);
		});
		h.runAtTickTime(15, () -> check(h, hp[0].state() == Harpoon.IN_BODY && hp[0].hookedId() == pig.getId(), "the harpoon did not hook the pig (state " + hp[0].state() + ")"));
		for (int t = 16; t < 60; t++) h.runAtTickTime(t, () -> hp[0].reel());
		h.runAtTickTime(62, () -> check(h, pig.distanceTo(p1) < 4, "the pig was not reeled in (" + pig.distanceTo(p1) + " away)"));
		// Swing the view round fast: the pig goes round on the chain and smashes the other one.
		for (int t = 64; t < 110; t++) h.runAtTickTime(t, () -> p1.snapTo(p1.getX(), p1.getY(), p1.getZ(), p1.getYRot() + 24, 0));
		h.runAtTickTime(112, () -> {
			check(h, victim.getHealth() < vh, "the flail never hit the other pig");
			check(h, WildFx.SENT.getOrDefault(WildFx.TUMBLE, 0) > 0, "the struck pig was not thrown over");
			check(h, p2.getMainHandItem().is(Wild.CHAIN_HARPOON) && ChainHarpoonItem.out(p2) == null, "the friend's harpoon was touched");
			h.succeed();
		});
	}

	/** The harpoon on a friend pulls them in; on a wall it pulls its holder there. */
	@GameTest(maxTicks = 200)
	public void harpoonPullsFriendAndClimbs(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int x = 6; x <= 10; x++) for (int y = 0; y < 8; y++) level.setBlock(o.offset(x, y, -14), Blocks.STONE.defaultBlockState(), 2);
		ServerPlayer p1 = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0, new ItemStack(Wild.CHAIN_HARPOON));
		ServerPlayer p2 = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 10.5), 0, 0, new ItemStack(Wild.CHAIN_HARPOON));
		Harpoon[] a = new Harpoon[2];
		h.runAtTickTime(1, () -> {
			lookAt(p1, p2.getBoundingBox().getCenter());
			a[0] = ChainHarpoonItem.fire(level, p1);
		});
		h.runAtTickTime(12, () -> check(h, a[0].hookedId() == p2.getId(), "the friend was not hooked (state " + a[0].state() + ")"));
		for (int t = 13; t < 50; t++) h.runAtTickTime(t, () -> {
			a[0].reel();
			client(p2);
			if (p2.getY() < o.getY()) p2.setPos(p2.getX(), o.getY(), p2.getZ());
		});
		h.runAtTickTime(52, () -> check(h, p2.distanceTo(p1) < 5, "the friend was not pulled in (" + p2.distanceTo(p1) + " away)"));
		h.runAtTickTime(54, () -> {
			// Now the friend harpoons the wall and reels up to it.
			p2.snapTo(o.getX() + 8.5, o.getY(), o.getZ() - 2.5, 0, 0);
			lookAt(p2, Vec3.atCenterOf(o.offset(8, 5, -14)));
			a[1] = ChainHarpoonItem.fire(level, p2);
		});
		for (int t = 64; t < 120; t++) h.runAtTickTime(t, () -> {
			if (a[1].state() != Harpoon.IN_BLOCK) return;
			a[1].reel();
			client(p2);
		});
		h.runAtTickTime(122, () -> {
			check(h, a[1].state() == Harpoon.IN_BLOCK, "the harpoon did not bite the wall (state " + a[1].state() + ")");
			check(h, p2.position().distanceTo(a[1].position()) < 3.5, "the friend did not reel to the wall (" + p2.position().distanceTo(a[1].position()) + " away)");
			h.succeed();
		});
	}

	/** The meteor: a dive from 30 up, a crater of thrown chunks, pigs flipped, the friend hurt, the diver not. */
	@GameTest(maxTicks = 300)
	public void meteorDropCraters(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		ServerPlayer p1 = player(h, new Vec3(o.getX() + 0.5, o.getY() + 30, o.getZ() + 0.5), 0, 80, new ItemStack(Wild.METEOR_CORE));
		ServerPlayer p2 = player(h, new Vec3(o.getX() + 6.5, o.getY(), o.getZ() + 0.5), 0, 0, ItemStack.EMPTY);
		p2.setAbsorptionAmount(40);
		Mob near = mob(level, EntityTypes.PIG, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 4.5));
		Mob far = mob(level, EntityTypes.PIG, new Vec3(o.getX() - 8.5, o.getY(), o.getZ() + 0.5));
		MeteorDrop.last = null;
		boolean listed = level.getServer().getPlayerList().getPlayers().contains(p1);
		ShiftKey.set(p1, true);
		float hp1 = p1.getHealth();
		double[] y0 = {0, 0};
		h.runAtTickTime(1, () -> {
			y0[0] = near.getY();
			y0[1] = far.getY();
		});
		for (int t = 2; t < 80; t++) h.runAtTickTime(t, () -> {
			if (MeteorDrop.last != null) return;
			if (!listed) MeteorDrop.tick(p1);
			client(p1);
		});
		h.runAtTickTime(30, () -> check(h, MeteorDrop.last != null || MeteorDrop.dive(p1) != null, "no dive started from 30 up with Shift held"));
		h.runAtTickTime(82, () -> {
			MeteorDrop.Landing l = MeteorDrop.last;
			check(h, l != null, "the dive never landed");
			check(h, l.fallen() > 20, "fell only " + l.fallen());
			check(h, l.radius() >= 3, "crater radius only " + l.radius());
			check(h, l.chunks() >= 10, "only " + l.chunks() + " chunks thrown");
			check(h, level.getBlockState(o.below()).isAir() || level.getBlockState(o.below(2)).isAir(), "no crater under the landing");
			check(h, !level.getEntitiesOfClass(FallingBlockEntity.class, new AABB(o).inflate(30)).isEmpty() || l.chunks() > 0, "no flying chunks");
			check(h, near.getY() > y0[0] + 0.5 || near.getDeltaMovement().y > 0.1 || !near.isAlive(), "the near pig was not thrown up");
			check(h, p2.getAbsorptionAmount() < 40, "the friend was not hurt by the shockwave");
			check(h, p1.getHealth() >= hp1, "the diver took damage");
			ShiftKey.set(p1, false);
			h.succeed();
		});
	}

	/** The well: pigs, items, blocks and the friend into a ball, then all flung out. */
	@GameTest(maxTicks = 300)
	public void gravityWellPullsAndFlings(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.setBlock(o.offset(x, -1, z), Blocks.SAND.defaultBlockState(), 2);
		ServerPlayer p1 = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 12.5), 180, 0, new ItemStack(Wild.GRAVITY_GRENADE_ITEM, 4));
		ServerPlayer p2 = player(h, new Vec3(o.getX() + 5.5, o.getY(), o.getZ() + 0.5), 0, 0, ItemStack.EMPTY);
		List<Mob> pigs = List.of(mob(level, EntityTypes.PIG, new Vec3(o.getX() - 4.5, o.getY(), o.getZ() + 0.5)),
				mob(level, EntityTypes.PIG, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 5.5)),
				mob(level, EntityTypes.PIG, new Vec3(o.getX() + 3.5, o.getY(), o.getZ() - 3.5)));
		for (int i = 0; i < 4; i++) level.addFreshEntity(new ItemEntity(level, o.getX() - 2 + i, o.getY() + 0.2, o.getZ() + 4, new ItemStack(Items.COBBLESTONE)));
		GravityGrenade[] g = new GravityGrenade[1];
		h.runAtTickTime(1, () -> {
			g[0] = new GravityGrenade(level, p1, new ItemStack(Wild.GRAVITY_GRENADE_ITEM));
			g[0].setPos(o.getX() + 0.5, o.getY() + 3, o.getZ() + 0.5);
			g[0].shoot(0, -1, 0, 0.6f, 0);
			level.addFreshEntity(g[0]);
		});
		for (int t = 2; t < 140; t++) h.runAtTickTime(t, () -> client(p2));
		h.runAtTickTime(20, () -> check(h, g[0].armed(), "the grenade never opened"));
		h.runAtTickTime(70, () -> {
			Vec3 c = g[0].center();
			for (Mob m : pigs) check(h, m.getBoundingBox().getCenter().distanceTo(c) < WildSettings.wellBall + 2, "a pig is not in the ball (" + m.getBoundingBox().getCenter().distanceTo(c) + " away)");
			check(h, p2.getBoundingBox().getCenter().distanceTo(c) < WildSettings.wellBall + 2.5, "the friend is not in the ball (" + p2.getBoundingBox().getCenter().distanceTo(c) + " away)");
			long blocks = g[0].held().stream().filter(e -> e instanceof FallingBlockEntity).count();
			check(h, blocks >= 5, "only " + blocks + " blocks torn up");
			long items = g[0].held().stream().filter(e -> e instanceof ItemEntity).count();
			check(h, items >= 3, "only " + items + " items pulled in");
		});
		Vec3[] c = new Vec3[1];
		h.runAtTickTime(100, () -> {
			c[0] = g[0].center();
			check(h, g[0].flung > 8, "the fling threw only " + g[0].flung);
		});
		h.runAtTickTime(112, () -> {
			int out = 0;
			for (Mob m : pigs) if (m.getBoundingBox().getCenter().distanceTo(c[0]) > WildSettings.wellBall + 3) out++;
			check(h, out >= 2, "only " + out + " pigs were flung out");
			check(h, p2.getBoundingBox().getCenter().distanceTo(c[0]) > WildSettings.wellBall + 3, "the friend was not flung out");
			h.succeed();
		});
	}

	/** A test world gets every new thing lying at spawn. */
	@GameTest(maxTicks = 20)
	public void testWorldGetsEveryNewThing(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		int[] n = new int[1];
		// Laid once the forced chunks are ticking (an item added to a chunk still loading is lost).
		h.runAtTickTime(10, () -> n[0] = Wild.lay(level, o));
		h.runAtTickTime(14, () -> {
			List<ItemEntity> laid = level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(12));
			laid.removeIf(e -> Wild.kit().stream().noneMatch(k -> e.getItem().is(k.getItem())));
			check(h, n[0] == Wild.kit().size() && laid.size() >= n[0], "laid " + laid.size() + " of " + n[0]);
			for (ItemStack want : Wild.kit()) check(h, laid.stream().anyMatch(e -> e.getItem().is(want.getItem())), "missing " + want);
			check(h, laid.stream().allMatch(e -> e.getY() >= o.getY() - 0.3 && e.getY() < o.getY() + 1), "something is not lying on the ground");
			h.succeed();
		});
	}

	/** The rail spike is an entity of its own (the game can make one from its type). */
	@GameTest(maxTicks = 5)
	public void spikeIsAnEntity(GameTestHelper h) {
		check(h, Wild.RAIL_SPIKE_ENTITY.create(h.getLevel(), EntitySpawnReason.COMMAND) instanceof RailSpike, "the rail spike is not its own entity");
		h.succeed();
	}
}
