package com.sparky.lanternring.client.toolkit;

import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.ToolSounds;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 🪚 TOOLKIT: a running chainsaw's engine, heard on every client from the saw's synced state: three loops that follow the
 * player holding it (idle, revving, biting into wood) crossfading as the state changes, the pitch rising with the revs and
 * sagging when it bogs in a cut. It waits for the start sound's tail before the idle loop comes in, and fades out when it stops.
 */
public final class ChainsawSounds {
	private static final class Engine {
		final Loop idle, rev, wood;
		int lastState = ChainsawItem.OFF;
		long startedAt;

		Engine(Player p) {
			idle = new Loop(p, ToolSounds.CHAINSAW_IDLE);
			rev = new Loop(p, ToolSounds.CHAINSAW_REV);
			wood = new Loop(p, ToolSounds.CHAINSAW_CUT_WOOD);
		}
	}

	private static final class Loop extends AbstractTickableSoundInstance {
		final Player p;
		float want, pitchWant = 1;
		boolean playing, ended;

		Loop(Player p, SoundEvent e) {
			super(e, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.p = p;
			looping = true;
			delay = 0;
			volume = 0.001f;
			attenuation = SoundInstance.Attenuation.LINEAR;
			x = p.getX();
			y = p.getEyeY() - 0.5;
			z = p.getZ();
		}

		@Override
		public void tick() {
			if (p.isRemoved()) {
				stop();
				return;
			}
			x = p.getX();
			y = p.getEyeY() - 0.5;
			z = p.getZ();
			volume = Mth.approach(volume, want, want > volume ? 0.12f : 0.08f);
			pitch = Mth.approach(pitch, pitchWant, 0.06f);
			if (ended && volume <= 0.002f) {
				volume = 0.001f;
				stop();
			}
		}

		void end() {
			ended = true;
			want = 0;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}
	}

	private static final Map<Integer, Engine> ENGINES = new HashMap<>();

	private ChainsawSounds() {
	}

	/** Each client tick: start, steer and end the engines of every running saw in hearing. */
	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			ENGINES.clear();
			return;
		}
		long now = mc.level.getGameTime();
		for (Player p : mc.level.players()) {
			ItemStack s = p.getMainHandItem();
			int state = s.getItem() instanceof ChainsawItem ? ChainsawItem.state(s) : ChainsawItem.OFF;
			Engine e = ENGINES.get(p.getId());
			if (state == ChainsawItem.OFF || mc.player != null && p.distanceToSqr(mc.player) > 64 * 64) {
				if (e != null) {
					e.idle.end();
					e.rev.end();
					e.wood.end();
					ENGINES.remove(p.getId());
				}
				continue;
			}
			if (e == null || e.idle.isStopped() && e.idle.playing) {
				e = new Engine(p);
				e.startedAt = now;
				ENGINES.put(p.getId(), e);
			}
			boolean warm = now - e.startedAt > 20;
			float idle = 0, rev = 0, wood = 0, pitch = 1;
			switch (state) {
				case ChainsawItem.IDLE -> idle = warm ? 0.8f : 0;
				case ChainsawItem.REV -> rev = 0.95f;
				case ChainsawItem.CUT_WOOD -> {
					wood = 1f;
					rev = 0.25f;
					pitch = 0.92f;
				}
				case ChainsawItem.CUT_FLESH -> {
					rev = 0.9f;
					pitch = 0.88f + 0.05f * (float) Math.sin(now * 0.9);
				}
				case ChainsawItem.CUT_HARD -> {
					rev = 1f;
					pitch = 1.08f;
				}
				default -> idle = 0.8f;
			}
			play(mc, e.idle, idle, 1f);
			play(mc, e.rev, rev, pitch);
			play(mc, e.wood, wood, pitch);
			e.lastState = state;
		}
		for (Iterator<Map.Entry<Integer, Engine>> it = ENGINES.entrySet().iterator(); it.hasNext(); ) {
			if (mc.level.getEntity(it.next().getKey()) == null) it.remove();
		}
	}

	private static void play(Minecraft mc, Loop l, float want, float pitch) {
		l.want = want;
		l.pitchWant = pitch;
		if (want > 0 && !l.playing) {
			l.playing = true;
			mc.getSoundManager().play(l);
		}
	}
}
