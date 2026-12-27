package com.opmoddedchests.loot;

import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.scan.ItemCategory;
import com.opmoddedchests.scan.OpItemPool;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;

/** Adds OP loot to chest-like loot tables at the moment their contents are generated. */
public final class ChestLootHandler {
	private ChestLootHandler() {}

	public static void modifyDrops(Holder<LootTable> table, LootContext context, List<ItemStack> drops) {
		OpChestsConfig config = OpChestsConfig.get();
		Identifier id = table.unwrapKey().map(key -> key.identifier()).orElse(null);
		if (id == null || !config.isChestTable(id)) return;

		// Some chest tables pull in other chest tables. Only the outermost one adds loot, or it would double up.
		if (((RootTableHolder) (Object) context).opmoddedchests$rootTable() != table.value()) return;

		OpItemPool pool = OpItemPool.get();
		if (pool.isEmpty()) return; // never leave a chest empty in REPLACE mode
		fill(config, pool, context.getRandom(), context.getLevel().registryAccess(), drops);
	}

	private static void fill(OpChestsConfig config, OpItemPool pool, RandomSource random, RegistryAccess registries, List<ItemStack> drops) {
		if (config.mode == OpChestsConfig.Mode.REPLACE) drops.clear();

		int rolls = config.minRolls + random.nextInt(config.maxRolls - config.minRolls + 1);
		GearEnchanter enchanter = config.autoEnchantGear ? new GearEnchanter(config, registries) : null;
		Set<Identifier> used = new HashSet<>();
		Map<String, Integer> perMod = new HashMap<>();

		for (int i = 0; i < rolls && drops.size() < config.maxStacksPerContainer; i++) {
			OpItemPool.Entry entry = pickVaried(config, pool, random, used, perMod);
			ItemStack stack = entry.prototype().copy();
			stack.setCount(rollCount(entry.category(), stack.getMaxStackSize(), random));
			if (enchanter != null && stack.getMaxStackSize() == 1) enchanter.enchant(stack, random);
			drops.add(stack);

			if (config.pairAmmoWithGuns && !entry.ammo().isEmpty()) {
				// All stacks are the same ammo type, so the player gets one calibre in useful quantity.
				ItemStack ammo = entry.ammo().get(random.nextInt(entry.ammo().size()));
				for (int n = 0; n < config.ammoStacksPerGun && drops.size() < config.maxStacksPerContainer; n++) {
					ItemStack ammoStack = ammo.copy();
					ammoStack.setCount(ammoStack.getMaxStackSize());
					drops.add(ammoStack);
				}
			}
		}
	}

	/** Avoids repeats and one mod taking over the chest. Tries are limited, so small mod lists still fill up. */
	private static OpItemPool.Entry pickVaried(OpChestsConfig config, OpItemPool pool, RandomSource random,
			Set<Identifier> used, Map<String, Integer> perMod) {
		OpItemPool.Entry entry = pool.pick(random);
		for (int tries = 0; tries < 24 && (used.contains(entry.id()) || modIsFull(config, entry, perMod)); tries++) {
			entry = pool.pick(random);
		}
		used.add(entry.id());
		perMod.merge(entry.id().getNamespace(), 1, Integer::sum);
		return entry;
	}

	private static boolean modIsFull(OpChestsConfig config, OpItemPool.Entry entry, Map<String, Integer> perMod) {
		return config.maxItemsPerModPerChest > 0
				&& perMod.getOrDefault(entry.id().getNamespace(), 0) >= config.maxItemsPerModPerChest;
	}

	private static int rollCount(ItemCategory category, int maxStackSize, RandomSource random) {
		int most = switch (category) {
			case MATERIAL -> 12;
			case BLOCK, OTHER -> 4;
			default -> 1;
		};
		return 1 + random.nextInt(Math.max(1, Math.min(most, maxStackSize)));
	}
}
