package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🧪 GUNLAB: every version of a gun on show in J's own world. A floor high in the sky above where he stands, a stand per
 * version with the gun floating over it at twice its size and its name above; he is put at the front of the row. Each call
 * clears the last show first (its displays carry the tag {@link #TAG}; the floor stays until it is built over).
 */
public final class GunGallery {
	public static final String TAG = "lr_gallery";
	private static final int STEP = 3;

	private GunGallery() {
	}

	/** Returns the number of versions put up (0: none, or he may not build). */
	public static int show(ServerPlayer p, String gun) {
		GunSpec s = Guns.byId(gun);
		if (s == null || !p.mayBuild()) return 0;
		List<GunLooks.Version> versions = GunLooks.versions(gun);
		if (versions.isEmpty()) return 0;
		ServerLevel level = p.level();
		MinecraftServer server = level.getServer();
		int y = Math.min(level.getMaxY() - 16, 296), n = versions.size();
		int x0 = p.getBlockX() - 2, z0 = p.getBlockZ();
		CommandSourceStack src = server.createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(new BlockPos(x0, y, z0))).withSuppressedOutput();
		server.getCommands().performPrefixedCommand(src, "kill @e[type=minecraft:item_display,tag=" + TAG + "]");
		server.getCommands().performPrefixedCommand(src, "kill @e[type=minecraft:text_display,tag=" + TAG + "]");
		int len = n * STEP + 3;
		BlockState floor = Blocks.SMOOTH_QUARTZ.defaultBlockState(), lamp = Blocks.SEA_LANTERN.defaultBlockState(), stand = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
		for (int x = -1; x <= len; x++) {
			for (int z = -2; z <= 6; z++) {
				boolean edge = x == -1 || x == len || z == -2 || z == 6;
				level.setBlock(new BlockPos(x0 + x, y, z0 + z), edge ? stand : x % STEP == 1 && z == 3 ? lamp : floor, 3);
				for (int up = 1; up <= 5; up++) level.setBlock(new BlockPos(x0 + x, y + up, z0 + z), Blocks.AIR.defaultBlockState(), 3);
			}
		}
		String item = BuiltInRegistries.ITEM.getKey(Guns.stack(gun).getItem()).toString();
		for (int i = 0; i < n; i++) {
			GunLooks.Version v = versions.get(i);
			int x = x0 + 2 + i * STEP;
			level.setBlock(new BlockPos(x, y + 1, z0), stand, 3);
			String parts = i == 0 ? "{}" : "{model:\"" + v.model + "\"}";
			server.getCommands().performPrefixedCommand(src, String.format(Locale.ROOT,
					"summon minecraft:item_display %.2f %.2f %.2f {Tags:[\"%s\"],item:{id:\"%s\",count:1,components:{\"lanternring:gun_build\":{parts:%s}}},item_display:\"fixed\",transformation:{left_rotation:[0f,0.7071f,0f,0.7071f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[2.2f,2.2f,2.2f]},brightness:{sky:15,block:15}}",
					x + 0.5, y + 2.6, z0 + 0.5, TAG, item, parts));
			String words = (i + 1) + ". " + v.name.replace("\"", "'") + (v.when.isEmpty() ? "" : " · " + v.when);
			server.getCommands().performPrefixedCommand(src, String.format(Locale.ROOT,
					"summon minecraft:text_display %.2f %.2f %.2f {Tags:[\"%s\"],billboard:\"center\",text:\"%s\",background:1711276032,line_width:120,transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.6f,0.6f,0.6f]}}",
					x + 0.5, y + 3.7, z0 + 0.5, TAG, words.replace("\\", "")));
		}
		p.teleportTo(level, x0 + 2.5, y + 1, z0 + 4.5, Set.of(), -150, 10, true);
		p.sendSystemMessage(Component.translatable("message.lanternring.gallery", n, Component.translatable("item.lanternring." + gun)));
		return n;
	}
}
