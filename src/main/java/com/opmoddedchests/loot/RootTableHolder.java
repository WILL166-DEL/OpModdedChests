package com.opmoddedchests.loot;

import net.minecraft.world.level.storage.loot.LootTable;

/** Added to LootContext by mixin: remembers the first table rolled, which is the chest's own table. */
public interface RootTableHolder {
	void opmoddedchests$startTable(LootTable table);

	LootTable opmoddedchests$rootTable();
}
