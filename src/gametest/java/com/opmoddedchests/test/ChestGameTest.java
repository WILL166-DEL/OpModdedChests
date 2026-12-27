package com.opmoddedchests.test;

import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.scan.OpItemPool;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Opens real loot chests on a real server and looks at what is inside. */
public final class ChestGameTest {
	private static List<String> open(GameTestHelper helper, String table, long seed) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
		ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(pos);
		chest.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(table)), seed);
		List<String> found = new ArrayList<>();
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			ItemStack stack = chest.getItem(slot);
			if (!stack.isEmpty()) {
				found.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount()
						+ (stack.isEnchanted() ? " " + stack.getEnchantments() : ""));
			}
		}
		chest.clearContent();
		level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		return found;
	}

	private static long modded(List<String> items) {
		return items.stream().filter(item -> !item.startsWith("minecraft:")).count();
	}

	@GameTest(maxTicks = 200)
	public void chestsGetModdedLoot(GameTestHelper helper) {
		boolean hasPool = !OpItemPool.get().isEmpty();
		OpModdedChests.LOGGER.info("RESULT pool {}", OpItemPool.get().countByMod());
		for (String table : List.of("chests/simple_dungeon", "chests/village/village_weaponsmith", "chests/desert_pyramid",
				"chests/bastion_treasure", "chests/end_city_treasure", "chests/shipwreck_treasure", "chests/ancient_city")) {
			List<String> items = open(helper, table, 12345L);
			OpModdedChests.LOGGER.info("RESULT {} ({} modded of {}): {}", table, modded(items), items.size(), items);
			helper.assertTrue(!items.isEmpty(), Component.literal(table + " is empty"));
			helper.assertTrue(!hasPool || modded(items) >= 6, Component.literal(table + " has too little modded loot: " + items));
			helper.assertTrue(items.equals(open(helper, table, 12345L)), Component.literal(table + " is not repeatable"));
		}
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("moreswordsmod")) {
			helper.assertTrue(OpItemPool.get().entries().stream().anyMatch(e -> e.id().toString().equals("moreswordsmod:bone_scythe")),
					Component.literal("alwaysInclude did not work"));
		}
		helper.assertTrue(modded(open(helper, "chests/jungle_temple_dispenser", 5L)) == 0,
				Component.literal("dispenser loot should be untouched"));
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void commandsWork(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "opchests reload");
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "opchests dump");
		helper.assertTrue(java.nio.file.Files.exists(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir()
				.resolve("opmoddedchests-dump.csv")), Component.literal("dump file missing"));
		helper.assertTrue(java.nio.file.Files.exists(OpChestsConfig.path()), Component.literal("config file missing"));
		helper.succeed();
	}
}
