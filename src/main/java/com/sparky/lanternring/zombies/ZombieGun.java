package com.sparky.lanternring.zombies;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.item.Pistol1911Item;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEMOD: the 1911 inside a zombies game, with 🔫 GUN1911's card numbers ({@code start_gun} in zombies.json):
 * a magazine of 8 and a reserve of 32, a shot every 2 ticks at most (625 a minute), damage by distance and part
 * ({@link ZombieRules#damageAt}, {@link ZombieRules#partAt}), every shot heard to 48 blocks. The slide locks back on the
 * last round; a reload plays its clips in order (magazine release, out, in, and the slide let go only when it had
 * locked), each with its own sound, and fills from the reserve when it ends. Outside a game the 1911 is as it was.
 */
public final class ZombieGun {
	private ZombieGun() {
	}

	/** The trigger (right-click) or, sneaking, a reload. True when a zombies game took it. */
	public static boolean use(ServerPlayer p, ItemStack stack, InteractionHand hand) {
		ZombieGame g = ZombieGame.of(p);
		if (g == null) return false;
		ZombieGame.Gamer m = g.gamer(p);
		if (g.over() || m.ps.down) return true;
		if (p.isShiftKeyDown()) {
			reload(g, m, p);
			return true;
		}
		if (m.reloadLeft > 0 || m.refire > 0) return true;
		if (m.mag <= 0) {
			// An empty pull clicks, then reloads.
			g.level.playSound(null, p.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.8f);
			reload(g, m, p);
			return true;
		}
		fire(g, m, p, stack, hand);
		return true;
	}

	private static void fire(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p, ItemStack stack, InteractionHand hand) {
		ZombieNumbers.StartGun gun = g.n.start_gun;
		m.mag--;
		m.shots++;
		m.refire = Math.max(1, (int) Math.ceil(1200.0 / gun.rpm_max));
		ServerLevel level = g.level;
		RingPowers.Target aim = RingPowers.trace(level, p, 96);
		Pistol1911Item.effects(level, p, hand, aim);
		if (m.mag == 0) {
			m.slideLocked = true;
			level.playSound(null, p.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.5f, 2.0f);
		}
		sync(p, m);
		if (aim.entity() instanceof Rotwalker z && z.game() == g) hit(g, p, z, aim.pos());
		g.noise(p.position(), gun.sound_range_blocks);
		g.hud(p, m);
	}

	/** A round landing on a zombie at {@code at}: its part, its damage at that distance, through the game's rules. */
	public static void hit(ZombieGame g, ServerPlayer p, Rotwalker z, Vec3 at) {
		double share = (at.y - z.getY()) / Math.max(0.1, z.getBbHeight());
		if (z.crawling()) share = share > 0.55 ? 1 : 0.5;
		Vec3 right = Vec3.directionFromRotation(0, z.yBodyRot + 90);
		double side = -at.subtract(z.position()).dot(right);
		String part = ZombieRules.partAt(share, side, g.n);
		double dist = p.getEyePosition().distanceTo(at);
		g.shot(z, p, part, ZombieRules.damageAt(dist, g.n.start_gun, part.equals("head")), false);
	}

	/** Starts a reload: nothing if one runs, the magazine is full or the reserve is empty. */
	public static void reload(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p) {
		int size = (int) g.n.start_gun.magazine;
		if (m.reloadLeft > 0 || m.mag >= size || m.reserve <= 0) return;
		m.plan = ZombieRules.reloadClips(m.slideLocked, g.n);
		m.reloadTotal = Math.max(1, (int) Math.round(g.n.start_gun.reload_s * 20));
		m.reloadLeft = m.reloadTotal;
		m.clipsPlayed.clear();
		play(g, m, p, 0);
	}

	/** Each game tick: the refire clock, and the reload's clips at their share of its time; it fills at the end. */
	static void tick(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p) {
		if (m.refire > 0) m.refire--;
		if (m.reloadLeft <= 0) return;
		m.reloadLeft--;
		int done = m.reloadTotal - m.reloadLeft;
		int next = m.clipsPlayed.size();
		if (next < m.plan.size() && done >= m.reloadTotal * next / m.plan.size()) play(g, m, p, next);
		if (m.reloadLeft == 0) {
			while (m.clipsPlayed.size() < m.plan.size()) play(g, m, p, m.clipsPlayed.size());
			int[] r = ZombieRules.reloadInto(m.mag, m.reserve, (int) g.n.start_gun.magazine);
			m.mag = r[0];
			m.reserve = r[1];
			m.slideLocked = false;
			sync(p, m);
			g.hud(p, m);
		}
	}

	private static void play(ZombieGame g, ZombieGame.Gamer m, ServerPlayer p, int i) {
		String clip = m.plan.get(i);
		m.clipsPlayed.add(clip);
		SoundEvent s = switch (clip) {
			case "mag_release" -> SoundEvents.IRON_TRAPDOOR_OPEN;
			case "mag_out" -> SoundEvents.CROSSBOW_LOADING_START.value();
			case "mag_in" -> SoundEvents.CROSSBOW_LOADING_END.value();
			case "slide_release" -> SoundEvents.IRON_DOOR_CLOSE;
			default -> SoundEvents.LEVER_CLICK;
		};
		float pitch = clip.equals("slide_release") ? 1.9f : 1.6f;
		g.level.playSound(null, p.blockPosition(), s, SoundSource.PLAYERS, 0.6f, pitch);
	}

	/** The held 1911 shows the magazine as its bar. */
	private static void sync(ServerPlayer p, ZombieGame.Gamer m) {
		for (InteractionHand h : InteractionHand.values()) {
			ItemStack s = p.getItemInHand(h);
			if (s.getItem() instanceof Pistol1911Item) s.set(ModComponents.ROUNDS, m.mag);
		}
	}

	public static List<String> lastClips(ZombieGame.Gamer m) {
		return m.clipsPlayed;
	}
}
