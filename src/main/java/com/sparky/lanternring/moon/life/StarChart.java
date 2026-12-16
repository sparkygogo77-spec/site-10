package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonPlaces.Place;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Use it on the moon: it names the nearest place you have not found, how far and which way, and draws a line of light toward it. */
final class StarChart extends Item {
	StarChart(Properties p) {
		super(p);
	}

	/** "212 blocks north". */
	static String say(Place p, Vec3 from) {
		return Math.round(p.far(from.x, from.z)) + " blocks " + MoonBase.toward(p.x() - from.x, p.z() - from.z);
	}

	/** The nearest one that is new to this player; only the lone temple if everything near is known. */
	static Place next(ServerPlayer p) {
		MoonLifeSave.Crew me = MoonBase.join(MoonLifeSave.get(p.level().getServer()), p);
		for (double range = 400; range < 3000; range += 600) {
			List<Place> near = MoonPlaces.near(p.getX(), p.getZ(), range);
			for (Place o : near) if (!me.found.contains(o.id())) return o;
		}
		return MoonPlaces.temple();
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel at)) return InteractionResult.SUCCESS;
		if (!MoonWorld.is(level)) {
			p.sendOverlayMessage(Component.literal("It is a chart of the moon. Fly up, and keep flying"));
			return InteractionResult.SUCCESS;
		}
		Place to = next(p);
		p.sendOverlayMessage(Component.literal(Character.toUpperCase(to.kind().name.charAt(0)) + to.kind().name.substring(1) + ": " + say(to, p.position())
				+ (to.kind() == MoonPlaces.Kind.NEST ? ", in the lava tube below" : "")).withStyle(ChatFormatting.AQUA));
		Vec3 eye = p.getEyePosition(), way = new Vec3(to.x() + 0.5 - eye.x, 0, to.z() + 0.5 - eye.z);
		double far = Math.min(14, way.length());
		way = way.normalize();
		for (int i = 3; i < far * 2; i++) {
			Vec3 q = eye.add(way.scale(i * 0.5)).add(0, -0.4 + Math.sin(i * 0.25) * 0.12, 0);
			at.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
		at.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.8f);
		p.getCooldowns().addCooldown(p.getItemInHand(hand), 30);
		WhatsNew.done(p, "moon.chart");
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		out.accept(Component.literal("Points to the nearest place you have not found").withStyle(ChatFormatting.GRAY));
	}
}
