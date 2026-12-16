package com.sparky.lanternring.cities;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.Plot.Spot;
import com.sparky.lanternring.corps.CorpsVillager;
import com.sparky.lanternring.corps.VillagerMoves.Act;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Somebody who lives in a city: he has a bed, work, a purse and things he is short of, and decides from those what to do
 * next. How good he is at his trade is a number only the server knows. It is never sent or shown; it is in what he sells.
 */
public class Townsman extends CorpsVillager {
	private long city;
	private int bed = -1, work = -1, counter = -1, skill, coins = 6;
	/** shop, stall, porter, lamps, wizard or folk; and the trade he follows or the good he sells. */
	private String role = "folk", trade = "";
	private final Map<String, Integer> pantry = new HashMap<>();

	// What he is doing now; after a restart he simply decides again.
	private String errand = "", good = "";
	private int stage, stay, afraid, repath, stuck, restless;
	private @Nullable Spot goal;
	private double lastX, lastZ;
	private boolean climbing;
	// CITIES2: the bell. What he holds, whom he is after, where he shoots from; and what he is thinking, which you can read by looking at him.
	boolean armed;
	int guardCd;
	net.minecraft.world.entity.@Nullable LivingEntity foe;
	@Nullable Spot post;
	private String thought = "";

	public Townsman(EntityType<? extends Townsman> type, Level level) {
		super(type, level);
		goalSelector.addGoal(1, new OpenDoorGoal(this, true));
		getNavigation().setCanOpenDoors(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return CorpsVillager.createAttributes().add(Attributes.FOLLOW_RANGE, 96);
	}

	/** Makes him who he is. Market folk are small; everyone differs a little. */
	void settle(Town town, String role, String trade, String outfit, int bed, int work, int counter, int skill) {
		this.city = town.city.key();
		this.role = role;
		this.trade = trade;
		this.bed = bed;
		this.work = work;
		this.counter = counter;
		this.skill = skill;
		setCorps(Corps.BLUE);
		setCustomName(null);
		setCustomNameVisible(false);
		if (!outfit.isEmpty()) {
			var jobs = level().registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION);
			// Level 5 only so the game never promotes him; nobody is shown it and it says nothing about his skill.
			setVillagerData(getVillagerData().withProfession(jobs.getOrThrow(ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.withDefaultNamespace(outfit)))).withLevel(5));
		}
		var size = getAttribute(Attributes.SCALE);
		if (size != null) size.setBaseValue((role.equals("stall") ? 0.76 : 0.94) + random.nextDouble() * 0.1);
	}

	/** City folk have their own errands; no carriage or crew takes them along. */
	@Override
	public boolean freeToTravel() {
		return false;
	}

	public String role() {
		return role;
	}

	public String trade() {
		return trade;
	}

	/** 0 ordinary, 1 good, 2 fine, 3 great. Server only. */
	public int skill() {
		return skill;
	}

	public String errand() {
		return errand;
	}

	public long cityKey() {
		return city;
	}

	public int coins() {
		return coins;
	}

	/** What he is thinking now, in his own words. Never his skill. */
	public String thought() {
		return thought;
	}

	void think(String s) {
		thought = s;
	}

	public boolean armed() {
		return armed;
	}

	boolean walkTo(Spot s, double speed) {
		return go(s, speed);
	}

	// ---- the day ------------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		Town town = CityLife.town(level, city);
		if (town == null) return;
		if (getTradingPlayer() != null) {
			getNavigation().stop();
			doing(Act.TALK);
			return;
		}
		if (town.alarm) {
			if (Defence.step(this, town, level)) return;
			afraid = Math.max(afraid, 60);
		} else if (armed) Defence.disarm(this);
		if (!town.alarm && tickCount % 40 == 0 && getHealth() < getMaxHealth()) heal(1);
		if (tickCount % 20 == getId() % 20 && afraid < 60 && !level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(11, 4, 11), m -> m.isAlive() && m.hasLineOfSight(this)).isEmpty()) afraid = 240;
		if (afraid > 0) afraid--;
		long t = level.getOverworldClockTime() % 24000;
		int own = Math.floorMod(getId() * 37, 700);
		boolean night = t > 12500 + own || t < own / 2;
		if (night && !errand.equals("lamps") && !errand.equals("wonder") || afraid > 0) {
			sleepAt(town);
			return;
		}
		if (isSleeping()) {
			stopSleeping();
			errand = "";
		}
		if (stay > 0) {
			stay--;
			if (stay == 0) finish(town, level);
			return;
		}
		if (goal == null) decide(town, level, t);
		else if (go(goal, afraid > 0 ? 0.9 : carrying() ? 0.5 : 0.58)) arrive(town);
	}

	private boolean carrying() {
		return !getMainHandItem().isEmpty();
	}

	private void sleepAt(Town town) {
		Spot b = town.spot(bed);
		if (b == null || isSleeping()) return;
		if (!errand.equals("home")) {
			errand = "home";
			stay = 0;
			goal = null;
			setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			if (role.equals("stall")) town.close(trade);
			think(afraid > 0 ? "Not out there. Home, and bar the door." : "Late. Home.");
		}
		doing(Act.NONE);
		if (go(b, afraid > 0 ? 0.9 : 0.6) && afraid == 0) {
			BlockPos at = town.pos(b);
			if (level().getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.BedBlock) startSleeping(at);
		}
	}

	/** Picks the next errand from what he is and what he lacks. */
	private void decide(Town town, ServerLevel level, long t) {
		doing(Act.NONE);
		stage = 0;
		good = "";
		switch (role) {
			case "stall" -> set("sell", town.spot(counter));
			case "shop" -> {
				// An hour at the bench, an hour at the counter.
				boolean bench = (t / 900 + getId()) % 2 == 0 && work >= 0;
				set(bench ? "work" : "serve", town.spot(bench ? work : counter));
			}
			case "porter" -> {
				good = town.shortest();
				set("fetch", town.random(random.nextBoolean() ? "garden" : "work", random));
			}
			case "lamps" -> {
				Spot lamp = t > 11600 && !town.wizardLights() ? town.darkLamp(blockPosition()) : null;
				if (lamp != null) set("lamps", lamp);
				else folk(town);
			}
			case "wizard" -> {
				if (t > 11300 && t < 12600 && !town.lampsDone()) set("wonder", town.first("cathedral", "well"));
				else if (t > 4500 && t < 5400 && town.whaleToday()) set("whale", town.first("well", "well"));
				else if (skill == 3 && town.broken() != null) set("mend", town.broken());
				else set(restless++ % 3 == 1 ? "stroll" : "work", restless % 3 == 2 ? town.first("cathedral", "well") : town.spot(work));
			}
			default -> folk(town);
		}
	}

	/** Buys what the house is short of if he can pay, else earns. */
	private void folk(Town town) {
		String need = null;
		int least = 3;
		for (String g : town.stock.keySet()) {
			int have = pantry.getOrDefault(g, Math.floorMod(getId() + g.hashCode(), 3));
			if (have < least && town.stock.get(g) > 0 && town.price(g) <= coins && town.selling(g)) {
				least = have;
				need = g;
			}
		}
		if (need != null) {
			good = need;
			set("buy", town.first("buyer:" + need, "well"));
		} else if (coins < 5) set("earn", town.random("garden", random));
		else set("stroll", town.random(random.nextInt(3) == 0 ? "well" : random.nextInt(3) == 0 && !town.kind("walk").isEmpty() ? "walk" : "customer", random));
	}

	private void set(String what, @Nullable Spot where) {
		Town town = CityLife.town((ServerLevel) level(), city);
		think(switch (what) {
			case "sell" -> "Set out the " + trade + " before the crowd comes.";
			case "work" -> role.equals("wizard") ? "Read first. Then try it again, slower." : "Bench work. It's better done slowly.";
			case "serve" -> "Somebody will want something. Back to the counter.";
			case "fetch" -> "The " + good + " stall is nearly bare. I'll bring more.";
			case "buy" -> "We're short of " + good + " at home." + (town != null ? " It's " + town.price(good) + " today." : "");
			case "earn" -> "No coin left. The gardens pay a little.";
			case "lamps" -> "Dark soon. The lamps.";
			case "wonder" -> "Dusk. Let's see if it works tonight.";
			case "whale" -> "The well. Today, I think.";
			case "mend" -> "Something's broken. I can put it back.";
			default -> where != null && where.kind().equals("walk") ? "Up on the bridge. You can see the whole street from there." : "Nothing needed. A walk, then.";
		});
		errand = what;
		goal = where;
		stuck = repath = 0;
		if (where == null) stay = 60;
	}

	private void arrive(Town town) {
		switch (errand) {
			case "sell" -> {
				town.open(trade);
				stay = 100;
				doing(town.customerAt(trade) ? Act.TRADE : Act.NONE);
			}
			case "work" -> {
				doing(Act.WORK);
				stay = role.equals("wizard") ? 300 : 260;
			}
			case "serve" -> stay = 200;
			case "fetch" -> {
				doing(stage == 0 ? Act.WORK : Act.TALK);
				stay = stage == 0 ? 60 : 30;
			}
			case "buy" -> {
				doing(stage == 0 ? Act.TALK : Act.NONE);
				stay = stage == 0 ? 50 : 10;
			}
			case "earn" -> {
				doing(Act.WORK);
				stay = 160;
			}
			case "lamps" -> {
				doing(Act.WAVE);
				stay = 12;
			}
			case "wonder", "whale", "mend" -> {
				doing(Act.CHEER);
				stay = 50;
			}
			default -> {
				stay = 80 + random.nextInt(120);
				doing(!level().getEntitiesOfClass(Townsman.class, getBoundingBox().inflate(2.5), o -> o != this).isEmpty() ? Act.TALK : Act.NONE);
			}
		}
	}

	private void finish(Town town, ServerLevel level) {
		switch (errand) {
			case "fetch" -> {
				if (stage++ == 0) {
					setItemInHand(InteractionHand.MAIN_HAND, town.goods(good));
					goal = town.first("buyer:" + good, "well");
					return;
				}
				setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				town.deliver(good, 4);
				coins++;
			}
			case "buy" -> {
				if (stage++ == 0) {
					int price = town.price(good);
					if (coins < price || !town.selling(good) || !town.take(good)) break;
					coins -= price;
					town.paid(good, price);
					setItemInHand(InteractionHand.MAIN_HAND, town.goods(good));
					goal = town.door(bed);
					if (goal != null) return;
				}
				pantry.merge(good, 1, Integer::sum);
				// The oldest thing in the house gets used up, so there is always a next errand.
				pantry.replaceAll((g, n) -> g.equals(good) ? n : Math.max(0, n - 1));
				setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			}
			case "earn" -> coins += 2;
			case "lamps" -> town.light(goal);
			case "wonder" -> town.lampsByHand(this, skill == 3);
			case "whale" -> town.whale(this, skill == 3);
			case "mend" -> town.mend(this);
			default -> {
			}
		}
		goal = null;
	}

	void pay(int n) {
		coins += n;
		doing(Act.TRADE);
	}

	// ---- getting about ------------------------------------------------------------------------------------------------

	/** Walks there, up a ladder if that is the way; true once he stands on the spot and faces the right way. */
	private boolean go(Spot s, double speed) {
		Town town = CityLife.town((ServerLevel) level(), city);
		BlockPos at = town.pos(s);
		double x = at.getX() + 0.5, z = at.getZ() + 0.5, dx = x - getX(), dz = z - getZ(), dy = at.getY() - getY();
		if (climbing || Math.abs(dy) > 2.5) {
			Spot up = town.ladder(s.house(), Math.max(s.y(), Mth.floor(getY()) - town.city.y()));
			if (up != null || climbing) return climb(town, up, at, speed);
		}
		double far = dx * dx + dz * dz;
		if (far < (s.kind().equals("bed") ? 2.6 : 0.55) && Math.abs(dy) < 1.6) {
			getNavigation().stop();
			float yaw = s.yaw() * 1f;
			setYRot(Mth.approachDegrees(getYRot(), yaw, 14));
			setYHeadRot(getYRot());
			setYBodyRot(getYRot());
			return Math.abs(Mth.wrapDegrees(getYRot() - yaw)) < 15;
		}
		if (--repath <= 0 || getNavigation().isDone()) {
			if (repath <= 0 || getNavigation().isDone() && tickCount % 10 == 0) {
				getNavigation().moveTo(x, at.getY(), z, speed);
				repath = 60;
				boolean moved = (getX() - lastX) * (getX() - lastX) + (getZ() - lastZ) * (getZ() - lastZ) > 0.6;
				stuck = moved ? 0 : stuck + 1;
				lastX = getX();
				lastZ = getZ();
			}
		}
		if (far < 2 && far > 0.3 && getNavigation().isDone()) getMoveControl().setWantedPosition(x, at.getY(), z, speed);
		// Hemmed in, with nobody near enough to see: he found another way round.
		if (stuck > 4 && level().getNearestPlayer(this, 14) == null || stuck > 14) {
			snapTo(x, at.getY(), z, getYRot(), 0);
			stuck = 0;
		}
		return false;
	}

	private boolean climb(Town town, @Nullable Spot up, BlockPos at, double speed) {
		if (up == null) {
			climbing = false;
			return false;
		}
		BlockPos l = town.pos(up);
		double x = l.getX() + 0.5, z = l.getZ() + 0.5, dx = x - getX(), dz = z - getZ();
		if (!climbing && dx * dx + dz * dz > 1.4) {
			if (--repath <= 0) {
				getNavigation().moveTo(x, getY(), z, speed);
				repath = 50;
				if (++stuck > 12) climbing = true;
			}
			return false;
		}
		climbing = true;
		getNavigation().stop();
		double y = Mth.approach((float) getY(), at.getY(), 0.13f);
		noPhysics = true;
		setDeltaMovement(0, 0, 0);
		setPos(Mth.lerp(0.3, getX(), x), y, Mth.lerp(0.3, getZ(), z));
		if (Math.abs(at.getY() - y) < 0.05) {
			climbing = noPhysics = false;
			stuck = repath = 0;
		}
		return false;
	}

	// ---- trading ------------------------------------------------------------------------------------------------------

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!isAlive() || isSleeping() || getTradingPlayer() != null || isBaby()) return InteractionResult.PASS;
		// Shift: talk instead of trade. He says what he is thinking; if you fought for his town he may show you something.
		if (player.isShiftKeyDown()) {
			if (level() instanceof ServerLevel level && player instanceof net.minecraft.server.level.ServerPlayer sp) talk(level, sp);
			return InteractionResult.SUCCESS;
		}
		if (level() instanceof ServerLevel level) {
			if (role.equals("stall")) offers = null;   // a stall sells what is on it now
			if (getOffers().isEmpty()) {
				doing(Act.WAVE);
				return InteractionResult.SUCCESS;
			}
			setTradingPlayer(player);
			openTradingScreen(player, getDisplayName(), 0);
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * Note 109: villagers teach. Someone who fought beside the town and talks to a man who is good at what he does is shown
	 * how he does it, once: a smith how to put weight behind a blow, a wizard how to see in the dark, a guard how to keep his
	 * feet. Nothing names it; you feel it.
	 */
	private void talk(ServerLevel level, net.minecraft.server.level.ServerPlayer p) {
		Town town = CityLife.town(level, city);
		doing(Act.TALK);
		getLookControl().setLookAt(p);
		p.sendSystemMessage(net.minecraft.network.chat.Component.literal("\u201c" + (thought.isEmpty() ? "Fine day." : thought) + "\u201d"));
		if (town == null || !town.helpers.contains(p.getUUID()) || skill < 1 || !town.taught.add(p.getUUID() + role + trade)) return;
		String said;
		java.util.List<net.minecraft.world.effect.MobEffectInstance> give = new java.util.ArrayList<>();
		int long_ = 20 * 60 * (5 + skill * 5);
		switch (role.equals("shop") && trade.equals("smith") ? "smith" : role) {
			case "smith" -> {
				said = "\u201cYou fought for us. Here: the weight comes from the hip, not the arm.\u201d";
				give.add(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, long_, skill >= 3 ? 1 : 0));
			}
			case "wizard" -> {
				said = "\u201cClose your eyes. Now open them slowly. See?\u201d";
				give.add(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, long_, 0));
				if (skill >= 3) give.add(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 20 * 30, 0));
			}
			case "porter", "stall" -> {
				said = "\u201cShorter steps on a hill. You'll tire less.\u201d";
				give.add(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, long_, 0));
			}
			default -> {
				said = "\u201cKeep your feet under you when it swings. Like this.\u201d";
				give.add(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, long_, 0));
			}
		}
		p.sendSystemMessage(net.minecraft.network.chat.Component.literal(said));
		for (var e : give) p.addEffect(e, this);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1, p.getZ(), 12, 0.4, 0.6, 0.4, 0.02);
		doing(Act.CHEER);
	}

	/** Nobody in a city hurts his own, by blow or by arrow; whoever hurts one of them is the town's enemy for a while. */
	@Override
	public boolean hurtServer(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (source.getEntity() instanceof Townsman) return false;
		if (source.getEntity() instanceof net.minecraft.world.entity.LivingEntity e) {
			Town town = CityLife.town(level, city);
			if (town != null) town.enemy(e);
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	protected void updateTrades(ServerLevel level) {
		CityTrades.fill(this, level, getOffers(), CityLife.town(level, city));
	}

	@Override
	protected void rewardTradeXp(MerchantOffer offer) {
		super.rewardTradeXp(offer);
		if (level() instanceof ServerLevel level && role.equals("stall")) {
			Town town = CityLife.town(level, city);
			if (town != null) town.take(trade);
		}
	}

	// ---- saving -------------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putLong("City", city);
		out.putString("CityRole", role);
		out.putString("CityTrade", trade);
		out.putInt("CityBed", bed);
		out.putInt("CityWork", work);
		out.putInt("CityCounter", counter);
		out.putInt("CityHand", skill);
		out.putInt("CityCoins", coins);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		city = in.getLongOr("City", 0);
		role = in.getStringOr("CityRole", "folk");
		trade = in.getStringOr("CityTrade", "");
		bed = in.getIntOr("CityBed", -1);
		work = in.getIntOr("CityWork", -1);
		counter = in.getIntOr("CityCounter", -1);
		skill = in.getIntOr("CityHand", 0);
		coins = in.getIntOr("CityCoins", 6);
	}
}
